package co.milcent.florilege

import android.content.SharedPreferences
import androidx.core.content.edit
import co.milcent.florilege.immich.Connection
import co.milcent.florilege.immich.Family
import co.milcent.florilege.immich.FamilyScore
import co.milcent.florilege.immich.ImmichException
import co.milcent.florilege.immich.SharedAlbum
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** The scores of the family, for those who asked for them. */
data class FamilyState(
    /** The person takes part. */
    val isOn: Boolean = false,
    /** The account of the person among [scores]. */
    val me: String? = null,
    /** To choose from; null until they are known. */
    val albums: List<SharedAlbum>? = null,
    /** The best week first; null until they are known. */
    val scores: List<FamilyScore>? = null,
    val isLost: Boolean = false,
    /** The album was removed, or is no longer shared with this person. */
    val isGone: Boolean = false,
    /** The key was made before this existed, or by hand without these rights. */
    val lacksRights: Boolean = false,
)

/** As long as nothing was asked to Immich. */
internal fun Library.familyState(options: SharedPreferences) =
    FamilyState(isOn = link != null && !isLocal && options.contains(Stored.FAMILY), me = link?.userId)

/** Each one shows their own figures in an album that the family already shares, and may take them back. */
internal class FamilyScores(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<UiState>,
    private val options: SharedPreferences,
    private val library: Library,
    private val journal: Journal,
) {
    private var job: Job? = null

    /** Photos sorted, as the others see them. */
    @Volatile
    private var told = -1
    private val album: String? get() = options.getString(Stored.FAMILY, null)
    private val link: Connection? get() = library.link?.takeIf { !library.isLocal }

    /** The app was opened, or left after some sorting: the others see it. Nothing at all for who does not take part. */
    fun tell() {
        if (album != null && state.value.sorted != told) look()
    }

    /** The screen was opened: the albums to choose from, or the scores. */
    fun show() {
        if (album != null) return look()
        run { link ->
            val api = link.api()
            if (api.lacking(Family.RIGHTS).isNotEmpty()) {
                change { it.copy(lacksRights = true) }
            } else {
                val albums = api.sharedAlbums().sortedBy { it.name.lowercase() }
                change { it.copy(albums = albums, lacksRights = false) }
            }
        }
    }

    fun join(album: SharedAlbum) {
        options.edit { putString(Stored.FAMILY, album.id) }
        change { it.copy(isOn = true, isGone = false, scores = null) }
        look()
    }

    fun leave() {
        val left = album ?: return
        run { link ->
            Family(link.api(), link.userId, left).leave()
            // Only now: else the score would stay there, with nobody to take it back.
            forget()
            show()
        }
    }

    private fun look() {
        val album = album ?: return
        run { link ->
            val family = Family(link.api(), link.userId, album)
            val now = state.value
            // Nothing to show yet is not a score.
            if (now.sorted > 0) family.share(now.sorted, now.spareBytes, now.week.sum())
            told = now.sorted
            val scores = family.scores()
            change { it.copy(scores = scores) }
        }
    }

    private fun run(work: (Connection) -> Unit) {
        val link = link ?: return
        val before = job
        before?.cancel()
        change { it.copy(isLost = false) }
        job =
            scope.launch {
                // A call under way goes to its end: two at once would leave two comments.
                before?.join()
                try {
                    withContext(Dispatchers.IO) { work(link) }
                } catch (e: ImmichException) {
                    journal.log("Family scores", e)
                    when (e.status) {
                        // What Immich answers for an album that is not there for this person.
                        400, 404 -> {
                            forget()
                            change { it.copy(isGone = true) }
                            show()
                        }

                        403 -> {
                            change { it.copy(lacksRights = true) }
                        }

                        else -> {
                            change { it.copy(isLost = true) }
                        }
                    }
                } catch (e: IOException) {
                    journal.log("Family scores", e)
                    change { it.copy(isLost = true) }
                }
            }
    }

    fun cancel() {
        job?.cancel()
    }

    fun forget() {
        told = -1
        options.edit { remove(Stored.FAMILY) }
        change { FamilyState(me = it.me) }
    }

    private fun change(change: (FamilyState) -> FamilyState) = state.update { it.copy(family = change(it.family)) }
}
