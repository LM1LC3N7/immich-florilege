package co.milcent.florilege.immich

import kotlinx.serialization.json.JsonObject
import java.io.IOException

/**
 * The figures of the app, kept in Immich for the day it is installed again. Immich has no place for what an app knows of a
 * person, only for what it knows of a photo ("metadata", which nobody sees): they are on the [COPIES] oldest photos that carry
 * the tag of the app, so that losing one of them loses nothing.
 *
 * Each installation has a counter of its own and never writes another one: two phones cannot erase each other's.
 */
class FigureNotes(
    private val api: ImmichApi,
) {
    /** Photos known to hold some of the counters. */
    private var holders = emptySet<String>()

    /** The counters, by installation. Empty when nothing was ever written, or sorted. */
    @Throws(IOException::class)
    fun read(): Map<String, JsonObject> {
        val found = api.oldestSorted(DEPTH).associateWith(::notes)
        holders = found.filterValues { it.isNotEmpty() }.keys
        return found.values
            .flatten()
            // Left behind on a photo that is no longer among the oldest: it may be out of date.
            .sortedBy { it.updatedAt }
            .associate { it.key.removePrefix(PREFIX) to it.value }
    }

    /**
     * False when there is no photo to write on. [others], as [read] gave them, only go where they are missing: older photos
     * may have been sorted since.
     */
    @Throws(IOException::class)
    fun write(
        installation: String,
        figures: JsonObject,
        others: Map<String, JsonObject>,
    ): Boolean {
        val photos = api.oldestSorted(COPIES)
        for (photo in photos) {
            val there = notes(photo).mapTo(HashSet()) { it.key }
            val missing = others.filterKeys { it != installation && PREFIX + it !in there }
            api.setMetadata(photo, (missing + (installation to figures)).mapKeys { PREFIX + it.key })
        }
        // Only once they are elsewhere.
        for (photo in holders - photos.toSet()) if (photos.isNotEmpty()) erase(photo)
        if (photos.isNotEmpty()) holders = photos.toSet()
        return photos.isNotEmpty()
    }

    private fun notes(photo: String) = api.metadata(photo).filter { it.key.startsWith(PREFIX) }

    private fun erase(photo: String) {
        try {
            notes(photo).forEach { api.removeMetadata(photo, it.key) }
        } catch (e: ImmichException) {
            // Gone meanwhile, and what it held with it.
            if (e.status != 400 && e.status != 404) throw e
        }
    }

    companion object {
        /** What a key must allow to write them. */
        val RIGHTS = listOf("asset.update")

        /** Never to be changed: it finds what was written before. */
        private const val PREFIX = "co.milcent.florilege."
        private const val COPIES = 3

        /** Tags may have been put on older photos by something else than the app. */
        private const val DEPTH = 10
    }
}
