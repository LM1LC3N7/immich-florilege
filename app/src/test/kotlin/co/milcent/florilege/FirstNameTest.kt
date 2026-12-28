package co.milcent.florilege

import org.junit.Assert.assertEquals
import org.junit.Test

class FirstNameTest {
    @Test
    fun `the first name is found whatever the order`() {
        val names =
            mapOf(
                "Jeanne MARTIN" to "Jeanne",
                "MARTIN Jeanne" to "Jeanne",
                "Jeanne Martin" to "Jeanne",
                "Anne-Lise  MARTIN" to "Anne-Lise",
                " Mamie " to "Mamie",
                "jeanne" to "jeanne",
                "JEANNE" to "JEANNE",
                "山田 花子" to "山田",
            )
        for ((name, first) in names) assertEquals(name, first, firstName(name))
    }
}
