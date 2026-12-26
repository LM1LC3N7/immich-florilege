package co.milcent.immichtri

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Confidence
import co.milcent.immichtri.engine.Evaluation
import co.milcent.immichtri.engine.Score
import co.milcent.immichtri.faces.OnnxFaceReader
import co.milcent.immichtri.immich.Connection
import co.milcent.immichtri.immich.ConnectionFailure
import co.milcent.immichtri.immich.ConnectionProblem
import co.milcent.immichtri.immich.Connector
import co.milcent.immichtri.immich.Credential
import co.milcent.immichtri.immich.ImmichApi
import co.milcent.immichtri.immich.ImmichException
import co.milcent.immichtri.immich.Progress
import co.milcent.immichtri.immich.Simulation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

data class UiState(
    val signedIn: Boolean = false,
    val signingIn: Boolean = false,
    val problem: ConnectionProblem? = null,
    val progress: Progress? = null,
    /** Scenes ready to be shown, the current one first. */
    val waiting: List<Advice> = emptyList(),
    val answered: Int = 0,
    val canGoBack: Boolean = false,
    val finished: Boolean = false,
    val connectionLost: Boolean = false,
    val scores: Map<Confidence, Score> = emptyMap(),
    /** Answers given with the advice on screen, left out of [scores]. */
    val guided: Int = 0,
    /** Option: the details of the choice are open from the start. */
    val alwaysExplain: Boolean = false,
)

class TriViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val connections = ConnectionStore(application)
    private val answers = AnswerStore(application)
    private val options = application.getSharedPreferences("options", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(emptyState())
    val state: StateFlow<UiState> = mutableState.asStateFlow()

    private var session = answers.load()
    private var analysis: Job? = null
    private var lastAdvice: Advice? = null

    var pictures: Pictures? = null
        private set

    init {
        connections.load()?.let(::start)
    }

    fun signIn(
        address: String,
        email: String,
        password: String,
    ) {
        if (state.value.signingIn) return
        mutableState.update { it.copy(signingIn = true, problem = null) }
        viewModelScope.launch {
            try {
                val connector = Connector("Tri photos - ${Build.MODEL} - ${connections.installation}")
                val connection =
                    withContext(Dispatchers.IO) {
                        connector.connect(address, email, password).also(connections::save)
                    }
                start(connection)
            } catch (e: ConnectionFailure) {
                log("Sign in failed: ${e.problem}", e)
                mutableState.update { it.copy(signingIn = false, problem = e.problem) }
            }
        }
    }

    private fun start(connection: Connection) {
        val api = ImmichApi(connection.origin, Credential.ApiKey(connection.apiKey))
        pictures = Pictures(api)
        mutableState.value =
            emptyState().copy(
                signedIn = true,
                answered = session.answers.size,
                scores = scores(),
                guided = guided(),
            )
        analyse(api)
    }

    fun retry() {
        connections.load()?.let(::start)
    }

    private fun analyse(api: ImmichApi) {
        analysis?.cancel()
        val previous = analysis
        analysis =
            viewModelScope.launch {
                previous?.cancelAndJoin()
                try {
                    // Loading the models takes a moment too: not on the main thread.
                    val reader = withContext(Dispatchers.Default) { OnnxFaceReader() }
                    reader.use {
                        Simulation(api, Pictures::raster, it)
                            .run(session.seed, session.seen)
                            .flowOn(Dispatchers.Default)
                            .collect(::onProgress)
                    }
                    mutableState.update { it.copy(finished = true) }
                } catch (e: ImmichException) {
                    log("Analysis stopped", e)
                    if (e.status == 401) {
                        // The key was removed in Immich.
                        connections.clear()
                        mutableState.value = emptyState().copy(problem = ConnectionProblem.REFUSED)
                    } else {
                        mutableState.update { it.copy(connectionLost = true) }
                    }
                } catch (e: IOException) {
                    log("Analysis stopped", e)
                    mutableState.update { it.copy(connectionLost = true) }
                }
            }
    }

    private suspend fun onProgress(progress: Progress) {
        when (progress) {
            is Progress.Found -> {
                mutableState.update { it.copy(waiting = it.waiting + progress.advice) }
                // Enough ahead: spare the battery until the person catches up.
                state.first { it.waiting.size < AHEAD }
            }

            is Progress.Nothing -> {
                save(session.copy(nothing = session.nothing + progress.photoIds))
            }

            else -> {
                if (progress is Progress.Comparing) Log.i(TAG, "Group ${progress.done} of ${progress.total}")
                mutableState.update { it.copy(progress = progress) }
            }
        }
    }

    private fun emptyState() = UiState(alwaysExplain = options.getBoolean(ALWAYS_EXPLAIN, false))

    fun setAlwaysExplain(on: Boolean) {
        options.edit { putBoolean(ALWAYS_EXPLAIN, on) }
        mutableState.update { it.copy(alwaysExplain = on) }
    }

    fun answer(
        kept: Set<String>,
        adviceSeen: Boolean,
    ) {
        val advice = state.value.waiting.firstOrNull() ?: return
        save(session.copy(answers = session.answers + SavedAnswer(advice, kept, adviceSeen)))
        lastAdvice = advice
        refresh { it.copy(waiting = it.waiting.drop(1), canGoBack = true) }
    }

    fun goBack() {
        val advice = lastAdvice ?: return
        lastAdvice = null
        save(session.copy(answers = session.answers.dropLast(1)))
        refresh { it.copy(waiting = listOf(advice) + it.waiting, canGoBack = false) }
    }

    fun export(): String = answers.export(session)

    fun signOut() {
        analysis?.cancel()
        connections.clear()
        answers.clear()
        session = answers.load()
        lastAdvice = null
        pictures = null
        mutableState.value = emptyState()
    }

    private fun refresh(change: (UiState) -> UiState) =
        mutableState.update { change(it).copy(answered = session.answers.size, scores = scores(), guided = guided()) }

    /** Types and status codes only: messages may hold the address of the home server. */
    private fun log(
        what: String,
        cause: Throwable?,
    ) {
        fun describe(error: Throwable): String {
            val status = (error as? ImmichException)?.status?.let { " $it" }.orEmpty()
            val causes = listOfNotNull(error.cause) + error.suppressed
            val inside =
                if (causes.isEmpty()) {
                    ""
                } else {
                    causes.joinToString(
                        prefix = " (",
                        postfix = ")",
                    ) { describe(it) }
                }
            return error.javaClass.simpleName + status + inside
        }
        Log.w(TAG, what + cause?.let { ": " + describe(it) }.orEmpty())
    }

    private fun scores() = Evaluation.score(session.answers.filter { !it.adviceSeen }.map { it.toAnswer() })

    private fun guided() = session.answers.count { it.adviceSeen }

    private fun save(next: Session) {
        session = next
        answers.save(next)
    }

    companion object {
        /** Enough answers to judge the engine. */
        const val GOAL = 200
        private const val ALWAYS_EXPLAIN = "alwaysExplain"
        private const val TAG = "TriPhotos"
        private const val AHEAD = 8
    }
}
