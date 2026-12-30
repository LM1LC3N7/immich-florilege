package co.milcent.florilege

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Criterion
import co.milcent.florilege.engine.Detail
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Reason
import co.milcent.florilege.engine.Verdict
import co.milcent.florilege.immich.LibraryCount
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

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

    private fun actions(picture: (String) -> Bitmap) =
        Actions(
            findServer = {},
            forgetServer = {},
            signIn = { _, _, _, _ -> },
            signInWithKey = { _, _, _ -> },
            signInWithSso = { _, _ -> },
            accept = {},
            change = { _, _ -> },
            goBack = {},
            renew = {},
            rewardSeen = {},
            prizeSeen = {},
            retry = {},
            signOut = {},
            share = {},
            askHelp = {},
            reportProblem = {},
            setAlwaysExplain = {},
            setVisits = {},
            setPrepares = {},
            offerCharge = {},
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
            showMonths = {},
            tidyMonth = {},
            films = Films { null },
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
            seeMemory = {},
            leaveMemory = {},
            hideMemory = { _, _ -> },
            openInImmich = {},
            renewKey = {},
            showFamily = {},
            joinFamily = {},
            leaveFamily = {},
            stayInFamily = {},
            albumsOf = { null },
            picture = { id, _ -> picture(id) },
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
        compose.setContent { TriTheme { TriApp(state, actions(::stripes)) } }
    }

    private fun compare(name: String) =
        compose.onRoot().captureRoboImage(
            "src/test/screenshots/$name.png",
            // Two machines may smooth the letters differently.
            RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.005f)),
        )

    private fun openScene() {
        compose.onNodeWithText("Continuer le tri").performClick()
        compose.onAllNodesWithText("Comparer les 3 photos")[0].performScrollTo().performClick()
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
        compose.onNodeWithContentDescription("Photo 1").performTouchInput { doubleClick() }
        compare("viewer-zoomed")
    }

    /** Those of the README, not compared: written in docs/captures when CAPTURES is set. */
    @Test
    @Config(qualifiers = "fr-w400dp-h860dp-xhdpi")
    fun `pictures of the README in French`() = captures("fr")

    @Test
    @Config(qualifiers = "en-w400dp-h860dp-xhdpi")
    fun `pictures of the README in English`() = captures("en")

    private fun captures(language: String) {
        assumeTrue(System.getenv("CAPTURES") != null)
        val context = ApplicationProvider.getApplicationContext<Application>()
        val folder = File("../docs/captures")

        fun save(name: String) {
            compose.waitForIdle()
            File(folder, "$name-$language.webp").outputStream().use {
                compose
                    .onRoot()
                    .captureToImage()
                    .asAndroidBitmap()
                    .compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, it)
            }
        }
        val state =
            UiState(
                signedIn = true,
                trash = true,
                waiting =
                    listOf(
                        // The best one in the middle: the others show on both sides.
                        scene(
                            LocalDate.of(2023, 6, 13),
                            Triple("flower-2", 0.42, 0.95),
                            Triple("flower-1", 1.0, 0.97),
                            Triple("flower-3", 0.9, 0.55),
                        ),
                        scene(
                            LocalDate.of(2020, 7, 15),
                            Triple("sunset-1", 1.0, 0.97),
                            Triple("sunset-2", 0.71, 0.95),
                        ),
                        scene(
                            LocalDate.of(2019, 4, 11),
                            Triple("butterfly-1", 1.0, 0.97),
                            Triple("butterfly-2", 0.8, 0.95),
                        ),
                    ),
                finished = true,
                alwaysExplain = true,
                userName = "Jeanne MARTIN",
                library = LibraryCount(12_345, 678),
                answered = 40,
                agreed = 34,
                sorted = 640,
                spare = 310,
                // Always the same: only what really changed is written again.
                today = LocalDate.of(2027, 6, 10),
                run = 3,
                week = listOf(12, 0, 24, 8, 0, 31, 12),
                memories =
                    MemoryState(
                        listOf("sunset-1" to 2019, "flower-1" to 2023, "butterfly-1" to 2024).map { (id, year) ->
                            val time = LocalDate.of(year, 6, 12).atTime(12, 0).toInstant(ZoneOffset.UTC)
                            Photo(id, "IMG_4021.jpg", time.toEpochMilli(), 4000, 2667)
                        },
                    ),
            )
        val photos = actions { BitmapFactory.decodeFile("$folder/photos/$it.jpg") }
        compose.setContent { TriTheme { TriApp(state, photos) } }
        save("home")
        compose.onNodeWithText(context.getString(R.string.home_go_on)).performClick()
        save("series")
        val position = context.getString(R.string.scene_position, 1, 3)
        compose
            .onNodeWithContentDescription(context.getString(R.string.photo_name, 2) + ", " + position)
            .performClick()
        save("viewer")
        compose.onNodeWithContentDescription(context.getString(R.string.back)).performClick()
        compose
            .onAllNodesWithText(
                context.resources.getQuantityString(R.plurals.series_kept, 1, 1, 3),
                useUnmergedTree = true,
            )[0]
            .performClick()
        save("scene")
    }

    /** The marks are made up, near what the engine gives to such photos: sharpness and light of each one, the best is 1. */
    private fun scene(
        day: LocalDate,
        vararg marks: Triple<String, Double, Double>,
    ): Advice {
        val weights = mapOf(Criterion.SHARPNESS to 0.65, Criterion.EXPOSURE to 0.2, Criterion.LEVEL to 0.15)
        val time = day.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val photos =
            marks.mapIndexed { n, (id) -> Photo(id, "IMG_${4021 + n}.jpg", time, 4000, 2667, fileSize = 4_200_000) }
        val best = marks.indexOfFirst { it.second == 1.0 }
        return Advice(
            photos,
            photos[best],
            photos.mapTo(HashSet()) { it.id } - photos[best].id,
            Confidence.LIKELY,
            listOf(Reason.SHARPER),
            marks.associate { (id, sharpness, light) ->
                val verdict = if (id == photos[best].id) Verdict.BEST else Verdict.REMOVED
                id to Detail(verdict, weights.keys.zip(listOf(sharpness, light, 1.0)).toMap(), weights)
            },
        )
    }
}
