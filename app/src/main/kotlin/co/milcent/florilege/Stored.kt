package co.milcent.florilege

import android.content.SharedPreferences
import co.milcent.florilege.immich.Selection
import kotlinx.serialization.json.Json

/** What is remembered beside the answers: all the names in one place, since signing out forgets several of them at once. */
internal object Stored {
    /** The first series was found: what follows waits for the person. */
    const val SEARCHED = "searched"

    /** The next series and the videos get ready while the phone charges. */
    const val PREPARES = "prepares"

    /** That was offered on a whole screen, once. */
    const val CHARGE_TOLD = "chargeTold"

    /** When it last worked, and the series that were ready. */
    const val PREPARED_AT = "preparedAt"
    const val PREPARED = "prepared"
    const val LISTED_AT = "listedAt"

    /** When all the copies of photos were found. */
    const val COPIES_AT = "copiesAt"
    const val SERIES_SIZE = "seriesSize"
    const val ORDER = "order"
    const val TRASH = "trash"
    const val BY_KEY = "byKey"
    const val BY_SSO = "bySso"
    const val PHONE = "phone"

    /** Android asked once already, and the person said yes. */
    const val CONFIRMED = "phoneConfirmed"
    const val MANAGE_TOLD = "manageTold"
    const val LOCAL = "local"
    const val SELECTION = "selection"

    /** With other rules, there may be something to compare again. */
    const val DONE_ALBUMS = "done-albums-${AnswerStore.RULES}"

    /** Photos sorted that the answers of this phone do not tell. */
    const val EARLIER = "earlier"

    /** Which of the counters kept in Immich is the one of this phone: see [Backup]. */
    const val COUNTER = "counter"

    /** The album where the family compares its scores, and its name. */
    const val FAMILY = "familyAlbum"
    const val FAMILY_NAME = "familyAlbumName"

    /** The app found that album by itself, and the person has not answered yet. */
    const val FAMILY_NEW = "familyNew"

    /** The person took their figures back: the app never puts them there again by itself. */
    const val FAMILY_LEFT = "familyLeft"

    /** The last day when such an album was looked for. */
    const val FAMILY_LOOKED = "familyLooked"
    const val LATER_TOLD = "laterTold"
    const val CHECK_UPDATES = "checkUpdates"
    const val ALWAYS_EXPLAIN = "alwaysExplain"

    /** Old photos that must not come back on the home screen: their names in Immich, nothing else. */
    const val HIDDEN_MEMORIES = "hiddenMemories"
}

/** A copy: Android wants its own left as it is. */
internal fun SharedPreferences.hiddenMemories(): Set<String> =
    getStringSet(Stored.HIDDEN_MEMORIES, null).orEmpty().toSet()

/** The part of the library being sorted; null for all of it. */
internal fun SharedPreferences.selection(): Selection? =
    getString(Stored.SELECTION, null)?.let { runCatching { Json.decodeFromString<Selection>(it) }.getOrNull() }
