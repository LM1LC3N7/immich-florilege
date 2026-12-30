@file:Suppress("ktlint:standard:package-name", "ktlint:standard:filename")

package android.icu.util

object TimeZone {
    private val known = HashMap<String, String>()

    /** The country of a time zone. A browser only tells the zones of a country: all of them are asked, once. */
    fun getRegion(zone: String): String =
        known.getOrPut(zone) { region(zone) }.ifEmpty { throw IllegalArgumentException("Not a place") }
}

private fun region(zone: String): String =
    js(
        """{
            const letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
            for (const a of letters) for (const b of letters) {
                try {
                    const country = new Intl.Locale("und-" + a + b);
                    const zones = country.getTimeZones ? country.getTimeZones() : country.timeZones;
                    if (zones && zones.includes(zone)) return country.region;
                } catch (e) {}
            }
            return "";
        }""",
    )
