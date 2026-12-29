package co.milcent.florilege

import android.icu.util.TimeZone
import java.time.LocalDate

/** By whole months, as people speak of them. Never a holiday: those depend on the country and the beliefs of each one. */
enum class Season {
    SPRING,
    SUMMER,
    AUTUMN,
    WINTER,
    ;

    companion object {
        /**
         * The one outside, as far as the phone knows without a place nor a network: its time zone gives the country. Null in
         * the tropics and in doubt: no snow for who has never seen any.
         */
        fun of(
            day: LocalDate,
            zone: String =
                java.util.TimeZone
                    .getDefault()
                    .id,
        ): Season? {
            val country = country(zone)
            val isSouth = country in SOUTH
            if ((!isSouth && country !in NORTH) || zone in HOT) return null
            // March is the first month of a season, on both sides.
            val quarter = Math.floorMod(day.monthValue - 3, 12) / 3
            return entries[(quarter + if (isSouth) 2 else 0) % 4]
        }

        private fun country(zone: String): String? =
            try {
                TimeZone.getRegion(zone)
            } catch (_: IllegalArgumentException) {
                // Not a place: "GMT+2".
                null
            }

        /** Where the four seasons are those of the drawings. Those that are left out see the app as it always was. */
        private val NORTH =
            listOf(
                "AD AL AT AX BA BE BG BY CH CY CZ DE DK EE ES FI FO FR GB GG GI GR HR HU IE IM IS IT JE LI LT LU LV",
                "MC MD ME MK MT NL NO PL PT RO RS RU SE SI SJ SK SM TR UA VA XK",
                "AM AZ CN DZ GE IL IR JO JP KG KP KR KZ LB MA MN PS SY TJ TM TN UZ",
                "CA PM US",
            ).flatMapTo(HashSet()) { it.split(' ') }
        private val SOUTH = "AR AU CL FK LS NZ UY ZA".split(' ').toSet()

        /** Too warm, in a country that is not. */
        private val HOT =
            setOf("Pacific/Honolulu", "US/Hawaii", "Australia/Darwin", "Australia/Brisbane", "Australia/Lindeman") +
                setOf("Australia/North", "Australia/Queensland")
    }
}
