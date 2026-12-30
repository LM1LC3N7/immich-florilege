package co.milcent.florilege.immich

import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeParseException

/** What one person sorted, as they chose to show it. */
data class FamilyScore(
    val userId: String,
    val name: String,
    val photos: Int,
    /** Of what was not kept. */
    val bytes: Long,
    /** Photos sorted in the last seven days. */
    val week: Int,
)

/** An album that several people see, where they may write. */
data class SharedAlbum(
    val id: String,
    val name: String,
    val people: Int,
)

/**
 * The scores of a family, in an album that it already shares: each one leaves a comment there and nothing else, which Immich
 * shows as it is to those who do not have the app. No other server.
 */
class Family(
    private val api: ImmichApi,
    private val userId: String,
    private val album: String,
) {
    /** The best week first. */
    @Throws(IOException::class)
    fun scores(now: Instant = Instant.now()): List<FamilyScore> =
        api
            .comments(album)
            .sortedByDescending { it.createdAt }
            .distinctScores()
            .map { (comment, score) ->
                // Nothing since: this week is another one.
                if (comment.isFrom(now)) score else score.copy(week = 0)
            }.sortedWith(compareByDescending<FamilyScore> { it.week }.thenByDescending { it.photos })

    /** Takes the place of the last one: never two of the same person, never none. */
    @Throws(IOException::class)
    fun share(
        photos: Int,
        bytes: Long,
        week: Int,
    ) {
        val text = write(photos, bytes, week)
        val before = mine()
        // The same words are only written again when their week is about to end.
        if (before.singleOrNull()?.let { it.comment == text && it.isFrom(Instant.now().plus(DAY)) } == true) return
        api.comment(album, text)
        before.forEach(::remove)
    }

    /** Nothing is left of this person's scores. Their other comments stay. */
    @Throws(IOException::class)
    fun leave() = mine().forEach(::remove)

    private fun remove(comment: Comment) {
        try {
            api.removeComment(comment.id)
        } catch (e: ImmichException) {
            // Another phone of the same person was faster.
            if (e.status != 400 && e.status != 404) throw e
        }
    }

    private fun mine() = api.comments(album).filter { it.user.id == userId && read(it) != null }

    private fun List<Comment>.distinctScores() =
        mapNotNull { comment -> read(comment)?.let { comment to it } }.distinctBy { (_, score) -> score.userId }

    private fun Comment.isFrom(now: Instant) =
        try {
            Duration.between(Instant.parse(createdAt), now) < WEEK
        } catch (_: DateTimeParseException) {
            false
        }

    companion object {
        private const val NAME = "florilege"
        private const val MOST_LOOKED = 20

        /**
         * The album that is there for the scores: where somebody shows theirs already, else the one that has the name of the app.
         * Null for any other: figures do not belong in an album shared with who knows whom.
         */
        @Throws(IOException::class)
        fun find(api: ImmichApi): SharedAlbum? {
            val (named, others) =
                api.sharedAlbums().partition { NAME in it.name.lowercase().replace('è', 'e') }
            val likely = (named + others).take(MOST_LOOKED)
            val scores = likely.associateWith { count(api, it) }
            return likely.maxByOrNull { scores.getValue(it) }?.takeIf { scores.getValue(it) > 0 }
                ?: named.firstOrNull()
        }

        private fun count(
            api: ImmichApi,
            album: SharedAlbum,
        ) = try {
            api
                .comments(album.id)
                .mapNotNull(::read)
                .distinctBy { it.userId }
                .size
        } catch (e: ImmichException) {
            // No longer shared since the list was read.
            if (e.status != 400 && e.status != 404) throw e
            0
        }

        /** What a key must allow, beside looking. */
        val RIGHTS = listOf("activity.create", "activity.read", "activity.delete")

        private val DAY = Duration.ofDays(1)
        private val WEEK = Duration.ofDays(7)

        /** Pictures and figures: the same in every language, and clear to who reads it in Immich. Never to be changed. */
        private val SCORE = Regex("""🌸 Florilège · 📷 (\d{1,8}) · 💾 (\d{1,6})\.(\d) GB · 🔥 (\d{1,7})""")
        private const val TENTH = 100_000_000L

        internal fun write(
            photos: Int,
            bytes: Long,
            week: Int,
        ): String {
            val tenths = bytes / TENTH
            return "🌸 Florilège · 📷 $photos · 💾 ${tenths / 10}.${tenths % 10} GB · 🔥 $week"
        }

        /** Null for any other comment. */
        internal fun read(comment: Comment): FamilyScore? {
            val (photos, whole, tenth, week) = SCORE.matchEntire(comment.comment.orEmpty())?.destructured ?: return null
            return FamilyScore(
                comment.user.id,
                comment.user.name,
                photos.toInt(),
                (whole.toLong() * 10 + tenth.toLong()) * TENTH,
                week.toInt(),
            )
        }
    }
}
