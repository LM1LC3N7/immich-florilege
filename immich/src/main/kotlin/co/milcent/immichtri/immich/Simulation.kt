package co.milcent.immichtri.immich

import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Candidates
import co.milcent.immichtri.engine.FaceReader
import co.milcent.immichtri.engine.Fingerprint
import co.milcent.immichtri.engine.Grouping
import co.milcent.immichtri.engine.Photo
import co.milcent.immichtri.engine.Quality
import co.milcent.immichtri.engine.Ranking
import co.milcent.immichtri.engine.Raster
import co.milcent.immichtri.engine.Shot
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.IOException
import kotlin.random.Random

/** Decodes a preview; null for a format the device does not read. */
fun interface PictureDecoder {
    fun decode(bytes: ByteArray): Raster?
}

sealed interface Progress {
    data class Listing(
        val photos: Int,
    ) : Progress

    data class Comparing(
        val done: Int,
        val total: Int,
    ) : Progress

    data class Found(
        val advice: Advice,
    ) : Progress

    /** These photos have nothing in common after all: no need to look at them again. */
    data class Nothing(
        val photoIds: Set<String>,
    ) : Progress
}

/** Goes through the library and proposes, scene by scene. Only ever reads. */
class Simulation(
    private val api: ImmichApi,
    private val decoder: PictureDecoder,
    private val faceReader: FaceReader,
    private val ranking: Ranking = Ranking(),
) {
    /**
     * [seed] fixes the order: scenes of all years come mixed, and in the same order after a restart.
     * Groups with a photo in [seen] are left out.
     */
    fun run(
        seed: Long,
        seen: Set<String> = emptySet(),
    ): Flow<Progress> =
        flow {
            val library = ArrayList<Asset>()
            var cursor: String? = null
            do {
                currentCoroutineContext().ensureActive()
                val page = api.photos(cursor)
                library += page.items.filter { !it.isTrashed && !it.isOffline }
                cursor = page.nextCursor
                emit(Progress.Listing(library.size))
            } while (cursor != null)

            val serverGroups = api.duplicates().flatMap { g -> g.assets.map { it.id to g.duplicateId } }.toMap()
            val photos = library.map { it.toPhoto(serverGroups[it.id]) }
            val groups =
                Candidates
                    .find(photos)
                    .shuffled(Random(seed))
                    .filter { group -> group.none { it.id in seen } }
            groups.forEachIndexed { i, group ->
                emit(Progress.Comparing(i, groups.size))
                val shots =
                    group.mapNotNull { photo ->
                        currentCoroutineContext().ensureActive()
                        measure(photo)
                    }
                val scenes = Grouping.scenes(shots).filter { it.size > 1 }
                scenes.forEach { emit(Progress.Found(ranking.advise(it))) }
                // An unread photo may be readable next time.
                if (scenes.isEmpty() && shots.size == group.size) {
                    emit(Progress.Nothing(group.mapTo(HashSet()) { it.id }))
                }
            }
            emit(Progress.Comparing(groups.size, groups.size))
        }

    /** A photo that cannot be read takes no part in the comparison, so nothing is proposed for it. */
    private fun measure(photo: Photo): Shot? {
        val image =
            try {
                decoder.decode(api.preview(photo.id))
            } catch (e: ImmichException) {
                if (e.status == 401 || e.status == 403) throw e
                null
            } ?: return null
        val faces = optional { api.faces(photo.id) }.mapNotNull { it.toBox() }
        val text = optional { api.text(photo.id) }.joinToString(" ") { it.text }
        return Shot(
            photo = photo,
            fingerprint = Fingerprint.of(image),
            quality = Quality.of(image),
            faces = faces,
            readings = faces.map { faceReader.read(image, it) },
            text = text,
        )
    }

    /** Faces and text may be turned off on the server; a lost network still stops everything. */
    @Throws(IOException::class)
    private fun <T> optional(call: () -> List<T>): List<T> =
        try {
            call()
        } catch (e: ImmichException) {
            if (e.status == 401) throw e
            emptyList()
        }
}
