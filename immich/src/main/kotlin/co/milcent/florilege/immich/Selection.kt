package co.milcent.florilege.immich

import co.milcent.florilege.engine.Photo
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** An album, as the list of albums tells it. */
@Serializable
data class Album(
    val id: String,
    @SerialName("albumName") val name: String,
    val assetCount: Int = 0,
    val endDate: String? = null,
    /** Immich changes it when photos are added, not when some leave. */
    val updatedAt: String? = null,
    @SerialName("albumThumbnailAssetId") val cover: String? = null,
)

/** The photos and videos taken in one month. */
@Serializable
internal data class Month(
    @SerialName("timeBucket") val first: String,
    val count: Int,
)

/** The part of the library to sort: an album, or the photos taken between two days, both included (yyyy-mm-dd). */
@Serializable
data class Selection(
    val album: Album? = null,
    val from: String? = null,
    val to: String? = null,
) {
    /**
     * For the server, which counts in universal time: a day more on each side, whatever the time zone of the photo.
     * [holds] then decides.
     */
    internal fun taken(): Taken? =
        if (from == null && to == null) {
            null
        } else {
            Taken(
                lte = to?.let { "${LocalDate.parse(it).plusDays(2)}T00:00:00Z" },
                gte = from?.let { "${LocalDate.parse(it).minusDays(1)}T00:00:00Z" },
            )
        }

    internal fun holds(photo: Photo): Boolean {
        val day = Math.floorDiv(photo.takenAt, DAY)
        return (from == null || day >= day(from)) && (to == null || day <= day(to))
    }

    companion object {
        private const val DAY = 24 * 3_600_000L

        fun of(
            from: LocalDate,
            to: LocalDate,
        ) = Selection(from = minOf(from, to).toString(), to = maxOf(from, to).toString())

        private fun day(text: String) = LocalDate.parse(text).toEpochDay()
    }
}
