package co.milcent.florilege

import android.content.Context
import android.util.AtomicFile
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Criterion
import co.milcent.florilege.engine.Detail
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Reason
import co.milcent.florilege.engine.Verdict
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/** Only what the screens show: neither the names nor the places of the photos. */
@Serializable
private data class WaitingPhoto(
    val id: String,
    val takenAt: Long,
    val width: Int,
    val height: Int,
    val fileSize: Long = 0,
)

@Serializable
private data class WaitingDetail(
    val verdict: Verdict,
    val values: Map<Criterion, Double>,
    val weights: Map<Criterion, Double>,
)

@Serializable
private data class WaitingScene(
    val photos: List<WaitingPhoto>,
    val best: String,
    val remove: Set<String>,
    val confidence: Confidence,
    val reasons: List<Reason>,
    val details: Map<String, WaitingDetail>,
    val isCopies: Boolean = false,
) {
    constructor(advice: Advice) : this(
        photos = advice.photos.map { WaitingPhoto(it.id, it.takenAt, it.width, it.height, it.fileSize) },
        best = advice.best.id,
        remove = advice.remove,
        confidence = advice.confidence,
        reasons = advice.reasons,
        details = advice.details.mapValues { (_, it) -> WaitingDetail(it.verdict, it.values, it.weights) },
        isCopies = advice.isCopies,
    )

    fun toAdvice(): Advice {
        val photos = photos.map { Photo(it.id, "", it.takenAt, it.width, it.height, fileSize = it.fileSize) }
        return Advice(
            photos = photos,
            best = photos.first { it.id == best },
            remove = remove,
            confidence = confidence,
            reasons = reasons,
            details = details.mapValues { (_, it) -> Detail(it.verdict, it.values, it.weights) },
            isCopies = isCopies,
        )
    }
}

@Serializable
private data class Waiting(
    /** Another version of the application may choose otherwise. */
    val version: String,
    val scenes: List<WaitingScene>,
    val later: List<WaitingScene> = emptyList(),
    val changes: Map<String, Set<String>> = emptyMap(),
)

/** The scenes to show next, and those the person put aside for later. */
data class Found(
    val next: List<Advice> = emptyList(),
    val later: List<Advice> = emptyList(),
    /** What the person already changed in them, by [Advice.key]. */
    val changes: Map<String, Set<String>> = emptyMap(),
) {
    /** Only the scenes where the person changed something. */
    fun corrected() = copy(next = next.filter { it.key in changes }, later = later.filter { it.key in changes })

    /** Without what was changed in scenes that are gone. */
    fun withoutOldChanges(): Found {
        val keys = (next + later).mapTo(HashSet()) { it.key }
        return copy(changes = changes.filterKeys { it in keys })
    }
}

/** The scenes found and not answered yet, so that the next start has something to show at once. */
class WaitingStore(
    context: Context,
    private val version: String,
    name: String = "waiting",
) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "$name.json"))

    fun load(): Found =
        try {
            val saved = Json.decodeFromString(Waiting.serializer(), file.readFully().decodeToString())
            if (saved.version == version) {
                Found(saved.scenes.map { it.toAdvice() }, saved.later.map { it.toAdvice() }, saved.changes)
            } else {
                Found()
            }
        } catch (_: IOException) {
            Found()
        } catch (_: SerializationException) {
            Found()
        } catch (_: NoSuchElementException) {
            Found()
        }

    @Throws(IOException::class)
    fun save(found: Found) {
        val waiting =
            Waiting(
                version,
                found.next.map(::WaitingScene),
                found.later.map(::WaitingScene),
                found.withoutOldChanges().changes,
            )
        val out = file.startWrite()
        try {
            out.write(Json.encodeToString(Waiting.serializer(), waiting).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }

    fun clear() = file.delete()
}
