package co.milcent.immichtri

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Confidence
import co.milcent.immichtri.engine.Evaluation
import co.milcent.immichtri.engine.Score
import co.milcent.immichtri.faces.OnnxFaceReader
import co.milcent.immichtri.immich.Compared
import co.milcent.immichtri.immich.Connection
import co.milcent.immichtri.immich.ConnectionFailure
import co.milcent.immichtri.immich.ConnectionProblem
import co.milcent.immichtri.immich.Connector
import co.milcent.immichtri.immich.Credential
import co.milcent.immichtri.immich.ImmichApi
import co.milcent.immichtri.immich.ImmichException
import co.milcent.immichtri.immich.Order
import co.milcent.immichtri.immich.Simulation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

data class UiState(
    val signedIn: Boolean = false,
    val signingIn: Boolean = false,
    val problem: ConnectionProblem? = null,
    /** Scenes ready to be shown, the current one first. */
    val waiting: List<Advice> = emptyList(),
    val answered: Int = 0,
    /** Scenes answered in the current series, and how many make a series. */
    val seriesDone: Int = 0,
    val seriesSize: Int = TriViewModel.SERIES_SIZES[1],
    val canGoBack: Boolean = false,
    val finished: Boolean = false,
    val connectionLost: Boolean = false,
    val scores: Map<Confidence, Score> = emptyMap(),
    val order: Order = Order.RECENT,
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
    private var seriesStart = session.answers.size

    /** One write at a time, away from the screen, and not cut short when the app closes. */
    private val writer = CoroutineScope(Dispatchers.IO.limitedParallelism(1))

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
        val pictures = Pictures(api).also { pictures = it }
        seriesStart = session.answers.size
        mutableState.value =
            emptyState().copy(
                signedIn = true,
                answered = session.answers.size,
                scores = scores(),
                guided = guided(),
            )
        analyse(api, pictures)
    }

    fun retry() {
        connections.load()?.let(::start)
    }

    private fun analyse(
        api: ImmichApi,
        pictures: Pictures,
    ) {
        analysis?.cancel()
        val previous = analysis
        analysis =
            viewModelScope.launch {
                previous?.cancelAndJoin()
                try {
                    compare(api, pictures)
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

    private suspend fun compare(
        api: ImmichApi,
        pictures: Pictures,
    ) {
        val start = SystemClock.elapsedRealtime()
        // Loading the models takes a moment: meanwhile the photos are listed.
        val reader = lazy { OnnxFaceReader() }
        try {
            coroutineScope {
                launch(Dispatchers.Default) { reader.value.let { } }
                Simulation(api, pictures, { image, box -> reader.value.read(image, box) })
                    .run(state.value.order, session.answered, session.nothing)
                    .collect {
                        val time = SystemClock.elapsedRealtime() - start
                        Log.i(
                            TAG,
                            "$time ms: ${it.photoIds.size} compared, ${it.scenes.size} found, ${it.listed} listed",
                        )
                        onCompared(it)
                    }
            }
        } finally {
            if (reader.isInitialized()) reader.value.close()
        }
    }

    private suspend fun onCompared(result: Compared) {
        if (result.scenes.isEmpty()) {
            if (result.allRead) save(session.copy(nothing = session.nothing + result.photoIds))
            return
        }
        mutableState.update { it.copy(waiting = it.waiting + result.scenes) }
        // Enough ahead: spare the battery until the person catches up.
        state.first { it.waiting.size < AHEAD }
    }

    private fun emptyState() =
        UiState(
            alwaysExplain = options.getBoolean(ALWAYS_EXPLAIN, false),
            seriesSize = options.getInt(SERIES_SIZE, SERIES_SIZES[1]),
            order = Order.entries.firstOrNull { it.name == options.getString(ORDER, null) } ?: Order.RECENT,
        )

    fun setSeriesSize(size: Int) {
        options.edit { putInt(SERIES_SIZE, size) }
        mutableState.update { it.copy(seriesSize = size) }
    }

    fun setOrder(order: Order) {
        if (order == state.value.order) return
        options.edit { putString(ORDER, order.name) }
        retry()
    }

    fun nextSeries() {
        seriesStart = session.answers.size
        lastAdvice = null
        refresh { it.copy(canGoBack = false) }
    }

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
        session = Session()
        writer.launch { answers.clear() }
        lastAdvice = null
        pictures = null
        mutableState.value = emptyState()
    }

    private fun refresh(change: (UiState) -> UiState) =
        mutableState.update {
            change(it).copy(
                answered = session.answers.size,
                seriesDone = session.answers.size - seriesStart,
                scores = scores(),
                guided = guided(),
            )
        }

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
        writer.launch {
            try {
                answers.save(next)
            } catch (e: IOException) {
                log("Answers not saved", e)
            }
        }
    }

    companion object {
        /** Enough answers to judge the engine. */
        const val GOAL = 200

        /** Short series: the end must always be in sight. */
        val SERIES_SIZES = listOf(5, 10, 20)
        private const val SERIES_SIZE = "seriesSize"
        private const val ORDER = "order"
        private const val ALWAYS_EXPLAIN = "alwaysExplain"
        private const val TAG = "TriPhotos"
        private const val AHEAD = 8
    }
}
