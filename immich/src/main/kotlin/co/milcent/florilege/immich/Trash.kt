package co.milcent.florilege.immich

import java.io.IOException

/** What the person decided for one scene. */
data class Decision(
    val kept: Set<String>,
    val spare: Set<String>,
    /** False when only copies were put aside: what stays may still be compared to other photos. */
    val sorts: Boolean = true,
)

/** What was done of it. */
data class Applied(
    /** Now in the trash of Immich, even when they were there already. */
    val trashed: Set<String> = emptySet(),
    /** Not kept, but left where they are: see [Trash.apply]. */
    val spared: Int = 0,
)

/** The server would delete for good what is put in the trash: nothing may be sent there. */
class TrashOffException : IOException("The trash is turned off on the server")

/** Carries out the decisions, where the photos are. */
interface Bin {
    @Throws(IOException::class)
    fun apply(decision: Decision): Applied

    /** The photos come back, and none of them counts as sorted any more. */
    @Throws(IOException::class)
    fun undo(decision: Decision)

    /** One photo comes back, for good: it counts as sorted, and is not proposed again. */
    @Throws(IOException::class)
    fun recover(id: String)

    /** Those of [ids] that are still in the trash, in the same order. */
    @Throws(IOException::class)
    fun stillThere(ids: List<String>): List<String>
}

/**
 * Applies the decisions on the server: the kept photos get a tag, the others go to the trash of Immich, where they can
 * be found again for some time. Each step can be done twice without harm, so a lost connection only means starting again.
 */
class Trash(
    private val api: ImmichApi,
    private val userId: String,
) : Bin {
    private var tag: String? = null

    /**
     * The answer may be hours old: everything is looked at again before touching anything. A photo stays where it is
     * when it is not the person's own, or became a favorite, rated, edited, captioned or part of a stack; and the whole
     * scene stays as it is when a photo to keep is gone, for instance sorted differently from another phone.
     */
    @Throws(IOException::class)
    override fun apply(decision: Decision): Applied {
        if (api.trashDays() == null) throw TrashOffException()
        val kept = decision.kept.mapNotNull(::own).filter { !it.isTrashed }
        val (there, spare) = (decision.spare - decision.kept).mapNotNull(::own).partition { it.isTrashed }
        val isWhole = kept.size == decision.kept.size
        // The answer of the server may have been lost last time: they went there, and nothing told it.
        val gone = if (isWhole) there.mapTo(HashSet()) { it.id } else emptySet()
        val allowed =
            spare.filter { isWhole && it.hasDate && it.toPhoto().run { !isProtected && !isStacked } }
        val to = kept.map { it.id }
        val removable = allowed.filter { to.isEmpty() || inherit(it.id, to) }
        // What stays first: cut in the middle, this must never leave a removal without the rest.
        val stay = kept + (spare - removable.toSet())
        if (stay.isNotEmpty() && decision.sorts) api.tag(tagId(), stay.map { it.id })
        if (removable.isEmpty()) return Applied(gone, spare.size)
        val ids = removable.map { it.id }
        api.trash(ids)
        return Applied(gone + ids, spare.size - ids.size)
    }

    /** One photo comes back, for good: it counts as sorted, and is not proposed again. */
    @Throws(IOException::class)
    override fun recover(id: String) {
        api.restore(listOf(id))
        api.tag(tagId(), listOf(id))
    }

    /** Those of [ids] that are still in the trash, in the same order. */
    @Throws(IOException::class)
    override fun stillThere(ids: List<String>): List<String> =
        ids.filter { id -> unlessGone { api.asset(id) }?.let { it.isTrashed && it.ownerId == userId } == true }

    /** The photos come back from the trash, and none of them counts as sorted any more. */
    @Throws(IOException::class)
    override fun undo(decision: Decision) {
        // One at a time: a single one that is gone for good would have the server refuse them all.
        decision.spare.forEach { id -> unlessGone { api.restore(listOf(id)) } }
        if (decision.sorts) {
            api.sortedTags().forEach { tag ->
                api.untag(tag, (decision.kept + decision.spare).toList())
            }
        }
    }

    private fun tagId(): String = tag ?: api.createTag(TAG).also { tag = it }

    private fun own(id: String): Asset? = unlessGone { api.asset(id) }?.takeIf { it.ownerId == userId }

    /**
     * An album must not lose its moment: a photo that is kept takes the place of the one that goes. False when an album
     * does not take it: the other one stays then.
     */
    private fun inherit(
        from: String,
        to: List<String>,
    ): Boolean {
        val present = to.flatMapTo(HashSet()) { api.albums(it) }
        for (album in api.albums(from) - present) {
            try {
                api.addToAlbum(album, to)
            } catch (e: ImmichException) {
                // An album of somebody else, where this person may only look. Any other failure stops here, before the
                // removal: it is done again later, else the album would lose its moment without a word.
                if (e.status !in NO_ACCESS) throw e
                return false
            }
        }
        return true
    }

    /** Immich gives the same answer for a photo that is gone and for one of somebody else. */
    private fun <T> unlessGone(call: () -> T): T? =
        try {
            call()
        } catch (e: ImmichException) {
            if (e.status != 400 && e.status != 404) throw e
            null
        }

    companion object {
        /** Seen in Immich among the tags. Never to be renamed: it tells what was sorted, whatever the phone. */
        const val TAG = "Florilège"

        /** What Immich answers for an album that is gone, or where nothing may be added. */
        private val NO_ACCESS = setOf(400, 403, 404)

        /** With the name that the app had while it was being tried: what was sorted then stays sorted. */
        internal val TAGS = setOf(TAG, "Tri photos")
    }
}
