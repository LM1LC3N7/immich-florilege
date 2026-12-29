package co.milcent.florilege.immich

/**
 * Finds the photos taken only to remember something for a while, with the search of Immich by meaning. It runs on the server
 * of the person, and always answers with something: the nearest photos first, without saying how near they are. The whole
 * matter is thus where to stop.
 *
 * What comes after a page is told by a cursor, and Immich takes the same one for other words. This gives a limit without any
 * threshold: the photos of a page are at most as far from [Subject.query] as its cursor. Then those that are farther than that
 * from everything that people keep ([DEAR]) are nearer to the reminder than to any of it. The others stay out, as does
 * whatever the server does not tell clearly. The farther the search goes, the harder this is: it runs dry by itself.
 *
 * [Cleaning] then reads what is written on those that are left. Measured in docs/moteur.md.
 */
internal class Reminders(
    private val api: ImmichApi,
) {
    /** One page of a subject: [Place.pass] says which one. Stops at the first page that gives nothing. */
    fun page(
        place: Place,
        filter: SearchFilter,
    ): Page {
        val subject = Subject.entries[place.pass]
        val page = api.smart(subject.query, filter, place.cursor, SIZE)
        val otherwise = if (place.pass < Subject.entries.lastIndex) Place(place.pass + 1) else null
        // The end of the library: nothing says how far these last ones are.
        val limit = page.nextCursor ?: return Page(emptyList(), otherwise, otherwise, page.items.size)

        fun among(ids: Set<String>) = filter.copy(or = ids.map { SearchBranch(id = Equals(it)) })

        /** Those that are farther than the page is from its own words. */
        fun beyond(
            words: String,
            ids: Set<String>,
        ): Set<String> =
            if (ids.isEmpty()) ids else api.smart(words, among(ids), limit, SIZE).items.mapTo(HashSet()) { it.id }

        var left: Set<String> = page.items.mapTo(HashSet()) { it.id }
        // An Immich that gives its cursor another meaning would fail here or below: then everything stays out.
        left = left - beyond(subject.other, left)
        for (words in DEAR + subject.but) left = left intersect beyond(words, left)
        // This search cannot be asked to leave the stacks out, and does not tell them.
        if (left.isNotEmpty()) {
            left =
                left intersect api.search(among(left), null, SIZE).items.mapTo(HashSet()) { it.id }
        }
        val found = page.items.filter { it.id in left }
        return Page(found, place.copy(cursor = limit), otherwise, page.items.size, subject.isPlain)
    }

    class Page(
        val items: List<Asset>,
        val next: Place?,
        /** Where to go on when nothing is found on this page, once looked at closely. */
        val otherwise: Place?,
        /** Photos that the search gave. */
        val seen: Int,
        /** Nothing has to be written on them. */
        val isPlain: Boolean = false,
    )

    /**
     * In English: every model of Immich understands it, and most of them nothing else. [other]: the same, said differently.
     * [but]: what people keep and that looks like this one only.
     */
    enum class Subject(
        val query: String,
        val other: String,
        val isPlain: Boolean = false,
        val but: List<String> = emptyList(),
    ) {
        LABEL("a close-up photo of a price tag in a shop", "a photo of a product label"),
        SCREEN("a photo of a computer or television screen", "a close-up photo of a screen displaying text"),
        PARKING(
            "a sign with the number of a parking space in a car park",
            "the level number painted on a wall in a parking garage",
        ),
        BOARD("a photo of notes on a whiteboard", "a whiteboard with handwriting"),

        /** Where the car was left: often without any number. */
        GARAGE(
            "a parked car in an underground parking garage",
            "a parking garage with concrete pillars",
            isPlain = true,
            but = CARS,
        ),
    }

    companion object {
        /** The car itself is the subject. */
        private val CARS = listOf("a beautiful car", "a vintage car at a car show", "a new car at a dealership")

        /** Large enough to hold something else than reminders, which sets the limit. */
        const val SIZE = 50

        /** What people keep, and what looks like a reminder without being one. Those that rule out the most come first. */
        val DEAR =
            listOf(
                "a page of a book",
                "a handwritten letter or a recipe",
                "a newspaper article",
                "an official document or a diploma",
                "a poster",
                "a painting or a drawing",
                "a child's drawing",
                "a photo of people",
                "clothes or shoes that somebody wears",
                "an old photograph",
                "a greeting card or an invitation",
                "a gravestone or a memorial plaque",
                "an ultrasound scan of a baby",
                "a museum exhibit",
                "a handmade craft or embroidery",
                "a building or a monument",
                "a landscape",
                "an animal",
                "food on a plate",
                "an ice cream or a cake",
                "a bottle of wine",
                "a medicine box",
                "a market stall",
                "a shop full of goods",
                "an object on a table",
                "a machine",
                "a computer on a desk",
                "a keyboard",
                "a sports stadium",
                "a concert or a show on a stage",
            )
    }
}
