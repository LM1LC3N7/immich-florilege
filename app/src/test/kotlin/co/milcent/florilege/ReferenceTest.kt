package co.milcent.florilege

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.core.graphics.createBitmap
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Detail
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Verdict
import co.milcent.florilege.immich.LibraryCount
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * The look of the main screens against the pictures of src/test/screenshots. A wanted change: look at the new
 * ones, written by ./gradlew recordRoborazziDebug, and commit them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-w400dp-h860dp-mdpi")
class ReferenceTest {
    @get:Rule
    val compose = createComposeRule()

    private val detail = Detail(Verdict.BEST, emptyMap(), emptyMap())

    /** In the future: "7 years ago" would change the pictures each year. */
    private val series =
        List(3) { n ->
            val photos = List(3) { Photo("$it-$n", "", 4_102_444_800_000, 4000, 3000) }
            Advice(
                photos,
                photos[1],
                setOf("0-$n", "2-$n"),
                Confidence.LIKELY,
                emptyList(),
                photos.associate {
                    it.id to
                        detail
                },
            )
        }

    private val actions =
        Actions(
            signIn = { _, _, _, _ -> },
            signInWithKey = { _, _, _ -> },
            accept = {},
            change = { _, _ -> },
            goBack = {},
            renew = {},
            rewardSeen = {},
            retry = {},
            signOut = {},
            share = {},
            askHelp = {},
            reportProblem = {},
            setAlwaysExplain = {},
            setVisits = {},
            meet = {},
            visitorGone = {},
            forgetMishap = {},
            setSeriesSize = {},
            setOrder = {},
            update = {},
            setCheckUpdates = {},
            searchUpdate = {},
            setTrash = {},
            forgetTrash = {},
            applyTrial = {},
            tidy = {},
            leaveTidy = {},
            keepTidy = {},
            acceptTidy = {},
            backTidy = {},
            showRemoved = {},
            recover = {},
            select = { },
            showAlbums = {},
            setPhone = {},
            allowPhone = {},
            managePhone = {},
            tellReady = {},
            allow = {},
            forgetAsk = {},
            usePhone = {},
            linkImmich = {},
            forgetImmich = {},
            followLeftovers = {},
            askPhone = {},
            picture = { id, _ -> stripes(id) },
        )

    private fun stripes(id: String): Bitmap {
        val colors = listOf(Color.rgb(200, 120, 60), Color.rgb(60, 140, 90), Color.rgb(70, 100, 180))
        val bitmap = createBitmap(400, 300)
        val canvas = Canvas(bitmap)
        canvas.drawColor(colors[id[0] - '0'])
        val paint = Paint().apply { color = Color.WHITE }
        for (x in 0 until 400 step 80) canvas.drawRect(x.toFloat(), 0f, x + 20f, 300f, paint)
        return bitmap
    }

    private fun show() {
        val state =
            UiState(
                signedIn = true,
                waiting = series,
                finished = true,
                userName = "Mamie",
                library = LibraryCount(12_345, 678),
                answered = 40,
                agreed = 34,
                sorted = 87,
                spare = 47,
                spareBytes = 312_000_000,
                today = LocalDate.of(2100, 1, 1),
                run = 3,
                trophies = setOf(Trophy.FIRST, Trophy.LIGHT),
                week = listOf(12, 0, 24, 8, 0, 31, 12),
            )
        compose.setContent { TriTheme { TriApp(state, actions) } }
    }

    private fun compare(name: String) =
        compose.onRoot().captureRoboImage(
            "src/test/screenshots/$name.png",
            // Two machines may smooth the letters differently.
            RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.005f)),
        )

    private fun openScene() {
        compose.onNodeWithText("Continuer le tri").performClick()
        compose.onAllNodesWithText("1 gardée sur 3", useUnmergedTree = true)[0].performClick()
    }

    @Test
    fun home() {
        show()
        compare("home")
    }

    @Test
    fun series() {
        show()
        compose.onNodeWithText("Continuer le tri").performClick()
        compare("series")
    }

    @Test
    @Config(qualifiers = "+night")
    fun `scene in the dark`() {
        show()
        openScene()
        compare("scene-dark")
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-mdpi", fontScale = 2f)
    fun `series with the largest text on a small phone`() {
        show()
        compose.onNodeWithText("Continuer le tri").performClick()
        compare("series-large-text")
    }

    @Test
    fun `zoomed photo`() {
        show()
        openScene()
        compose.onAllNodesWithText("Agrandir")[0].performClick()
        compose.onNodeWithText("Zoomer").performClick()
        compare("viewer-zoomed")
    }
}
