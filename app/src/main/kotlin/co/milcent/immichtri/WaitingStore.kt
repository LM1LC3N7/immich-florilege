package co.milcent.immichtri

import android.content.Context
import android.util.AtomicFile
import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Confidence
import co.milcent.immichtri.engine.Criterion
import co.milcent.immichtri.engine.Detail
import co.milcent.immichtri.engine.Photo
import co.milcent.immichtri.engine.Reason
import co.milcent.immichtri.engine.Verdict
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
) {
    constructor(advice: Advice) : this(
        photos = advice.photos.map { WaitingPhoto(it.id, it.takenAt, it.width, it.height) },
        best = advice.best.id,
        remove = advice.remove,
        confidence = advice.confidence,
        reasons = advice.reasons,
        details = advice.details.mapValues { (_, it) -> WaitingDetail(it.verdict, it.values, it.weights) },
    )

    fun toAdvice(): Advice {
        val photos = photos.map { Photo(it.id, "", it.takenAt, it.width, it.height) }
        return Advice(
            photos = photos,
            best = photos.first { it.id == best },
            remove = remove,
            confidence = confidence,
            reasons = reasons,
            details = details.mapValues { (_, it) -> Detail(it.verdict, it.values, it.weights) },
        )
    }
}

@Serializable
private data class Waiting(
    /** Another version of the application may choose otherwise. */
    val version: String,
    val scenes: List<WaitingScene>,
)

/** The scenes found and not answered yet, so that the next start has something to show at once. */
class WaitingStore(
    context: Context,
    private val version: String,
) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "waiting.json"))

    fun load(): List<Advice> =
        try {
            val saved = Json.decodeFromString(Waiting.serializer(), file.readFully().decodeToString())
            if (saved.version == version) saved.scenes.map { it.toAdvice() } else emptyList()
        } catch (_: IOException) {
            emptyList()
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: NoSuchElementException) {
            emptyList()
        }

    @Throws(IOException::class)
    fun save(scenes: List<Advice>) {
        val waiting = Waiting(version, scenes.map(::WaitingScene))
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
