package co.milcent.immichtri

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import co.milcent.immichtri.engine.Advice
import co.milcent.immichtri.engine.Confidence
import co.milcent.immichtri.engine.Criterion
import co.milcent.immichtri.engine.Detail
import co.milcent.immichtri.engine.Photo
import co.milcent.immichtri.engine.Reason
import co.milcent.immichtri.engine.Score
import co.milcent.immichtri.engine.Verdict
import co.milcent.immichtri.immich.ConnectionProblem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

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
            picture = ::landscape,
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
        show(UiState(signedIn = true, waiting = listOf(advice), answered = 11, canGoBack = true))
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
    fun `the results open at the goal`() {
        val scores =
            mapOf(
                Confidence.SURE to Score(40, 40, 39, 44, 0),
                Confidence.LIKELY to Score(110, 101, 96, 170, 10),
                Confidence.UNSURE to Score(50, 50, 31, 0, 0),
            )
        show(UiState(signedIn = true, waiting = listOf(advice), answered = TriViewModel.GOAL, scores = scores))
        compose.onNodeWithText("L’application et vous").assertIsDisplayed()
        save("3-resultats")
        compose.onNodeWithText("Continuer").performScrollTo().performClick()
        compose.onNodeWithText("Lesquelles gardez-vous ?").assertIsDisplayed()
    }
}
