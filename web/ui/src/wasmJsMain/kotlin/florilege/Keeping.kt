package co.milcent.florilege

import android.content.SharedPreferences
import co.milcent.florilege.immich.Bin
import co.milcent.florilege.immich.Connection
import co.milcent.florilege.immich.Credential
import co.milcent.florilege.immich.ImmichApi
import co.milcent.florilege.immich.ImmichException
import co.milcent.florilege.immich.ImmichSource
import co.milcent.florilege.immich.PhotoSource
import co.milcent.florilege.immich.Trash
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException

// What [Sending] and [HomeFacts] need around them, by the names that it has on the phone.

/** What the person answered: in memory, and in the browser before anything is done of it. */
internal class Answers(
    private val kept: SharedPreferences,
    /** False once the page is open elsewhere: what the other one keeps must not be replaced. */
    private val isHere: () -> Boolean,
    /** False when the browser refused to keep the last answers. */
    private val onWritten: (Boolean) -> Unit,
) {
    var session = kept.read(SESSION, Session.serializer()) ?: Session()
        private set

    /** Those that leave the list need no other place: Immich has them, in its trash or with the tag. */
    fun add(given: List<SavedAnswer>) = save(session.with(given) {})

    fun save(next: Session) {
        if (!isHere()) return
        session = next
        onWritten(kept.putString(SESSION, WIRE.encodeToString(Session.serializer(), next)))
    }

    companion object {
        const val SESSION = "session"
    }
}

/** The Immich of [link]: a page sees nothing else. */
internal class Library {
    var link: Connection? = null
    val isLocal = false
    val leftovers = HashSet<String>()

    fun source(): PhotoSource? = link?.let { ImmichSource(it.api(), it.userId) }

    /** What is not kept goes there; null when nothing may be removed. */
    fun bin(): Bin? = link?.takeIf { it.canTrash }?.let { Trash(it.api(), it.userId) }
}

internal fun Connection.api() = ImmichApi(origin, Credential.ApiKey(apiKey))

/** A page does not see the photos of the phone: nothing to do there. */
internal class PhoneMoves {
    fun noted(
        session: Session,
        @Suppress("unused") ids: Collection<String>,
        @Suppress("unused") toTrash: Boolean,
    ) = session

    fun sort(
        @Suppress("unused") asked: Boolean = false,
    ) = Unit
}

/** The figures are only kept in Immich by the phone: nginx lets nothing write them. The tag tells what was sorted. */
internal class Backup {
    suspend fun read(
        @Suppress("unused") api: ImmichApi,
        @Suppress("unused") canTrash: Boolean,
    ) = Unit
}

/** Nothing is told to the family from here, for the same reason. */
internal class FamilyScores {
    fun tell() = Unit
}

/** Types and status codes only: never an address, a name or a file name. */
internal class Journal {
    fun note(line: String) = write(line)

    fun log(
        what: String,
        cause: Throwable?,
    ) {
        val status = (cause as? ImmichException)?.status?.let { " $it" }.orEmpty()
        write(what + cause?.let { ": ${it::class.simpleName}$status" }.orEmpty())
    }
}

internal fun <T> SharedPreferences.read(
    name: String,
    type: KSerializer<T>,
): T? =
    try {
        getString(name, null)?.let { WIRE.decodeFromString(type, it) }
    } catch (_: SerializationException) {
        null
    }

private fun write(line: String): Unit = js("{ console.info(line); }")
