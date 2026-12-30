package co.milcent.florilege

import android.content.SharedPreferences
import android.os.SystemClock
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
import java.time.LocalDate

/** The scores of the family, for those who asked for them. */
data class FamilyState(
    /** The person takes part. */
    val isOn: Boolean = false,
    /** The name of the album, once it is known. */
    val album: String? = null,
    /** The app joined by itself: said until the person answers. */
    val isNew: Boolean = false,
    /** The person took their figures back. */
    val hasLeft: Boolean = false,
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
    FamilyState(
        isOn = link != null && !isLocal && options.contains(Stored.FAMILY),
        album = options.getString(Stored.FAMILY_NAME, null),
        isNew = options.getBoolean(Stored.FAMILY_NEW, false),
        hasLeft = options.getBoolean(Stored.FAMILY_LEFT, false),
        me = link?.userId,
    )

/**
 * Each one shows their own figures in an album that the family already shares, and may take them back. The app joins by itself
 * where that is what the album is for ([Family.find]), says so, and never comes back once the person left.
 */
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

    /** Since the phone started; 0 as long as the scores were not read. */
    @Volatile
    private var lookedAt = 0L
    private val album: String? get() = options.getString(Stored.FAMILY, null)
    private val hasLeft: Boolean get() = options.getBoolean(Stored.FAMILY_LEFT, false)
    private val link: Connection? get() = library.link?.takeIf { !library.isLocal }

    /** The app was opened: the scores, or first the album where they are. */
    fun open() {
        if (album != null) return tell()
        val today = LocalDate.now().toEpochDay()
        // The trial changes nothing in Immich.
        if (!state.value.trash || hasLeft || options.getLong(Stored.FAMILY_LOOKED, 0) == today) return
        run { link ->
            val api = link.api()
            if (api.lacking(Family.RIGHTS).isNotEmpty()) return@run
            val found = Family.find(api)
            options.edit { putLong(Stored.FAMILY_LOOKED, today) }
            // Signed out, or chosen by hand, in the meantime.
            if (found == null || album != null || hasLeft || this.link?.userId != link.userId) return@run
            enter(found, isNew = true)
            look(link)
        }
    }

    /** The person is back after a while: the others may have sorted meanwhile. */
    fun comeBack() {
        if (lookedAt > 0 && SystemClock.elapsedRealtime() - lookedAt > WHILE) look()
    }

    /** Some sorting was done: the others see it. Nothing at all for who does not take part. */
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
        enter(album, isNew = false)
        look()
    }

    private fun enter(
        album: SharedAlbum,
        isNew: Boolean,
    ) {
        options.edit {
            putString(Stored.FAMILY, album.id)
            putString(Stored.FAMILY_NAME, album.name)
            putBoolean(Stored.FAMILY_NEW, isNew)
            remove(Stored.FAMILY_LEFT)
        }
        change {
            it.copy(isOn = true, album = album.name, isNew = isNew, hasLeft = false, isGone = false, scores = null)
        }
    }

    /** The person knows, and stays. */
    fun stay() {
        options.edit { remove(Stored.FAMILY_NEW) }
        change { it.copy(isNew = false) }
    }

    fun leave() {
        val left = album ?: return
        run { link ->
            Family(link.api(), link.userId, left).leave()
            // Only now: else the score would stay there, with nobody to take it back.
            quit()
            options.edit { putBoolean(Stored.FAMILY_LEFT, true) }
            change { it.copy(hasLeft = true) }
            show()
        }
    }

    private fun look() {
        if (album != null) run(::look)
    }

    private fun look(link: Connection) {
        val album = album ?: return
        val api = link.api()
        val family = Family(api, link.userId, album)
        val now = state.value
        // Nothing to show yet is not a score.
        if (now.sorted > 0) family.share(now.sorted, now.spareBytes, now.week.sum())
        told = now.sorted
        val scores = family.scores()
        lookedAt = SystemClock.elapsedRealtime()
        change { it.copy(scores = scores) }
        // Chosen with an earlier version, which did not keep it.
        if (now.family.album == null) {
            val name = api.sharedAlbums().firstOrNull { it.id == album }?.name ?: return
            options.edit { putString(Stored.FAMILY_NAME, name) }
            change { it.copy(album = name) }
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
                            quit()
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

    /** Another person may sign in: nothing is left of the answers of this one. */
    fun forget() {
        quit()
        options.edit {
            remove(Stored.FAMILY_LEFT)
            remove(Stored.FAMILY_LOOKED)
        }
    }

    private fun quit() {
        told = -1
        lookedAt = 0
        options.edit {
            remove(Stored.FAMILY)
            remove(Stored.FAMILY_NAME)
            remove(Stored.FAMILY_NEW)
        }
        change { FamilyState(me = it.me) }
    }

    private fun change(change: (FamilyState) -> FamilyState) = state.update { it.copy(family = change(it.family)) }

    private companion object {
        const val WHILE = 10 * 60 * 1000L
    }
}
