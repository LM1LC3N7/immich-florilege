package co.milcent.immichtri

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Confidence
import co.milcent.immichtri.engine.Criterion
import co.milcent.immichtri.engine.Detail
import co.milcent.immichtri.engine.Photo
import co.milcent.immichtri.engine.Reason
import co.milcent.immichtri.engine.Score
import co.milcent.immichtri.engine.Verdict
import co.milcent.immichtri.immich.ConnectionProblem
import co.milcent.immichtri.immich.Order
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/** With SCREENSHOT_DIR set, each screen is also saved as a picture. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-w400dp-h860dp-420dpi")
class ScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private var signedIn: List<String>? = null
    private var kept: Set<String>? = null
    private var seen: Boolean? = null
    private var explain: Boolean? = null
    private var size: Int? = null
    private var order: Order? = null
    private var continued = false

    private val actions =
        Actions(
            signIn = { address, email, password -> signedIn = listOf(address, email, password) },
            answer = { photos, adviceSeen ->
                kept = photos
                seen = adviceSeen
            },
            goBack = {},
            retry = {},
            signOut = {},
            share = {},
            setAlwaysExplain = { explain = it },
            setSeriesSize = { size = it },
            setOrder = { order = it },
            nextSeries = { continued = true },
            leave = {},
            picture = { id, _ -> landscape(id) },
        )

    private val advice =
        Advice(
            photos = listOf("a", "b", "c").map { Photo(it, "$it.jpg", 0, 4000, 3000) },
            best = Photo("b", "b.jpg", 0, 4000, 3000),
            remove = setOf("a", "c"),
            confidence = Confidence.LIKELY,
            reasons = listOf(Reason.SHARPER),
            details =
                mapOf(
                    "a" to detail(Verdict.REMOVED, 0.42),
                    "b" to detail(Verdict.BEST, 1.0),
                    "c" to detail(Verdict.REMOVED, 0.61),
                ),
        )

    private fun detail(
        verdict: Verdict,
        sharpness: Double,
    ) = Detail(
        verdict,
        mapOf(Criterion.SHARPNESS to sharpness, Criterion.EXPOSURE to 0.95, Criterion.SIZE to 1.0),
        mapOf(Criterion.SHARPNESS to 0.85, Criterion.EXPOSURE to 0.12, Criterion.SIZE to 0.03),
    )

    private suspend fun landscape(id: String): Bitmap {
        val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(140, 190, 225))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.rgb(250, 215, 90)
        canvas.drawCircle(80f + 30 * (id[0] - 'a'), 70f, 32f, paint)
        paint.color = Color.rgb(70, 125, 80)
        canvas.drawOval(-120f, 170f, 330f, 480f, paint)
        paint.color = Color.rgb(95, 150, 95)
        canvas.drawOval(150f, 190f, 620f, 480f, paint)
        return bitmap
    }

    private fun show(state: UiState) = compose.setContent { TriTheme { TriApp(state, actions) } }

    private fun save(name: String) {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val picture = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `signing in needs the three fields`() {
        show(UiState())
        compose.onNodeWithText("Me connecter").assertIsNotEnabled()
        compose.onNodeWithText("Adresse de vos photos").performTextInput("photos.exemple.fr")
        compose.onNodeWithText("Adresse e-mail").performTextInput("mamie@exemple.fr")
        compose.onNodeWithText("Mot de passe").performTextInput("secret")
        save("1-connexion")
        compose
            .onNodeWithText("Me connecter")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(listOf("photos.exemple.fr", "mamie@exemple.fr", "secret"), signedIn)
    }

    @Test
    fun `a problem is told in plain words`() {
        show(UiState(problem = ConnectionProblem.WRONG_PASSWORD))
        compose.onNodeWithText("L’adresse e-mail ou le mot de passe est incorrect.").assertIsDisplayed()
    }

    @Test
    fun `the vote returns the touched photos and nothing hints at the advice`() {
        show(UiState(signedIn = true, waiting = listOf(advice), answered = 11, seriesDone = 3, canGoBack = true))
        compose.onNodeWithText("C’est mon choix").assertIsNotEnabled()
        compose.onNodeWithText("Gardée", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Photo 1").performClick()
        compose.onNodeWithContentDescription("Photo 2").performClick()
        compose.onNodeWithContentDescription("Photo 1").performClick()
        save("2-vote")
        compose.onNodeWithText("C’est mon choix").performClick()
        assertEquals(setOf("b"), kept)
        assertEquals(false, seen)
    }

    @Test
    fun `the choice can be explained, and the answer remembers it`() {
        show(UiState(signedIn = true, waiting = listOf(advice)))
        compose.onNodeWithText("Choisie", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Voir le choix de l’application").performClick()
        compose.onNodeWithText("Choisie : meilleure note").assertIsDisplayed()
        save("5-detail")
        compose.onNodeWithText("Les garder toutes").performClick()
        assertEquals(true, seen)
    }

    @Test
    fun `the option opens the explanation from the start`() {
        show(UiState(signedIn = true, waiting = listOf(advice), alwaysExplain = true))
        compose.onNodeWithText("Choisie : meilleure note").assertIsDisplayed()
        compose.onNodeWithText("Les garder toutes").performClick()
        assertEquals(true, seen)
    }

    @Test
    fun `the option is a switch in the options`() {
        show(UiState(signedIn = true, waiting = listOf(advice)))
        compose.onNodeWithText("Options").performClick()
        save("6-options")
        compose.onNodeWithText("Toujours afficher pourquoi une photo est gardée").performClick()
        assertEquals(true, explain)
    }

    @Test
    fun `everything can be kept in one touch`() {
        show(UiState(signedIn = true, waiting = listOf(advice)))
        compose.onNodeWithText("Les garder toutes").performClick()
        assertEquals(setOf("a", "b", "c"), kept)
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-420dpi", fontScale = 1.5f)
    fun `the vote still works on a small phone with large text`() {
        show(UiState(signedIn = true, waiting = listOf(advice), canGoBack = true))
        save("4-petit-ecran")
        compose.onNodeWithContentDescription("Photo 1").assertIsDisplayed().performClick()
        compose.onNodeWithText("C’est mon choix").assertIsDisplayed().performClick()
        assertEquals(setOf("a"), kept)
    }

    @Test
    fun `sliding goes through the photos full screen, and one can be kept from there`() {
        show(UiState(signedIn = true, waiting = listOf(advice)))
        compose.onAllNodesWithText("Agrandir")[0].performClick()
        compose.onNodeWithText("Photo 1 sur 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Photo 1").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Photo 2 sur 3").assertIsDisplayed()
        compose.onNodeWithText("La garder").performClick()
        compose.onNodeWithText("✓ Gardée").assertIsDisplayed()
        save("7-plein-ecran")
        compose.onNodeWithContentDescription("Photo suivante").performClick()
        compose.onNodeWithText("Photo 3 sur 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Photo suivante").assertIsNotEnabled()
        compose.onNodeWithText("Fermer").performClick()
        compose.onNodeWithText("C’est mon choix").performClick()
        assertEquals(setOf("b"), kept)
    }

    @Test
    fun `zoomed in, a finger moves inside the photo and the arrows still change it`() {
        show(UiState(signedIn = true, waiting = listOf(advice)))
        compose.onAllNodesWithText("Agrandir")[0].performClick()
        compose.onNodeWithContentDescription("Photo 1").performTouchInput {
            pinch(
                center - Offset(60f, 0f),
                center - Offset(300f, 0f),
                center + Offset(60f, 0f),
                center + Offset(300f, 0f),
            )
        }
        compose.onNodeWithContentDescription("Photo 1").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Photo 1 sur 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Photo suivante").performClick()
        compose.onNodeWithText("Photo 2 sur 3").assertIsDisplayed()
        // Back to the whole photo: sliding works again.
        compose.onNodeWithContentDescription("Photo 2").performTouchInput { doubleClick() }
        compose.onNodeWithContentDescription("Photo 2").performTouchInput { swipeRight() }
        compose.onNodeWithText("Photo 1 sur 3").assertIsDisplayed()
    }

    @Test
    fun `a short series ends with a pause`() {
        show(UiState(signedIn = true, waiting = listOf(advice), answered = 43, seriesDone = 10, canGoBack = true))
        compose.onNodeWithText("10 séries de photos regardées", substring = true).assertIsDisplayed()
        save("8-pause")
        compose.onNodeWithText("Continuer").performClick()
        assertEquals(true, continued)
    }

    @Test
    fun `the length of a series is an option`() {
        show(UiState(signedIn = true, waiting = listOf(advice)))
        compose.onNodeWithText("1 sur 10").assertIsDisplayed()
        compose.onNodeWithText("Options").performScrollTo().performClick()
        compose.onNodeWithText("5 séries").performScrollTo().performClick()
        assertEquals(5, size)
        compose.onNodeWithText("Surprise", substring = true).performScrollTo().performClick()
        assertEquals(Order.SURPRISE, order)
        save("9-options-bas")
    }

    @Test
    fun `the date of the photos is shown, with the years gone by`() {
        val date = LocalDate.now().minusYears(7).minusDays(3)
        val old = advice.photos.map { it.copy(takenAt = date.toEpochDay() * 86_400_000L) }
        show(UiState(signedIn = true, waiting = listOf(advice.copy(photos = old))))
        compose.onNodeWithText("${date.year}, il y a 7 ans", substring = true).assertIsDisplayed()
        save("10-souvenir")
    }

    @Test
    fun `the results open on demand`() {
        val scores =
            mapOf(
                Confidence.SURE to Score(40, 40, 39, 44, 0),
                Confidence.LIKELY to Score(110, 101, 96, 170, 10),
                Confidence.UNSURE to Score(50, 50, 31, 0, 0),
            )
        show(UiState(signedIn = true, waiting = listOf(advice), answered = TriViewModel.GOAL, scores = scores))
        compose.onNodeWithText("Résultats").performClick()
        compose.onNodeWithText("Vous avez assez répondu pour l’essai.").assertIsDisplayed()
        save("3-resultats")
        compose.onNodeWithText("Continuer").performScrollTo().performClick()
        compose.onNodeWithText("Lesquelles gardez-vous ?").assertIsDisplayed()
    }
}
