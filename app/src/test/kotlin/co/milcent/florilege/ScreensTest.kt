package co.milcent.florilege

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Criterion
import co.milcent.florilege.engine.Detail
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Ranking
import co.milcent.florilege.engine.Reason
import co.milcent.florilege.engine.Score
import co.milcent.florilege.engine.Verdict
import co.milcent.florilege.immich.Album
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.ConnectionProblem
import co.milcent.florilege.immich.FamilyScore
import co.milcent.florilege.immich.LibraryCount
import co.milcent.florilege.immich.Order
import co.milcent.florilege.immich.Selection
import co.milcent.florilege.immich.Server
import co.milcent.florilege.immich.SharedAlbum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/** With SCREENSHOT_DIR set, each screen is also saved as a picture. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-w400dp-h860dp-420dpi")
class ScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private var signedIn: List<String>? = null
    private var found: String? = null
    private val server = Server("https://photos.exemple.fr")
    private var accepted: List<Advice>? = null
    private var shown by mutableStateOf(UiState())
    private lateinit var back: OnBackPressedDispatcher
    private var changed: Pair<String, Set<String>>? = null
    private var explain: Boolean? = null
    private var size: Int? = null
    private var order: Order? = null
    private var updated = false
    private var renewed = false
    private var offline = false
    private var solid: ((String) -> Bitmap)? = null
    private var checkUpdates: Boolean? = null
    private val done = ArrayList<Any>()

    private val actions =
        Actions(
            findServer = { found = it },
            forgetServer = { shown = shown.copy(server = null) },
            signIn = { address, email, password, trash -> signedIn = listOf(address, email, password, "$trash") },
            signInWithKey = { address, key, trash -> signedIn = listOf(address, key, "$trash") },
            signInWithSso = { address, trash -> signedIn = listOf(address, "$trash") },
            accept = { accepted = it },
            change = { scene, photos ->
                changed = scene.key to photos
                shown = shown.copy(changes = shown.changes + (scene.key to photos))
            },
            goBack = {
                done += "undo"
                shown = shown.copy(reward = null)
            },
            renew = { renewed = true },
            rewardSeen = { shown = shown.copy(reward = null) },
            prizeSeen = { shown = shown.prizeSeen() },
            retry = {},
            signOut = { done += "sign out" },
            share = {},
            askHelp = { done += "help" },
            reportProblem = { done += "report" },
            setAlwaysExplain = { explain = it },
            setVisits = { done += it },
            setPrepares = { done += it },
            offerCharge = { done += "charge" },
            meet = { done += it },
            visitorGone = { shown = shown.copy(visitor = null) },
            forgetMishap = { shown = shown.copy(mishap = null) },
            setSeriesSize = { size = it },
            setOrder = { order = it },
            update = { updated = true },
            setCheckUpdates = { checkUpdates = it },
            searchUpdate = {},
            setTrash = {},
            forgetTrash = {},
            applyTrial = {},
            tidy = { done += it },
            leaveTidy = { done += "leave" },
            keepTidy = { done += it },
            acceptTidy = { done += it.size },
            showMonths = { done += "months" },
            tidyMonth = { done += it },
            films = Films { null },
            backTidy = { done += "back" },
            showRemoved = { done += "removed" },
            recover = { done += it },
            select = { done += it ?: "all" },
            showAlbums = {},
            setPhone = { done += it },
            allowPhone = { done += "allow" },
            managePhone = { done += "manage" },
            tellReady = { done += "tell" },
            allow = { done += it },
            forgetAsk = { done += "not now" },
            usePhone = { done += "phone" },
            linkImmich = { done += "link" },
            forgetImmich = {},
            followLeftovers = { done += "leftovers $it" },
            askPhone = { done += "ask" },
            seeMemory = { done += "see $it" },
            leaveMemory = { done += "leave memory" },
            hideMemory = { id, isHidden ->
                val hidden = shown.memories.hidden.let { if (isHidden) it + id else it - id }
                shown = shown.copy(memories = shown.memories.copy(hidden = hidden))
            },
            openInImmich = { done += "open $it" },
            renewKey = { done += "renewKey" },
            showFamily = { done += "showFamily" },
            joinFamily = { done += "joinFamily" },
            leaveFamily = { done += "leaveFamily" },
            stayInFamily = { done += "stayInFamily" },
            albumsOf = { places[it].orEmpty() },
            picture = { id, _ -> if (offline) null else solid?.invoke(id) ?: landscape(id) },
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

    /** Ten scenes, as many as a series. */
    private val series =
        List(10) { n ->
            val ids = advice.photos.associate { it.id to "${it.id}$n" }
            advice.copy(
                photos = advice.photos.map { it.copy(id = ids.getValue(it.id)) },
                best = advice.best.copy(id = ids.getValue("b")),
                remove = advice.remove.mapTo(HashSet()) { ids.getValue(it) },
                details = advice.details.mapKeys { ids.getValue(it.key) },
            )
        }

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

    private val places =
        mapOf("c0" to listOf("Vacances", "Mamie"), "b" to listOf("Noël 2023"), "c" to listOf("Vacances", "Mamie"))

    private fun show(state: UiState) {
        shown = state
        compose.setContent {
            back = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            TriTheme { TriApp(shown, actions) }
        }
    }

    /** Past the home screen. */
    private fun showSeries(state: UiState) {
        show(state)
        compose
            .onNodeWithText(
                if (state.answered ==
                    0
                ) {
                    "Commencer"
                } else {
                    "Continuer le tri"
                },
            ).performClick()
    }

    /** The OK counts once the photos have been on screen for a moment. */
    private fun look() = compose.mainClock.advanceTimeBy(LOOK + 100)

    /** The state of the screens after the phone is turned: activity and compositions are made again. */
    private val restoration = StateRestorationTester(compose)

    @Test
    fun `turning the phone changes nothing on screen`() {
        shown = UiState(signedIn = true, waiting = series)
        restoration.setContent { TriTheme { TriApp(shown, actions) } }
        compose.onNodeWithText("Commencer").performClick()
        compare()
        compose.onNodeWithContentDescription("Série suivante").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Série 2 sur 10").assertIsDisplayed()
        onScreen(hasText("Agrandir"), 1).performClick()
        compose.onNodeWithContentDescription("Photo suivante").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Photo 3 sur 3").assertIsDisplayed()
        compose.onNodeWithText("Série 2 sur 10").assertIsDisplayed()
    }

    @Test
    fun `an enlarged photo hides the next one`() {
        val colors = listOf(Color.RED, Color.GREEN, Color.BLUE)
        solid = { id -> createBitmap(400, 300).also { Canvas(it).drawColor(colors[id[0] - 'a']) } }
        showSeries(one())
        open()
        compose.onAllNodesWithText("Agrandir")[1].performClick()
        compose.onNodeWithContentDescription("Photo 2").performTouchInput { doubleClick() }
        val screen = compose.onRoot().captureToImage().asAndroidBitmap()
        val pixels = IntArray(screen.width * screen.height)
        screen.getPixels(pixels, 0, screen.width, 0, 0, screen.width, screen.height)
        assertTrue(pixels.count { it == Color.GREEN } > pixels.size / 4)
        assertEquals("the previous one shows", 0, pixels.count { it == Color.RED })
        assertEquals("the next one shows", 0, pixels.count { it == Color.BLUE })
    }

    @Test
    fun `a double tap on OK does not accept the next series unseen`() {
        showSeries(UiState(signedIn = true, waiting = series))
        compose.onNodeWithText("OK pour ces 10 séries").performClick()
        assertEquals(null, accepted)
        look()
        compose.onNodeWithText("OK pour ces 10 séries").performClick()
        assertEquals(series, accepted)
    }

    @Test
    fun `who cannot pinch zooms with the screen reader`() {
        showSeries(one())
        open()
        compose.onAllNodesWithText("Agrandir")[0].performClick()
        val photo = compose.onNodeWithContentDescription("Photo 1")

        fun zoom() =
            photo
                .fetchSemanticsNode()
                .config[SemanticsActions.CustomActions]
                .single()
        assertEquals("Zoomer", zoom().label)
        compose.runOnIdle { zoom().action() }
        compose.waitForIdle()
        assertEquals("Photo entière", zoom().label)
    }

    @Test
    fun `a photo that cannot be read says so, and comes when the network is back`() {
        offline = true
        showSeries(one())
        compose.onAllNodesWithText("Photo pas encore disponible", useUnmergedTree = true)[0].assertExists()
        offline = false
        compose.mainClock.advanceTimeBy(6_000)
        compose.onAllNodesWithText("Photo pas encore disponible", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "fr-w860dp-h400dp-land-420dpi")
    fun `the photos keep the height when the phone is on its side`() {
        showSeries(one())
        open()
        save("14-paysage")
        compose.onNodeWithText("Garder ce choix").assertIsDisplayed()
        compose.onNodeWithText("N’en garder aucune").assertIsDisplayed()
        compose.onAllNodesWithText("Agrandir")[0].performScrollTo().performClick()
        save("15-paysage-plein-ecran")
        val photo = compose.onNodeWithContentDescription("Photo 1").getBoundsInRoot()
        assertTrue("${photo.height}", photo.height > 340.dp)
        compose.onNodeWithContentDescription("Retour").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "fr-w860dp-h400dp-land-420dpi")
    fun `every screen works on a phone on its side`() = everywhere("paysage")

    @Test
    @Config(qualifiers = "fr-w1280dp-h800dp-land-240dpi")
    fun `every screen works on a tablet on its side`() = everywhere("tablette-paysage")

    @Test
    @Config(qualifiers = "fr-w800dp-h1280dp-port-240dpi")
    fun `every screen works on a tablet`() = everywhere("tablette")

    /** The main button of each screen is there without a scroll, and leaves most of the screen to what is looked at. */
    private fun everywhere(name: String) {
        fun check(
            screen: String,
            button: String,
        ) {
            save("40-$name-$screen")
            compose.onNodeWithText(button).assertIsDisplayed()
        }
        show(UiState())
        save("40-$name-debut")
        val home = withTrash.copy(waiting = series, sorted = 87, answered = 30, week = List(7) { it })
        shown = home
        check("accueil", "Continuer le tri")
        compose.onNodeWithText("Continuer le tri").performClick()
        check("series", "OK pour ces 10 séries")
        compare()
        check("serie", "Garder ce choix")
        compose.onAllNodesWithText("Agrandir")[0].performScrollTo().performClick()
        save("40-$name-plein-ecran")
        compose.runOnIdle { back.onBackPressed() }
        compose.runOnIdle { back.onBackPressed() }
        val best = advice.best
        compose.mainClock.autoAdvance = false
        shown = home.copy(reward = Reward(sorted = 120, photos = 20, spareBytes = 48_000_000, best = best, run = 3))
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(300)
        check("bravo", "Continuer")
        compose.onNodeWithText("+20 photos triées").assertIsDisplayed()
        shown = home.copy(waiting = emptyList(), finished = false, looked = 128, lookedInVain = 128)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(3_000)
        save("40-$name-attente")
        compose.onNodeWithText("Je continue plus loin", substring = true).assertExists()
    }

    private fun save(name: String) = save(name, compose.onRoot())

    private fun saveDialog(name: String) = save(name, compose.onNode(isDialog()))

    private fun save(
        name: String,
        what: SemanticsNodeInteraction,
    ) {
        what.checkAccessibility()
        picture(name, what)
    }

    private fun picture(
        name: String,
        what: SemanticsNodeInteraction,
    ) {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val picture = what.captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `the first question is where the photos are`() {
        show(UiState())
        save("0-ou-sont-les-photos")
        compose.onNodeWithText("Je n’ai pas de serveur Immich").performScrollTo().performClick()
        compose.onNodeWithText("Sans Immich, les visages ne comptent pas").assertIsDisplayed()
        saveDialog("0-visages-non-pris-en-charge")
        compose.onNodeWithText("Annuler").performClick()
        compose.onNodeWithText("Sans Immich, les visages ne comptent pas").assertDoesNotExist()
        assertEquals("told first", emptyList<Any>(), done)
        compose.onNodeWithText("Je n’ai pas de serveur Immich").performScrollTo().performClick()
        compose.onNodeWithText("J’ai compris").performClick()
        assertEquals(listOf<Any>("phone"), done)
        // An address first: never a pale button without a word.
        compose.onNodeWithText("Continuer").performScrollTo().performClick()
        compose.onNodeWithText("Il manque l’adresse de vos photos.", useUnmergedTree = true).assertExists()
        assertEquals(null, found)
        compose.onNodeWithText("Adresse de vos photos").assertIsFocused().performTextInput("photos.exemple.fr")
        look()
        compose.onNodeWithText("Continuer").performScrollTo().performClick()
        assertEquals("photos.exemple.fr", found)
        shown = shown.copy(server = Server("https://photos.exemple.fr", hasSso = false))
        compose.onNodeWithText("photos.exemple.fr").assertExists()
        compose.onNodeWithText("Se connecter").assertExists()
        // Only what this Immich accepts.
        compose.onNodeWithText("Passer par le navigateur (SSO)").assertDoesNotExist()
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.onNodeWithText("Où sont vos photos ?").assertExists()
        shown = shown.copy(server = Server("https://photos.exemple.fr", takesPassword = false))
        compose.onNodeWithText("Ouvrir la page de connexion").assertExists()
        compose.onNodeWithText("Mot de passe").assertDoesNotExist()
        compose.onNodeWithText("Changer").performClick()
        compose.onNodeWithText("Où sont vos photos ?").assertExists()
    }

    @Test
    fun `each permission says why, what is never done, and lets go`() {
        show(UiState(asking = Ask.PHOTOS))
        for (what in Ask.entries) {
            shown = UiState(asking = what, isRefused = what == Ask.MANAGE)
            compose.onNodeWithText("Pourquoi").assertExists()
            compose.onNodeWithText("Ce qui n’arrivera jamais").assertExists()
            save("33-permission-${what.name.lowercase()}")
        }
        for (what in Ask.entries) {
            shown = UiState(asking = what)
            compose.onNodeWithText("Continuer").assertIsDisplayed().performClick()
            compose.onNodeWithText("Pas maintenant").assertIsDisplayed().performClick()
            assertEquals(listOf(what, "not now"), done.takeLast(2))
        }
        shown = UiState(signedIn = true, asking = Ask.PHOTOS)
        compose
            .onNodeWithText(
                "Une photo qui n’est que sur ce téléphone n’est jamais touchée",
                substring = true,
            ).assertExists()
    }

    @Test
    fun `without Immich, nothing speaks of it but the way to it`() {
        val phone = PhoneState(on = true, canRead = true, waiting = 4)
        val state = UiState(signedIn = true, isLocal = true, trash = true, trashDays = 30, phone = phone, trashed = 3)
        show(one(state))
        compose.onNodeWithText("4 photos à mettre à la corbeille du téléphone").performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText("Immich", substring = true).assertCountEquals(0)
        save("34-accueil-local")
        compose.onNodeWithText("Ménage").performScrollTo().performClick()
        compose.onNodeWithText("Tickets", substring = true).assertDoesNotExist()
        compose.onAllNodesWithText("Immich", substring = true).assertCountEquals(0)
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithText("Options").performClick()
        save("35-options-local")
        compose.onNodeWithText("Passer à Immich").performScrollTo().performClick()
        assertEquals("link", done.last())
    }

    @Test
    fun `the first wait can be left, and tells when it is over if asked`() {
        compose.mainClock.autoAdvance = false
        val state = UiState(signedIn = true, looked = 128)

        fun next(next: UiState) {
            shown = next
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(LOOK + 100)
        }
        show(state)
        compose.mainClock.advanceTimeBy(LOOK + 100)
        compose.onNodeWithText("Commencer").performClick()
        compose.mainClock.advanceTimeBy(LOOK + 100)
        compose.onNodeWithText("Vous pouvez quitter", substring = true).assertDoesNotExist()
        next(state.copy(goesOn = true))
        compose.onNodeWithText("Vous pouvez quitter", substring = true).assertExists()
        save("56-attente-quitter")
        compose.onNodeWithText("Prévenir quand c’est prêt").performScrollTo().performClick()
        assertEquals(listOf<Any>("tell"), done)
        next(state.copy(goesOn = true, canTell = true))
        compose.onNodeWithText("une notification dira", substring = true).assertExists()
        compose.onNodeWithText("Prévenir quand c’est prêt").assertDoesNotExist()
    }

    @Test
    fun `an address at home that does not answer in https says how to do without`() {
        show(UiState(problem = ConnectionProblem.NOT_FOUND, address = "immich.lan"))
        compose.onNodeWithText("écrivez http://", substring = true).assertExists()
        save("57-adresse-http")
        shown = UiState(problem = ConnectionProblem.NOT_FOUND, address = "http://immich.lan")
        compose.onNodeWithText("Vérifiez l’adresse et le Wi-Fi", substring = true).assertExists()
    }

    @Test
    fun `a certificate that the phone does not know never leads to do without https`() {
        show(UiState(problem = ConnectionProblem.UNKNOWN_CERTIFICATE, address = "immich.lan"))
        compose.onNodeWithText("ne reconnaît pas le certificat", substring = true).assertExists()
        compose.onNodeWithText("http://", substring = true).assertDoesNotExist()
        save("57-certificat")
    }

    @Test
    fun `the wait shows a sorting in small, and how far it is`() {
        compose.mainClock.autoAdvance = false
        show(UiState(signedIn = true, looked = 128, met = mapOf(Visitor.CAT to 2)))
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Commencer").performClick()
        compose.mainClock.advanceTimeBy(300)
        for ((index, step) in listOf(400L, 1100, 1700, 900, 900, 2800, 4600, 4600, 4600).withIndex()) {
            compose.mainClock.advanceTimeBy(step)
            save("36-attente-$index")
        }
        compose.onNodeWithText("128 photos déjà regardées").assertExists()
    }

    @Test
    fun `signing in needs both fields`() {
        show(UiState(server = server))
        // Never a pale button without a word: what is missing is said, one after the other.
        compose.onNodeWithText("Se connecter").performScrollTo().performClick()
        assertEquals(null, signedIn)
        for (text in listOf("l’adresse e-mail", "le mot de passe")) {
            compose.onNodeWithText("Il manque $text.", useUnmergedTree = true).assertExists()
        }
        compose.onNodeWithText("Adresse e-mail").assertIsFocused()
        save("49-champs-manquants")
        compose.onNodeWithText("Adresse e-mail").performTextInput("mamie@exemple.fr")
        look()
        compose.onNodeWithText("Se connecter").performScrollTo().performClick()
        compose.onNodeWithText("Mot de passe").assertIsFocused().performTextInput("secret")
        compose.onNodeWithText("Il manque", substring = true, useUnmergedTree = true).assertDoesNotExist()
        save("1-connexion")
        compose
            .onNodeWithText("Se connecter")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(listOf("https://photos.exemple.fr", "mamie@exemple.fr", "secret", "true"), signedIn)
    }

    @Test
    fun `the first login does not speak of the trash, unless the server has none`() {
        show(UiState(server = server))
        compose.onNodeWithText("Mettre à la corbeille", substring = true).assertDoesNotExist()
        shown = shown.copy(problem = ConnectionProblem.TRASH_OFF)
        compose.onNodeWithText("Mettre à la corbeille", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("aucune photo n’est retirée", substring = true).assertExists()
        compose.onNodeWithText("Adresse e-mail").performTextInput("mamie@exemple.fr")
        compose.onNodeWithText("Mot de passe").performTextInput("secret")
        save("1-connexion-essai")
        compose.onNodeWithText("Se connecter").performScrollTo().performClick()
        assertEquals("false", signedIn?.last())
    }

    @Test
    fun `a problem is told under the field it is about`() {
        show(UiState(problem = ConnectionProblem.NOT_FOUND, address = "https://photos.exemple.fr"))
        val trouble = compose.onNodeWithText("Impossible de joindre", substring = true, useUnmergedTree = true)
        val next = compose.onNodeWithText("Continuer").getBoundsInRoot()
        assertTrue(trouble.assertIsDisplayed().getBoundsInRoot().bottom <= next.top)
        save("48-adresse-fausse")
        // The way out is said, and is a button.
        shown = shown.copy(problem = ConnectionProblem.PASSWORD_LOGIN_OFF, server = server)
        compose.onNodeWithText("ou utilisez une clé d’API", substring = true).assertExists()
        compose.onNodeWithText("Utiliser une clé d’API").performScrollTo().performClick()
        compose.onNodeWithText("Clé d’API").assertExists()
    }

    @Test
    fun `a problem is told in plain words`() {
        show(UiState(problem = ConnectionProblem.WRONG_PASSWORD, server = server))
        compose.onNodeWithText("L’adresse e-mail ou le mot de passe est incorrect.").assertIsDisplayed()
    }

    private fun one(state: UiState = UiState()) = state.copy(signedIn = true, waiting = listOf(advice), finished = true)

    private fun open() = compare()

    /** Full screen: one button, which slides from one side to the other. */
    private fun keepOrNot() = compose.onNodeWithContentDescription("Garder cette photo")

    /** The photos themselves open full screen: the button opens them side by side. */
    private fun compare(count: Int = 3) {
        // The place just touched is held back for a moment.
        look()
        val button = hasText("Comparer les $count photos")
        list().performScrollToNode(button)
        // By hand: performScrollTo does not move a card that holds photos to slide.
        val hidden =
            compose.onAllNodes(button)[0].fetchSemanticsNode().let { it.positionInRoot.y + it.size.height } -
                list().fetchSemanticsNode().boundsInRoot.bottom
        if (hidden > 0) list().performSemanticsAction(SemanticsActions.ScrollBy) { assertTrue(it(0f, hidden)) }
        compose.onAllNodes(button)[0].performClick()
        look()
    }

    /** The one that goes up and down: the photos of each card slide too. */
    private fun list() =
        compose.onNode(
            hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
        )

    @Test
    fun `one OK is enough for the ten next scenes`() {
        showSeries(UiState(signedIn = true, waiting = series + advice, answered = 30, canGoBack = true))
        compose.onNodeWithText("9 séries pas encore vues").assertIsDisplayed()
        compose.onAllNodesWithText("1 gardée sur 3", substring = true)[0].assertIsDisplayed()
        save("2-serie")
        look()
        compose.onNodeWithText("OK pour ces 10 séries").performClick()
        assertEquals(series, accepted)
    }

    @Test
    fun `other scenes can be asked for, and those put aside come back at the end`() {
        val state = UiState(signedIn = true, waiting = series + advice)
        showSeries(state)
        compose.onNodeWithText("Voir d’autres séries").performClick()
        assertTrue(renewed)
        val next = state.renewed()
        assertEquals(listOf(advice), next.waiting)
        assertEquals(next, next.broughtBack())
        val end = next.copy(waiting = emptyList(), finished = true).broughtBack()
        assertEquals(series, end.waiting)
        assertTrue(end.later.isEmpty())
    }

    @Test
    fun `the OK waits until the whole series is on screen`() {
        showSeries(UiState(signedIn = true, waiting = series.take(2)))
        compose.onNodeWithText("Je prépare : 2 sur 10").assertIsDisplayed()
        compose.onNodeWithText("OK pour", substring = true).assertDoesNotExist()
        save("8-preparation")
        // The last ones of the library, maybe: nobody waits for the end of the search.
        compose.mainClock.advanceTimeBy(PATIENCE)
        compose.onNodeWithText("Je cherche encore", substring = true).assertIsDisplayed()
        save("8-preparation-longue")
        compose.onNodeWithText("OK pour ces 2 séries").performClick()
        assertEquals(series.take(2), accepted)
        shown = shown.copy(waiting = series.take(4))
        look()
        compose.onNodeWithText("OK pour ces 4 séries").performClick()
        assertEquals("a fast hand goes on", series.take(4), accepted)
    }

    @Test
    fun `keeping a choice goes on to the next scene, and the series is ready after the last one`() {
        showSeries(UiState(signedIn = true, waiting = series.take(2), finished = true))
        look()
        compare()
        compose.onNodeWithText("Garder ce choix").performClick()
        compose.onNodeWithText("Série 2 sur 2").assertIsDisplayed()
        assertEquals("a0", changed?.first)
        compose.mainClock.autoAdvance = false
        look()
        compose.onNodeWithText("Garder ce choix").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        assertEquals("a1", changed?.first)
        // At once, for it is not where the finger was: a touch that does nothing makes one think that the app is stuck.
        compose.onNodeWithText("OK pour ces 2 séries").performClick()
        assertEquals(series.take(2), accepted)
    }

    @Test
    fun `each OK is rewarded, until the person goes on`() {
        val reward = Reward(2, 24, 85_000_000, advice.best, 87)
        showSeries(UiState(signedIn = true, waiting = series, answered = 30))
        compose.mainClock.autoAdvance = false
        shown = shown.copy(reward = reward)
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("+24 photos triées").assertIsDisplayed()
        compose.onNodeWithText("2 d’affilée !").assertIsDisplayed()
        save("16-recompense")
        for (time in 1..3) {
            compose.mainClock.advanceTimeBy(800)
            save("16-confettis-$time")
        }
        // Leaving by itself, it put the next OK under a finger on its way to « Ça suffit ».
        compose.mainClock.advanceTimeBy(60_000)
        compose.onNodeWithText("+24 photos triées").assertIsDisplayed()
        shown = shown.copy(reward = reward.copy(run = 12))
        Snapshot.sendApplyNotifications()
        repeat(4) { compose.mainClock.advanceTimeBy(500) }
        compose.onNodeWithText("12 d’affilée !").assertIsDisplayed()
        save("16-recompense-feu")
        val stop = compose.onNodeWithText("Revenir à l’accueil").getBoundsInRoot()
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Continuer").performClick()
        val ok = compose.onNodeWithText("OK pour ces 10 séries").assertIsDisplayed().getBoundsInRoot()
        assertTrue("$stop, $ok", stop.bottom <= ok.top)
        assertEquals(null, accepted)
    }

    @Test
    fun `a trophy has the whole screen, then the next one, then the reward`() {
        val won = setOf(Trophy.FIRST, Trophy.FILMS)
        showSeries(UiState(signedIn = true, waiting = series, answered = 30, trophies = won))
        shown = shown.copy(reward = Reward(1, 24, 0, advice.best, 87), prizes = won.toList())
        compose.onNodeWithText("Bravo, nouveau trophée gagné !").assertIsDisplayed()
        compose.onNodeWithText("Premier OK").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(LOOK + 100)
        // By itself the clock runs to the end of the confetti.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Continuer").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("10 vidéos triées").assertIsDisplayed()
        compose.onNodeWithText("Trophées : 2 sur ${Trophy.entries.size}").assertIsDisplayed()
        // The finger is still there: nothing is skipped.
        compose.onNodeWithText("Continuer").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("10 vidéos triées").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(LOOK + 1_000)
        save("17-trophee")
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Continuer").performClick()
        compose.onNodeWithText("+24 photos triées").assertIsDisplayed()
    }

    @Test
    fun `a goal or a trophy is shown with the reward`() {
        val reward = Reward(1, 24, 0, advice.best, 104, 100, setOf(Trophy.LIGHT))
        showSeries(UiState(signedIn = true, waiting = series, answered = 30, reward = reward))
        compose.mainClock.advanceTimeBy(20_000)
        compose.onNodeWithText("Œil vif").assertExists()
        compose.onNodeWithText("100 Mo gagnés").assertExists()
        save("17-palier")
        compose.onNodeWithText("Continuer").performClick()
        compose.onNodeWithText("OK pour ces 10 séries").assertIsDisplayed()
    }

    @Test
    fun `a lost connection is told without stopping the work`() {
        showSeries(UiState(signedIn = true, waiting = series.take(2), connectionLost = true, notSaved = true))
        compose.onNodeWithText("La connexion est perdue", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Le téléphone est plein", substring = true).assertIsDisplayed()
        look()
        compose.onNodeWithText("OK pour ces 2 séries").performClick()
        assertEquals(series.take(2), accepted)
    }

    @Test
    fun `the last series can be shorter`() {
        showSeries(one())
        look()
        compose.onNodeWithText("OK pour cette série").performClick()
        assertEquals(listOf(advice), accepted)
    }

    @Test
    fun `a scene can be opened to keep another photo`() {
        showSeries(one())
        open()
        // The proposal is already ticked.
        compose.onNodeWithText("Garder ce choix").assertIsEnabled()
        compose.onNodeWithContentDescription("Photo 2").performClick()
        compose.onNodeWithText("OK, n’en garder aucune").assertIsEnabled()
        compose.onNodeWithContentDescription("Photo 1").performClick()
        save("5-changer")
        compose.onNodeWithText("Garder ce choix").performClick()
        assertEquals("a" to setOf("a"), changed)
        compose.onNodeWithText("Le choix proposé").assertIsDisplayed()
    }

    @Test
    fun `none can be kept, and going back does not bring the proposal back`() {
        showSeries(one())
        open()
        compose.onNodeWithContentDescription("Photo 2").performClick()
        compose.runOnUiThread { back.onBackPressed() }
        compose.onNodeWithText("Aucune gardée sur 3", substring = true).assertIsDisplayed()
        open()
        compose.onNodeWithText("Les garder toutes").performClick()
        compose.onNodeWithText("3 gardées sur 3", substring = true).assertIsDisplayed()
        open()
        compose.onNodeWithText("N’en garder aucune").performClick()
        assertEquals("a" to emptySet<String>(), changed)
        compose.onNodeWithText("Aucune gardée sur 3", substring = true).assertIsDisplayed()
    }

    /** The pages next to the visible one are ready too, out of the screen. */
    private fun onScreen(
        matcher: SemanticsMatcher,
        rank: Int = 0,
    ): SemanticsNodeInteraction {
        val width =
            compose
                .onRoot()
                .fetchSemanticsNode()
                .size.width
        val nodes = compose.onAllNodes(matcher)
        val visible =
            nodes.fetchSemanticsNodes().withIndex().filter { (_, node) ->
                node.positionInRoot.x in
                    0f..<width.toFloat()
            }
        return nodes[visible[rank].index]
    }

    @Test
    fun `sliding goes from one comparison to the next`() {
        showSeries(UiState(signedIn = true, waiting = series))
        compare()
        compose.onNodeWithText("Série 1 sur 10").assertIsDisplayed()
        compose.onNodeWithContentDescription("Série précédente").assertIsNotEnabled()
        onScreen(hasContentDescription("Photo 1")).performTouchInput { swipeLeft(right, left - 600f) }
        compose.onNodeWithText("Série 2 sur 10").assertIsDisplayed()
        save("14-comparer")
        onScreen(hasContentDescription("Photo 1")).performClick()
        assertEquals("a1" to setOf("a1", "b1"), changed)
        // Full screen, after the last photo comes the next scene; closing stays there.
        onScreen(hasText("Agrandir"), 2).performClick()
        compose.onNodeWithText("Photo 3 sur 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Photo suivante").performClick()
        compose.onNodeWithText("Série 3 sur 10").assertIsDisplayed()
        compose.onNodeWithText("Photo 1 sur 3").assertIsDisplayed()
        keepOrNot().performClick()
        assertEquals("a2" to setOf("a2", "b2"), changed)
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.onNodeWithText("Série 3 sur 10").assertIsDisplayed()
    }

    @Test
    fun `the photos of a set slide in its card, and open full screen where they can be chosen`() {
        showSeries(UiState(signedIn = true, waiting = series, trash = true))
        // The kept one is in sight; the others are one slide away.
        val large = compose.onNodeWithContentDescription("Photo 3, Série 1 sur 10")
        compose.onNodeWithContentDescription("Photo 2, Série 1 sur 10").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Le choix proposé").assertIsDisplayed()
        save("59-carte-glissee")
        large.assert(hasStateDescription("Non gardée")).performClick()
        compose.onNodeWithText("Photo 3 sur 3").assertIsDisplayed()
        keepOrNot().assertIsOff().assert(hasStateDescription("Corbeille")).performClick()
        assertEquals("a0" to setOf("b0", "c0"), changed)
        keepOrNot().assertIsOn().assert(hasStateDescription("Gardée"))
        // Hands that tap twice: the second one would have sent it back.
        compose.mainClock.autoAdvance = false
        keepOrNot().performClick()
        compose.mainClock.advanceTimeBy(100)
        keepOrNot().performClick()
        compose.mainClock.autoAdvance = true
        assertEquals("a0" to setOf("b0"), changed)
        // A line passes between this set and the next one.
        val photo = compose.onNodeWithContentDescription("Photo 3")
        photo.performTouchInput {
            down(centerRight)
            repeat(10) { moveBy(Offset(-width / 20f, 0f)) }
        }
        save("59-entre-deux-series")
        photo.performTouchInput {
            repeat(5) { moveBy(Offset(-width / 20f, 0f)) }
            up()
        }
        compose.onNodeWithText("Série 2 sur 10").assertIsDisplayed()
    }

    @Test
    fun `a change is shown in the series`() {
        showSeries(one(UiState(changes = mapOf("a" to setOf("a", "b")))))
        compose.onNodeWithText("2 gardées sur 3", substring = true).assertIsDisplayed()
    }

    @Test
    fun `the choice can be explained`() {
        showSeries(one())
        open()
        compose.onNodeWithText("Choisie", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Voir le choix de l’application").performClick()
        compose.onNodeWithText("Choisie : meilleure note").assertIsDisplayed()
        // Still there to close it again.
        look()
        compose.onNodeWithText("Cacher le choix de l’application").assertIsDisplayed().performClick()
        compose.onNodeWithText("Choisie : meilleure note").assertDoesNotExist()
    }

    /** Three photos that are as good. */
    private val close: Advice by lazy {
        val weights =
            mapOf(
                Criterion.EYES to 0.31,
                Criterion.SHARPNESS to 0.26,
                Criterion.SMILE to 0.09,
                Criterion.FRONTAL to 0.04,
                Criterion.EXPOSURE to 0.1,
                Criterion.FRAMING to 0.06,
                Criterion.PLACEMENT to 0.05,
                Criterion.LEVEL to 0.04,
                Criterion.BALANCE to 0.05,
            )

        fun scored(
            verdict: Verdict,
            vararg values: Double,
        ) = Detail(verdict, weights.keys.zip(values.toList()).toMap(), weights)
        advice.copy(
            remove = emptySet(),
            reasons = emptyList(),
            details =
                mapOf(
                    "a" to scored(Verdict.KEPT_CLOSE, 0.97, 1.0, 0.7, 0.9, 0.95, 1.0, 0.4, 0.5, 0.9),
                    "b" to scored(Verdict.BEST, 1.0, 0.98, 0.76, 0.88, 0.96, 1.0, 1.0, 1.0, 1.0),
                    "c" to scored(Verdict.KEPT_CLOSE, 0.8, 0.9, 0.3, 0.9, 0.96, 1.0, 1.0, 1.0, 0.7),
                ),
        )
    }

    @Test
    fun `the explanation is seen at a glance`() {
        showSeries(UiState(signedIn = true, waiting = listOf(close), finished = true, alwaysExplain = true))
        compose.onNodeWithText("À vérifier : deux photos se valent", substring = true).assertExists()
        compose.onNodeWithText("Ce qui a compté : composition", substring = true).assertExists()
        open()
        compose.onNodeWithText("✓ Composition").assertExists()
        compose.onNodeWithText("• horizon penché").assertExists()
        compose.onNodeWithContentDescription("Composition, aucun défaut net").assertExists()
        compose.onNodeWithContentDescription("Regard", substring = true).assertDoesNotExist()
        save("18-detail")
    }

    @Test
    fun `a photo kept for its album says which one`() {
        val seen = Detail(Verdict.KEPT_ALBUM)
        val scene =
            advice.copy(
                remove = emptySet(),
                details =
                    mapOf(
                        "a" to Detail(Verdict.BEST),
                        "b" to seen,
                        "c" to seen,
                    ),
            )
        showSeries(
            UiState(signedIn = true, waiting = listOf(scene), finished = true, alwaysExplain = true),
        )
        open()
        compose.onNodeWithText("Gardée : elle est dans l’album « Noël 2023 »").assertExists()
        compose.onNodeWithText("Gardée : elle est dans les albums « Vacances », « Mamie »").assertExists()
    }

    @Test
    fun `the option opens the explanation from the start`() {
        showSeries(one(UiState(alwaysExplain = true)))
        open()
        compose.onNodeWithText("Choisie : meilleure note").assertIsDisplayed()
    }

    @Test
    fun `the option is a switch in the options`() {
        show(one())
        compose.onNodeWithText("Options").performClick()
        save("6-options")
        compose.onNodeWithText("Toujours afficher pourquoi une photo est gardée").performClick()
        assertEquals(true, explain)
    }

    @Test
    fun `everything can be kept in one touch`() {
        showSeries(one())
        open()
        compose.onNodeWithText("Les garder toutes").performClick()
        assertEquals("a" to setOf("a", "b", "c"), changed)
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-420dpi", fontScale = 1.5f)
    fun `it still works on a small phone with large text`() {
        showSeries(UiState(signedIn = true, waiting = series))
        save("4-petit-ecran")
        look()
        compose.onNodeWithText("OK pour ces 10 séries").assertIsDisplayed().performClick()
        assertEquals(series, accepted)
        compare()
        compose.onNodeWithContentDescription("Photo 1").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "fr-w400dp-h860dp-night-420dpi")
    fun `the colors are the phone's, in the dark too`() {
        lateinit var shown: ColorScheme
        lateinit var phone: ColorScheme
        compose.setContent {
            TriTheme {
                shown = MaterialTheme.colorScheme
                phone = dynamicDarkColorScheme(LocalContext.current)
                TriApp(UiState(signedIn = true, waiting = series, answered = 30), actions)
            }
        }
        compose.onNodeWithText("Continuer le tri").performClick()
        save("11-sombre")
        assertEquals(phone.primary, shown.primary)
        assertEquals(phone.surface, shown.surface)
        assertTrue(shown.surface.luminance() < shown.onSurface.luminance())
    }

    @Test
    fun `sliding goes through the photos full screen, and one can be kept from there`() {
        showSeries(one())
        open()
        compose.onAllNodesWithText("Agrandir")[0].performClick()
        compose.onNodeWithText("Photo 1 sur 3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Photo 1").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Photo 2 sur 3").assertIsDisplayed()
        keepOrNot().assertIsOn()
        save("7-plein-ecran")
        compose.onNodeWithContentDescription("Photo suivante").performClick()
        compose.onNodeWithText("Photo 3 sur 3").assertIsDisplayed()
        keepOrNot().assertIsOff().assert(hasStateDescription("Non gardée"))
        compose.onNodeWithContentDescription("Photo suivante").assertIsNotEnabled()
        keepOrNot().performClick()
        keepOrNot().assertIsOn()
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.onNodeWithText("Garder ce choix").performClick()
        assertEquals("a" to setOf("b", "c"), changed)
    }

    @Test
    fun `zoomed in, a finger moves inside the photo and the arrows still change it`() {
        showSeries(one())
        open()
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
    fun `the length of a series is an option`() {
        show(one())
        compose.onNodeWithText("Options").performClick()
        compose.onNodeWithText("5 séries").performScrollTo().performClick()
        assertEquals(5, size)
        compose.onNodeWithText("Les plus récentes d’abord").performScrollTo().performClick()
        assertEquals(Order.RECENT, order)
        save("9-options-bas")
    }

    @Test
    fun `the date of the photos is shown, with the years gone by`() {
        val date = LocalDate.now().minusYears(7).minusDays(3)
        val old = advice.photos.map { it.copy(takenAt = date.toEpochDay() * 86_400_000L) }
        showSeries(UiState(signedIn = true, waiting = listOf(advice.copy(photos = old)), finished = true))
        compose.onNodeWithText("${date.year}, il y a 7 ans", substring = true).assertIsDisplayed()
        save("10-souvenir")
    }

    @Test
    fun `the results open from the options`() {
        val scores =
            mapOf(
                Confidence.SURE to Score(40, 40, 39, 44, 0),
                Confidence.LIKELY to Score(110, 101, 96, 170, 10),
                Confidence.UNSURE to Score(50, 50, 31, 0, 0),
            )
        show(
            UiState(
                signedIn = true,
                waiting = listOf(advice),
                answered = TriViewModel.GOAL,
                agreed = 166,
                scores = scores,
            ),
        )
        compose.onNodeWithText("Résultats").assertDoesNotExist()
        compose.onNodeWithText("Options").performClick()
        look()
        compose.onNodeWithText("Résultats").performScrollTo().performClick()
        compose.onNodeWithText("Vous avez assez répondu", substring = true).assertIsDisplayed()
        save("3-resultats")
        compose.onNodeWithContentDescription("Retour").performScrollTo().performClick()
        compose.onNodeWithText("Résultats").assertExists()
    }

    private val month =
        MemoryState(
            listOf(2019, 2021, 2024).mapIndexed { n, year ->
                Photo("${'a' + n}", "p.jpg", LocalDate.of(year, 6, 1 + n).toEpochDay() * 86_400_000L, 4000, 3000)
            },
            places = mapOf("a" to "Quimper, France"),
        )

    private fun showMonth(old: MemoryState = month) =
        show(one(UiState(userName = "Mamie", answered = 30, sorted = 87, memories = old)))

    private fun openMemory(year: Int) {
        compose.onNodeWithContentDescription("Photo de $year").performScrollTo().performClick()
        look()
    }

    @Test
    fun `this month over the years, from the home screen to one photo and to Immich`() {
        showMonth()
        compose.onNodeWithText("Juin, au fil des ans").performScrollTo().assertIsDisplayed()
        save("40-mois")
        openMemory(2019)
        compose.onNodeWithText("1er juin 2019", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Quimper, France").assertIsDisplayed()
        save("41-souvenir")
        assertEquals("one request, for this one", listOf<Any>("see a"), done)
        compose.onNodeWithText("Voir dans Immich").performClick()
        assertEquals("open a", done.last())
        compose.onNodeWithContentDescription("Photo 1").performTouchInput { swipeLeft() }
        look()
        compose.onNodeWithText("2 juin 2021", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Photo suivante").performClick()
        look()
        compose.onNodeWithText("Photo 3 sur 3").assertIsDisplayed()
        assertEquals("see c", done.last())
        compose.onNodeWithContentDescription("Retour").performClick()
        assertEquals("leave memory", done.last())
        compose.onNodeWithText("Bonjour Mamie").assertExists()
        look()
        openMemory(2024)
        compose.onNodeWithText("Photo 3 sur 3").assertIsDisplayed()
        compose.runOnUiThread { back.onBackPressed() }
        compose.onNodeWithText("Bonjour Mamie").assertExists()
    }

    /** Android stopped the app behind Immich: the photos are found again later, maybe under a finger. */
    @Test
    fun `an old photo never opens by itself when it is found again`() {
        showMonth()
        openMemory(2019)
        compose.onNodeWithText("Voir dans Immich").assertIsDisplayed()
        shown = shown.copy(memories = MemoryState())
        compose.onNodeWithText("Bonjour Mamie").assertExists()
        shown = shown.copy(memories = month)
        compose.onNodeWithText("Juin, au fil des ans").assertExists()
        compose.onNodeWithText("Voir dans Immich").assertDoesNotExist()
    }

    @Test
    fun `nothing can be kept nor trashed from a memory, and a painful one can be hidden`() {
        showMonth()
        openMemory(2021)
        listOf(
            "Garder",
            "Corbeille",
            "Gardée",
        ).forEach { compose.onNodeWithText(it, substring = true).assertDoesNotExist() }
        compose.onNodeWithText("Ne plus montrer cette photo").performClick()
        // A second tap at the same place does not take it back.
        compose.onNodeWithText("Annuler").performClick()
        compose.onNodeWithText("Cette photo ne sera plus montrée.").assertIsDisplayed()
        save("42-souvenir-cache")
        look()
        compose.onNodeWithText("Annuler").performClick()
        compose.onNodeWithText("Ne plus montrer cette photo").assertIsDisplayed()
    }

    @Test
    fun `without Immich there is no button to it`() {
        show(
            one(
                UiState(
                    answered = 30,
                    sorted = 87,
                    memories = month,
                    isLocal = true,
                    phone = PhoneState(canRead = true),
                ),
            ),
        )
        openMemory(2019)
        compose.onNodeWithText("Voir dans Immich").assertDoesNotExist()
        compose.onNodeWithText("Ne plus montrer cette photo").assertIsDisplayed()
    }

    @Test
    fun `the memory of today opens too, alone`() {
        showMonth(MemoryState(month.photos.take(1)))
        compose.onNodeWithText("1er juin 2019", substring = true).performScrollTo().performClick()
        look()
        compose.onNodeWithText("Voir dans Immich").assertIsDisplayed()
        compose.onNodeWithContentDescription("Photo suivante").assertDoesNotExist()
        save("43-souvenir-seul")
    }

    @Test
    @Config(qualifiers = "fr-w400dp-h860dp-night-420dpi")
    fun `this month in the dark`() {
        showMonth()
        compose.onNodeWithText("Juin, au fil des ans").performScrollTo()
        save("40-mois-nuit")
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-420dpi")
    fun `a memory with the largest text on a small phone`() {
        RuntimeEnvironment.setFontScale(2f)
        showMonth()
        compose.onNodeWithText("Juin, au fil des ans").performScrollTo()
        compose.onNodeWithContentDescription("Photo de 2024").performScrollTo()
        save("40-mois-grand-texte")
        openMemory(2019)
        save("41-souvenir-grand-texte")
        val photo = compose.onNodeWithContentDescription("Photo 1").getBoundsInRoot()
        assertTrue("${photo.height}", photo.height > 150.dp)
        compose.onNodeWithText("Ne plus montrer cette photo").assertIsDisplayed()
        compose.onNodeWithContentDescription("Photo suivante").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "fr-w860dp-h400dp-land-420dpi")
    fun `a memory when the phone is on its side`() {
        showMonth()
        compose.onNodeWithText("Juin, au fil des ans").performScrollTo()
        compose.onNodeWithContentDescription("Photo de 2024").performScrollTo()
        save("40-mois-paysage")
        openMemory(2019)
        save("41-souvenir-paysage")
        compose.onNodeWithText("Voir dans Immich").assertIsDisplayed()
        compose.onNodeWithContentDescription("Photo suivante").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `the home screen counts the library and the work done`() {
        val count = LibraryCount(images = 12_345, videos = 321)
        val memory = Photo("d", "d.jpg", LocalDate.now().minusYears(7).toEpochDay() * 86_400_000L, 4000, 3000)
        val state =
            UiState(userName = "Mamie", library = count, answered = 30, agreed = 26, sorted = 87, spare = 54)
                .copy(spareBytes = 312_000_000, week = listOf(12, 0, 24, 8, 0, 31, 12))
        show(one(state.copy(memories = MemoryState(listOf(memory)))))
        compose.onNodeWithText("Bonjour Mamie").assertIsDisplayed()
        compose.onNodeWithContentDescription("345 photos", substring = true).performScrollTo()
        compose.onNodeWithContentDescription("321 vidéos").performScrollTo()
        compose.onNodeWithContentDescription("87 photos triées").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Encore 13 avant 100").assertIsDisplayed()
        compose.onNodeWithText("1 série prête à trier").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("87 photos triées en 7 jours").performScrollTo().assertIsDisplayed()
        save("0-accueil-haut")
        compose.onNodeWithContentDescription("54 photos non gardées, 312", substring = true).performScrollTo()
        compose.onNodeWithContentDescription("86\u00a0% de choix gardés tels quels").assertIsDisplayed()
        compose.onNodeWithText("il y a 7 ans", substring = true).performScrollTo().assertIsDisplayed()
        save("0-accueil")
        compose.onNodeWithText("Continuer le tri").performClick()
        compose.onNodeWithContentDescription("Accueil").performClick()
        compose.onNodeWithText("Bonjour Mamie").assertIsDisplayed()
    }

    @Test
    fun `the home screen says where the search is`() {
        show(UiState(signedIn = true))
        compose.onNodeWithText("Je cherche les photos qui se ressemblent…").assertIsDisplayed()
        shown = UiState(signedIn = true, connectionLost = true)
        compose.onNodeWithText("La connexion est perdue").assertIsDisplayed()
        shown = UiState(signedIn = true, finished = true)
        compose.onNodeWithText("Tout est trié, bravo !").assertIsDisplayed()
        shown = UiState(signedIn = true, waiting = series)
        compose.onNodeWithText("10 séries prêtes à trier").performClick()
        compose.onNodeWithText("Le choix proposé").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-420dpi", fontScale = 1.5f)
    fun `the home screen fits a small phone with large text`() {
        val count = LibraryCount(images = 123_456, videos = 4_321)
        show(one(UiState(userName = "Mamie", library = count, answered = 30, sorted = 12_345, spare = 5_432)))
        save("12-accueil-petit")
        compose.onNodeWithText("Continuer le tri").assertIsDisplayed()
        compose.onNodeWithText("Options").assertIsDisplayed()
        compose.onNodeWithContentDescription("photos triées", substring = true).assertIsDisplayed()
    }

    @Test
    fun `an update takes one touch, and can be turned off`() {
        val release = Release("0.2.0", "https://github.com/app.apk", "")
        show(one(UiState(userName = "Mamie", update = Update(release), checkUpdates = true)))
        compose.onNodeWithText("Une nouvelle version est prête", substring = true).assertIsDisplayed()
        save("13-mise-a-jour")
        compose.onNodeWithText("Mettre à jour").performClick()
        assertTrue(updated)
        compose.onNodeWithText("Options").performClick()
        look()
        compose.onNodeWithText("Chercher les nouvelles versions", substring = true).performScrollTo().performClick()
        assertEquals(false, checkUpdates)
    }

    @Test
    fun `an update is offered before signing in too`() {
        show(UiState(update = Update(Release("0.2.0", "", ""), Update.Step.FAILED)))
        compose.onNodeWithText("Vous pouvez continuer sans elle", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Réessayer").performClick()
        assertTrue(updated)
    }

    @Test
    fun `there is always a next goal`() {
        val goals = generateSequence(nextGoal(0)) { nextGoal(it) }.take(8).toList()
        assertEquals(listOf(50, 100, 250, 500, 1000, 2500, 5000, 10_000), goals)
        assertEquals(null, reached(50, 99))
        assertEquals(250, reached(99, 260))
        assertEquals(listOf(0, 1, 2, 3), listOf(49, 50, 249, 250).map(::level))
    }

    @Test
    fun `signing in again keeps the address`() {
        show(UiState(problem = ConnectionProblem.SIGN_IN_AGAIN, server = server))
        compose.onNodeWithText("photos.exemple.fr").assertIsDisplayed()
        compose.onNodeWithText("reconnectez-vous", substring = true).performScrollTo().assertIsDisplayed()
    }

    private val withTrash =
        UiState(
            signedIn = true,
            waiting = series,
            finished = true,
            userName = "Mamie",
            answered = 40,
            sorted = 87,
            spare = 47,
            trash = true,
            trashDays = 30,
            trashed = 35,
        )

    @Test
    fun `with the trash on, the number of photos that go is said before the OK`() {
        show(withTrash)
        compose.onNodeWithContentDescription("35 photos à la corbeille").assertExists()
        compose.onNodeWithText("Continuer le tri").performClick()
        compose.onNodeWithText("20 photos iront à la corbeille").assertIsDisplayed()
        save("14-corbeille-series")
        shown = shown.copy(trash = false)
        compose.onNodeWithText("20 photos iront à la corbeille").assertDoesNotExist()
    }

    @Test
    fun `the options say what the trash does, and what is wrong with it`() {
        show(withTrash.copy(aside = 131, pending = 2, trashTrouble = TrashTrouble.OFF, checkUpdates = true))
        compose.onNodeWithText("Options").performClick()
        compose.onNodeWithText("La corbeille d’Immich est éteinte", substring = true).assertExists()
        compose.onNodeWithText("2 choix restent à envoyer à Immich.").assertExists()
        compose.onNodeWithText("Les mettre à la corbeille").performScrollTo()
        save("15-corbeille-options")
        compose.onNodeWithText("Chercher une nouvelle version").performScrollTo()
        save("16-mise-a-jour")
    }

    /** Where the finger is, from 0 to 1. */
    private fun swipe(progress: Float) =
        compose.runOnIdle {
            back.dispatchOnBackProgressed(BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT))
        }

    private fun startSwipe() {
        compose.runOnIdle { back.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT)) }
        swipe(0.3f)
        swipe(0.6f)
    }

    private fun width(text: String) = compose.onNodeWithText(text).getBoundsInRoot().width

    @Test
    fun `a back gesture given up leaves the screen as it was`() {
        showSeries(UiState(signedIn = true, waiting = series))
        list().performScrollToNode(hasText("Série 3 sur 10"))
        val before = compose.onNodeWithText("Série 3 sur 10").getBoundsInRoot()
        val button = width("OK pour ces 10 séries")
        startSwipe()
        assertTrue(width("OK pour ces 10 séries") < button * 0.95f)
        picture("50-geste-retour", compose.onRoot())
        compose.onNodeWithText("Commencer").assertDoesNotExist()
        compose.runOnIdle { back.dispatchOnBackCancelled() }
        assertEquals(before, compose.onNodeWithText("Série 3 sur 10").getBoundsInRoot())
        look()
        compose.onNodeWithText("OK pour ces 10 séries").performClick()
        assertEquals(series, accepted)
    }

    @Test
    fun `a back gesture goes from the photo to the scene, the series and the home screen`() {
        show(UiState(signedIn = true, waiting = series))
        val home = width("Commencer")
        compose.onNodeWithText("Commencer").performClick()
        val ok = width("OK pour ces 10 séries")
        compare()
        val choice = width("Garder ce choix")
        compose.onAllNodesWithText("Agrandir")[0].performScrollTo().performClick()

        fun goBack(
            text: String,
            expected: Dp,
        ) {
            startSwipe()
            // One screen at a time: nothing else can be touched or read out.
            compose.onNodeWithText(text).assertDoesNotExist()
            compose.runOnIdle { back.onBackPressed() }
            assertEquals(expected, width(text))
        }
        goBack("Garder ce choix", choice)
        goBack("OK pour ces 10 séries", ok)
        goBack("Commencer", home)
    }

    @Test
    fun `nothing moves under a back gesture when animations are off`() {
        showSeries(UiState(signedIn = true, waiting = series))
        val button = width("OK pour ces 10 séries")
        animations(0f)
        try {
            startSwipe()
            assertEquals(button, width("OK pour ces 10 séries"))
            compose.runOnIdle { back.onBackPressed() }
            compose.onNodeWithText("Commencer").assertIsDisplayed()
        } finally {
            animations(1f)
        }
    }

    private fun animations(scale: Float) =
        ReflectionHelpers.callStaticMethod<Unit>(
            ValueAnimator::class.java,
            "setDurationScale",
            ReflectionHelpers.ClassParameter.from(Float::class.java, scale),
        )

    @Test
    fun `a screen that comes by itself during a back gesture is at its place`() {
        showSeries(UiState(signedIn = true))
        startSwipe()
        // The first scenes are found: the one that was to answer the gesture is gone.
        shown = shown.copy(waiting = series)
        val button = width("OK pour ces 10 séries")
        compose.runOnIdle { back.dispatchOnBackCancelled() }
        assertEquals(button, width("OK pour ces 10 séries"))
        startSwipe()
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithText("Commencer").assertIsDisplayed()
        val home = width("Commencer")
        // The place just touched is held back for a moment.
        look()
        compose.onNodeWithText("Commencer").performClick()
        assertEquals(button, width("OK pour ces 10 séries"))
        startSwipe()
        assertTrue(width("OK pour ces 10 séries") < button)
        compose.runOnIdle { back.onBackPressed() }
        assertEquals(home, width("Commencer"))
    }

    @Test
    fun `how the app works is told from the home screen and from the options`() {
        show(withTrash)
        compose.onNodeWithText("Comment l’application choisit").performScrollTo().performClick()
        compose.onNodeWithText("Je rapproche les photos semblables").assertIsDisplayed()
        save("41-comment-1")
        compose.onNodeWithText("Je cherche la plus belle").performScrollTo()
        compose.onNodeWithText("Yeux").performScrollTo().assertIsDisplayed()
        save("41-comment-2")
        compose.onNodeWithText("Et vos photos ?").performScrollTo().assertIsDisplayed()
        save("41-comment-3")
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithText("Options").performClick()
        compose.onNodeWithText("Comment l’application choisit").performScrollTo()
        save("41-comment-options")
        compose.onNodeWithText("Comment l’application choisit").performClick()
        // Without Immich, nothing is promised that only Immich does.
        shown = shown.copy(isLocal = true, phone = shown.phone.copy(canRead = true))
        compose.onNodeWithText("Immich m’aide à démarrer").assertDoesNotExist()
        compose.onNodeWithText("Yeux").assertDoesNotExist()
        compose.onNodeWithText("Sans Immich, je ne vois pas les visages", substring = true).performScrollTo()
        save("41-comment-local")
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithText("Toujours", substring = true).assertExists()
    }

    @Test
    fun `the weights shown are all those of the engine`() {
        for (isLocal in listOf(true, false)) assertEquals(1.0, weights(isLocal).sumOf { it.second }, 1e-9)
    }

    @Test
    fun `the last OK can be undone from the reward and from the trash, no longer from the home screen`() {
        val reward = Reward(1, 24, 0, advice.best, 87)
        show(withTrash.copy(canGoBack = true, reward = reward))
        compose.onNodeWithText("Annuler le dernier OK").assertDoesNotExist()
        save("42-accueil-sans-annuler")
        compose.onNodeWithText("Corbeille").performClick()
        save("42-corbeille-annuler")
        look()
        done.clear()
        compose.onNodeWithText("Annuler le dernier OK").performClick()
        assertEquals(listOf<Any>("undo"), done)
        // Straight to what came back.
        compose.onNodeWithText("Le choix proposé").assertIsDisplayed()
        shown = shown.copy(reward = reward)
        save("42-bravo-annuler")
        compose.onNodeWithText("Annuler le dernier OK").performClick()
        compose.onNodeWithText("Le choix proposé").assertIsDisplayed()
        shown = shown.copy(canGoBack = false, reward = reward)
        compose.onNodeWithText("Annuler le dernier OK").assertDoesNotExist()
        compose.onNodeWithText("Revenir à l’accueil").performClick()
        compose.onNodeWithText("Annuler le dernier OK").assertDoesNotExist()
        compose.onNodeWithText("Bonjour Mamie").assertIsDisplayed()
    }

    @Test
    fun `the arrow of an open scene goes back to the list`() {
        showSeries(UiState(signedIn = true, waiting = series))
        compare()
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.onNodeWithText("Le choix proposé").assertIsDisplayed()
    }

    @Test
    fun `each screen of the sorting has a visible way home`() {
        val state = withTrash.copy(waiting = emptyList())
        val screens =
            mapOf(
                "attente" to state.copy(finished = false),
                "perdue" to state.copy(finished = false, connectionLost = true),
                "fini" to state,
                "album" to state.copy(selection = Selection(Album("1", "Bretagne", 240)), canGoBack = true),
            )
        compose.mainClock.autoAdvance = false
        show(state)
        for ((name, screen) in screens) {
            compose.runOnIdle { shown = screen }
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(500)
            compose.onNodeWithText("Continuer le tri").performClick()
            compose.mainClock.advanceTimeBy(500)
            save("43-retour-$name")
            compose.onNodeWithContentDescription("Accueil").performClick()
            compose.mainClock.advanceTimeBy(500)
            compose.onNodeWithText("Bonjour Mamie").assertIsDisplayed()
        }
        assertEquals(listOf<Any>("all"), done)
    }

    @Test
    fun `a trash that does not work is told first on the home screen`() {
        show(withTrash.copy(trashTrouble = TrashTrouble.OFF))
        compose.onNodeWithText("Demandez à la personne qui a installé Immich", substring = true).assertIsDisplayed()
        save("44-corbeille-panne")
        compose.onNodeWithText("Demander de l’aide").performClick()
        assertEquals(listOf<Any>("help"), done)
        // Not true meanwhile, on any screen.
        val note = "vont à la corbeille d’Immich"
        compose.onNodeWithText(note, substring = true).assertDoesNotExist()
        compose.onNodeWithText("Ménage").performScrollTo().performClick()
        compose.onNodeWithText(note, substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Accueil").performClick()
        compose.onNodeWithText("Options").performClick()
        compose.onNodeWithText(note, substring = true).assertDoesNotExist()
    }

    @Test
    fun `changing the account says what is lost`() {
        show(withTrash.copy(pending = 2))
        compose.onNodeWithText("Options").performClick()
        compose.onNodeWithText("Changer de compte").performScrollTo().performClick()
        compose.onNodeWithText("trophées, jours de suite", substring = true).assertIsDisplayed()
        compose.onNodeWithText("2 choix ne sont pas encore envoyés", substring = true).assertIsDisplayed()
        compose.onNodeWithText("reste ouvert dans Immich", substring = true).assertIsDisplayed()
        saveDialog("45-changer-de-compte")
        compose.onNodeWithText("Annuler").performClick()
        assertEquals(emptyList<Any>(), done)
        compose.onNodeWithText("Changer de compte").performScrollTo().performClick()
        compose.onNodeWithText("Effacer et changer").performClick()
        assertEquals(listOf<Any>("sign out"), done)
    }

    @Test
    fun `a refused key says so above the address that was kept`() {
        show(UiState(problem = ConnectionProblem.SIGNED_OUT, server = server))
        compose.onNodeWithText("Immich ne reconnaît plus ce téléphone", substring = true).assertIsDisplayed()
        compose.onNodeWithText("photos.exemple.fr").assertIsDisplayed()
        compose.onNodeWithText("Adresse e-mail").performTextInput("mamie@exemple.fr")
        compose.onNodeWithText("Mot de passe").performTextInput("secret")
        save("46-cle-refusee")
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-420dpi", fontScale = 2f)
    fun `the new buttons are whole on a small phone with the largest text`() {
        val reward = Reward(1, 24, 0, advice.best, 87)
        show(withTrash.copy(canGoBack = true))
        whole("Continuer le tri", "Corbeille", "Options")
        save("47-grand-texte-accueil")
        compose.onNodeWithText("Continuer le tri").performClick()
        shown = shown.copy(reward = reward)
        whole("Annuler le dernier OK", "Revenir à l’accueil", "Continuer")
        save("47-grand-texte-bravo")
        shown = shown.copy(reward = null)
        compare()
        save("47-grand-texte-serie")
    }

    /** On screen, and no word of it cut. */
    private fun whole(vararg texts: String) =
        texts.forEach { text ->
            val node = compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
            val layouts = ArrayList<TextLayoutResult>()
            assertEquals(true, node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts))
            val layout = layouts.single()
            val lines = layout.multiParagraph
            assertTrue(text, lines.height <= layout.size.height + 1.5f)
            assertTrue(text, layout.lineCount > 1 || lines.maxIntrinsicWidth <= layout.size.width + 1.5f)
        }

    @Test
    fun `the trash asks to sign in once more`() {
        show(withTrash.copy(trash = false, asksTrash = true, server = server))
        compose.onNodeWithText("Mise à la corbeille").assertIsDisplayed()
        compose.onNodeWithText("Adresse e-mail").performTextInput("mamie@exemple.fr")
        compose.onNodeWithText("Mot de passe").performTextInput("secret")
        save("17-corbeille-connexion")
    }

    private val tidy = TidyState(Clutter.SCREENSHOTS, series.map { it.best } + series.take(2).map { it.photos[0] })

    @Test
    fun `the cleaning has its own menu`() {
        show(withTrash)
        save("18-accueil-menage")
        compose.onNodeWithText("Ménage").performScrollTo()
        save("19-accueil-bas")
        compose.onNodeWithText("Ménage").performScrollTo().performClick()
        save("20-menage")
        compose.onNodeWithText("Tickets et factures").performClick()
        assertEquals(listOf<Any>(Clutter.RECEIPTS), done)
        shown = shown.copy(trash = false)
        compose.onNodeWithText("Activer la corbeille").assertIsDisplayed()
        compose.onNodeWithText("Tickets et factures").assertDoesNotExist()
    }

    @Test
    fun `the reminders are offered last, and only by an Immich that can look for them`() {
        show(withTrash)
        compose.onNodeWithText("Ménage").performScrollTo().performClick()
        compose.onNodeWithText("Photos pense-bête").assertDoesNotExist()
        shown = withTrash.copy(hasReminders = true, isLocal = true, phone = PhoneState(canRead = true))
        compose.onNodeWithText("Tickets et factures").assertDoesNotExist()
        compose.onNodeWithText("Photos ratées").assertExists()
        compose.onNodeWithText("Photos pense-bête").assertDoesNotExist()
        shown = withTrash.copy(hasReminders = true)
        compose.onNodeWithText("Photos pense-bête").performScrollTo()
        save("20-menage-pense-bete")
        compose.onNodeWithText("Photos pense-bête").performClick()
        assertEquals(listOf<Any>(Clutter.REMINDERS), done)
        shown = shown.copy(tidy = tidy.copy(clutter = Clutter.REMINDERS, touched = setOf("b1")))
        compose.onNodeWithText("Mettre 11 photos à la corbeille").assertIsDisplayed()
        save("21-menage-pense-bete-page")
    }

    @Test
    @Config(qualifiers = "fr-w400dp-h860dp-night-420dpi")
    fun `the reminders in the dark`() = reminders("sombre")

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-420dpi", fontScale = 2f)
    fun `the reminders in very large text`() = reminders("texte-geant")

    private fun reminders(name: String) {
        show(withTrash.copy(hasReminders = true))
        compose.onNodeWithText("Ménage").performScrollTo().performClick()
        compose.onNodeWithText("Photos pense-bête").performScrollTo().assertIsDisplayed()
        save("20-menage-pense-bete-$name")
        compose.mainClock.autoAdvance = false
        shown = shown.copy(tidy = TidyState(Clutter.REMINDERS))
        Snapshot.sendApplyNotifications()
        repeat(6) { compose.mainClock.advanceTimeBy(500) }
        compose.onNodeWithText("Dans le doute, je ne montre pas la photo", substring = true).assertExists()
        save("22-menage-pense-bete-attente-$name")
    }

    @Test
    fun `the cleaning shows what it looks for until there is a page`() {
        show(withTrash)
        compose.onNodeWithText("Ménage").performScrollTo().performClick()
        // The endless animations stop for good under the clock that runs alone.
        compose.mainClock.autoAdvance = false
        for (clutter in Clutter.entries) {
            compose.runOnIdle { shown = withTrash }
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(500)
            compose.runOnIdle { shown = withTrash.copy(tidy = TidyState(clutter, seen = 40, total = 200)) }
            Snapshot.sendApplyNotifications()
            repeat(6) { compose.mainClock.advanceTimeBy(500) }
            val wait =
                when {
                    clutter == Clutter.REMINDERS -> "Immich cherche vos photos"
                    clutter.isSets -> "Quelques images de vos vidéos"
                    clutter.isKept -> "Je cherche…"
                    clutter.isVideo -> "La durée, le poids et le nom"
                    else -> "Je regarde vos photos une à une"
                }
            compose.onNodeWithText(wait, substring = true).assertExists()
            compose.onNodeWithText("Touchez les photos à garder", substring = true).assertDoesNotExist()
            save("22-menage-attente-$clutter")
        }
    }

    @Test
    fun `a page of the cleaning says what goes, and each photo can be seen large`() {
        show(withTrash)
        compose.onNodeWithText("Ménage").performScrollTo().performClick()
        shown = shown.copy(tidy = tidy.copy(touched = setOf("b1"), last = 12))
        compose.onNodeWithText("Reprendre ces 12 photos").assertIsDisplayed()
        compose.onNodeWithText("Mettre 11 photos à la corbeille").assertIsDisplayed()
        compose.onNodeWithContentDescription("Photo 2").assertIsOn()
        save("21-menage-page")
        compose.onNodeWithContentDescription("Agrandir Photo 1").performClick()
        compose.onNodeWithText("Photo 1 sur 12").assertIsDisplayed()
        keepOrNot().performClick()
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.mainClock.advanceTimeBy(LOOK + 100)
        compose.onNodeWithText("Mettre 11 photos à la corbeille").performClick()
        assertEquals(listOf<Any>("b0", 12), done)
        shown = shown.copy(tidy = tidy.copy(touched = tidy.page.mapTo(HashSet()) { it.id }))
        compose.onNodeWithText("Garder toutes ces photos").assertIsDisplayed()
        shown = shown.copy(tidy = TidyState(Clutter.BLURRED, connectionLost = true))
        compose.onNodeWithText("Je réessaie tout seul", substring = true).assertIsDisplayed()
        shown = shown.copy(tidy = TidyState(Clutter.BLURRED, finished = true))
        compose.onNodeWithText("Rien d’autre à nettoyer ici !").assertIsDisplayed()
        save("22-menage-fini")
    }

    private fun film(
        id: String,
        seconds: Long,
        size: Long,
    ) = Photo(id, "$id.mp4", 0, 1920, 1080, "video/mp4", size, duration = seconds * 1_000)

    @Test
    fun `the videos have their own part, where each one can be played`() {
        show(withTrash.copy(library = LibraryCount(800, 40)))
        compose.onNodeWithText("Vidéos").performScrollTo().performClick()
        compose.onNodeWithText("Captures d’écran").assertDoesNotExist()
        save("40-videos")
        compose.onNodeWithText("Vidéos en double").performClick()
        assertEquals(listOf<Any>(Clutter.VIDEO_COPIES), done)
        val stays = listOf(film("c0", 65, 85_000_000), film("c1", 8, 12_000_000))
        val sent = listOf(film("b0", 65, 4_000_000), film("b1", 8, 900_000)).map { it.copy(width = 640, height = 360) }
        val copies = listOf(stays[0], sent[0], stays[1], sent[1])
        val better = mapOf("b0" to stays[0], "b1" to stays[1])
        shown =
            shown.copy(tidy = TidyState(Clutter.VIDEO_COPIES, copies, setOf("b1"), finished = true, better = better))
        compose.onNodeWithText("Mettre 1 vidéo à la corbeille").assertIsDisplayed()
        compose.onNodeWithText("1:05 · 1920 × 1080 · 85", substring = true).assertIsDisplayed()
        compose.onNodeWithText("1:05 · 640 × 360 · 4", substring = true).assertIsDisplayed()
        compose.onNodeWithText("1 gardée sur 2").assertIsDisplayed()
        save("41-videos-doubles")
        compose.onNodeWithContentDescription("Comparer les 2 versions, Vidéo 1 sur 2").performClick()
        compose.onNodeWithContentDescription("Vidéo 1").assertIsOn()
        compose.onNodeWithContentDescription("Vidéo 2").assertIsOff()
        compose.onNodeWithText("Albums : Vacances, Mamie").assertIsDisplayed()
        compose.onNodeWithText("Voir le choix de l’application").assertDoesNotExist()
        save("41-videos-versions")
        compose.onNodeWithText("compte tout de suite.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Les garder toutes").performClick()
        assertEquals("only what changes, and it counts at once", listOf<Any>("b0", 2), done.takeLast(2))
        // On to the other one, once this one has left.
        shown = shown.copy(tidy = shown.tidy?.copy(found = copies.drop(2), sets = 2, last = 2, finished = false))
        compose.onNodeWithContentDescription("Vidéo 1").assertIsOn()
        compose.onNodeWithText("Albums : Vacances, Mamie").assertDoesNotExist()
        compose.onNodeWithContentDescription("Retour").performClick()
        // The search is not waited for.
        shown = shown.copy(tidy = shown.tidy?.copy(sets = 1, seen = 60, total = 300, touched = emptySet()))
        compose.onNodeWithText("60 vidéos regardées sur 300").assertIsDisplayed()
        compose.onNodeWithText("Mettre 1 vidéo à la corbeille").assertIsDisplayed()
        compose.onNodeWithText("Revenir sur le dernier choix").performScrollTo().assertIsDisplayed()
        save("41-videos-attente")
        shown =
            shown.copy(tidy = TidyState(Clutter.VIDEO_COPIES, copies, setOf("b1"), finished = true, better = better))
        compose.onNodeWithContentDescription("Comparer les 2 versions, Vidéo 1 sur 2").performClick()
        compose.onNodeWithContentDescription("Lire, Vidéo 2").performClick()
        // Nothing to play it with here.
        compose.onNodeWithText("Cette vidéo ne peut pas être lue ici", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Détails du fichier").performClick()
        compose.onNodeWithText("Dans aucun album").assertIsDisplayed()
        compose.onNodeWithText("b0.mp4").assertExists()
        save("41-videos-details")
        compose.onNodeWithContentDescription("Photo précédente").performClick()
        compose.onNodeWithText("Albums : Vacances, Mamie").assertIsDisplayed()
        compose.onNodeWithText("Dans aucun album").assertDoesNotExist()
        compose.onNodeWithContentDescription("Photo suivante").performClick()
        keepOrNot().performClick()
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.onNodeWithContentDescription("Retour").performClick()
        assertEquals("b0", done.last())
        val won = Reward(2, 4, 97_000_000, stays[0], 104, 100, setOf(Trophy.LIGHT), isFilm = true)
        shown = shown.copy(reward = won)
        compose.onNodeWithText("Nouveau trophée :").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Revenir à l’accueil").assertIsDisplayed()
        compose.onNodeWithText("Encore 1 page avant la fin").performScrollTo().assertIsDisplayed()
        save("41-videos-bravo")
        compose.mainClock.advanceTimeBy(LOOK + 100)
        compose.onNodeWithText("Continuer").performClick()
        assertEquals(null, shown.reward)
        shown = shown.copy(reward = null, tidy = TidyState(Clutter.VIDEO_COPIES, finished = true, last = 2, won = won))
        compose.onNodeWithText("+4 vidéos triées").assertExists()
        compose.onNodeWithText("Rien d’autre à nettoyer ici !").assertExists()
        save("41-videos-fini")
        shown = shown.copy(tidy = TidyState(Clutter.VIDEO_ALIKE, copies, finished = true, better = better))
        compose.onNodeWithText("Tout garder et continuer").assertIsDisplayed()
        compose.onAllNodesWithText("Comparer les 2 vidéos")[0].assertIsDisplayed()
        save("41-videos-proches")
        val heavy = listOf(film("b0", 600, 3_400_000_000), film("b1", 300, 1_200_000_000), film("b2", 60, 400_000_000))
        shown = shown.copy(tidy = TidyState(Clutter.VIDEO_LARGE, heavy, finished = true))
        compose.onNodeWithText("Tout garder et continuer").assertIsDisplayed()
        compose.onNodeWithContentDescription("Vidéo 2").assertIsOn()
        shown = shown.copy(tidy = shown.tidy?.copy(touched = setOf("b1")))
        compose.onNodeWithContentDescription("Vidéo 2").assertIsOff()
        compose.onNodeWithText("Mettre 1 vidéo à la corbeille").assertIsDisplayed()
        save("42-videos-lourdes")
    }

    @Test
    fun `the versions of a photo come among the scenes, told by their size and their date`() {
        val good = Photo("c0", "IMG_1.jpg", 1_700_000_000_000, 4000, 3000, fileSize = 1_500_000)
        val poor = good.copy(id = "b0", takenAt = good.takenAt + 5 * 86_400_000L, fileSize = 96_000)
        val copies = Ranking.adviseCopies(listOf(good, poor)).copy(isCopies = true)
        showSeries(withTrash.copy(waiting = listOf(copies) + series))
        compose.onNodeWithText("La même photo, en plusieurs versions").assertIsDisplayed()
        compose.onNodeWithText("4000 × 3000 · 1,5", substring = true).assertIsDisplayed()
        compose.onNodeWithText("4000 × 3000 · 96", substring = true).assertIsDisplayed()
        save("43-photos-doubles")
        compose.onNodeWithContentDescription("Comparer les 2 versions, ", substring = true).performClick()
        compose.onNodeWithContentDescription("Photo 1").assertIsOn()
        compose.onNodeWithContentDescription("Photo 2").assertIsOff()
        compose.onNodeWithText("Albums : Vacances, Mamie").assertIsDisplayed()
        save("43-photos-versions")
        // As for any other scene: the button was missing there.
        compose.onNodeWithText("Voir le choix de l’application").assertIsDisplayed().performClick()
        compose.onNodeWithText("Choisie : l’originale").assertExists()
        compose.onNodeWithText("Non choisie : copie").assertExists()
        assertEquals("the file is told once", 2, compose.onAllNodesWithText("IMG_1.jpg").fetchSemanticsNodes().size)
        picture("43-photos-versions-choix", compose.onRoot())
        look()
        compose.onNodeWithText("Cacher le choix de l’application").assertIsDisplayed().performClick()
        compose.onNodeWithText("Choisie : l’originale").assertDoesNotExist()
    }

    /** Android turns it off after half a minute, and the search with it. */
    @Test
    fun `the screen stays on while the videos are compared, but not for ever`() {
        show(withTrash.copy(library = LibraryCount(800, 40)))
        compose.onNodeWithText("Vidéos").performScrollTo().performClick()

        fun isOn() =
            compose.runOnIdle {
                (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view.keepScreenOn
            }
        assertFalse(isOn())
        shown = shown.copy(tidy = TidyState(Clutter.VIDEO_COPIES))
        assertTrue(isOn())
        compose.mainClock.advanceTimeBy(LONG_WAIT + 1_000)
        assertFalse(isOn())
        shown = shown.copy(tidy = shown.tidy?.copy(turn = 1))
        assertTrue("somebody is there", isOn())
        shown = shown.copy(tidy = shown.tidy?.copy(finished = true))
        assertFalse(isOn())
    }

    @Test
    fun `the search of the videos may go on while the phone charges`() {
        val films = withTrash.copy(library = LibraryCount(800, 40), tidy = TidyState(Clutter.VIDEO_COPIES))
        show(films.copy(prepares = false))
        compose.onNodeWithText("Vidéos").performScrollTo().performClick()
        compose.onNodeWithText("Continuer pendant la charge").performClick()
        assertEquals(listOf<Any>(true), done)
        shown = films.copy(prepares = true)
        compose.onNodeWithText("Inutile d’attendre", substring = true).assertExists()
        save("41-videos-charge")
        // Not on the web, nor where it takes a moment.
        shown = films.copy(prepares = null)
        compose.onNodeWithText("Inutile d’attendre", substring = true).assertDoesNotExist()
        shown = films.copy(prepares = true, tidy = TidyState(Clutter.VIDEO_LARGE))
        compose.onNodeWithText("Inutile d’attendre", substring = true).assertDoesNotExist()
    }

    @Test
    fun `what goes on while the phone charges is explained, and can be turned off`() {
        show(withTrash.copy(prepares = true))
        compose.onNodeWithText("Options").performClick()
        compose.onNodeWithText("Préparer la suite pendant la charge").performScrollTo().performClick()
        assertEquals(listOf<Any>(false), done)
        compose.onNodeWithText("Rien ne va à la corbeille", substring = true).performScrollTo()
        compose.onNodeWithText("Dernière préparation : pas encore.").performScrollTo()
        save("41-options-charge")
        shown = shown.copy(prepared = Prepared(System.currentTimeMillis() - 5 * 60_000, 57))
        compose.onNodeWithText("57 séries prêtes.", substring = true).assertExists()
        shown = shown.copy(prepares = false)
        compose.onNodeWithText("57 séries prêtes.", substring = true).assertDoesNotExist()
        shown = withTrash.copy(asking = Ask.CHARGE)
        compose.onNodeWithText("Préparer pendant la charge").assertExists()
        compose.onNodeWithText("Android va vous demander", substring = true).assertExists()
        save("41-permission-charge")
        shown = shown.copy(canTell = true)
        compose.onNodeWithText("Android va vous demander", substring = true).assertDoesNotExist()
        save("41-permission-charge-accordee")
        shown = withTrash.copy(asking = Ask.NOTIFY)
        compose.onNodeWithText("Préparer pendant la charge").assertDoesNotExist()
    }

    @Test
    fun `without a video, or without Immich, that part is not there`() {
        show(withTrash.copy(library = LibraryCount(800, 0)))
        compose.onNodeWithText("Vidéos").assertDoesNotExist()
        shown = shown.copy(isLocal = true, library = LibraryCount(800, 40), phone = PhoneState(canRead = true))
        compose.onNodeWithText("Vidéos").assertDoesNotExist()
        compose.onNodeWithText("Mois par mois").assertExists()
    }

    private val months =
        (2021 downTo 2019)
            .flatMap { year ->
                (12 downTo 1).map { YearMonth.of(year, it) }
            }.filter { it.monthValue != 2 }

    @Test
    fun `the months are gone through one by one`() = monthByMonth("")

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-420dpi", fontScale = 2f)
    fun `the months in very large text`() = monthByMonth("-texte-geant")

    @Test
    @Config(qualifiers = "fr-w400dp-h860dp-night-420dpi")
    fun `the months in the dark`() = monthByMonth("-sombre")

    private fun monthByMonth(name: String) {
        show(withTrash)
        compose.onNodeWithText("Mois par mois").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf<Any>("months"), done) }
        shown = shown.copy(monthsLost = true)
        compose.onNodeWithText("Réessayer").performScrollTo().assertIsDisplayed()
        shown = shown.copy(months = months, monthsDone = mapOf("2021-12" to 1L, "2020-06" to 1L, "2019-07" to 1L))
        compose.onNodeWithText("3 mois revus sur 33").assertExists()
        save("43-mois$name")
        compose.onNodeWithContentDescription("Juin 2020").performScrollTo().performClick()
        assertEquals(YearMonth.of(2020, 6), done.last())
        val june = TidyState(Clutter.MONTH, tidy.found, setOf("b1"), finished = true, month = YearMonth.of(2020, 6))
        shown = shown.copy(tidy = june)
        val won = Reward(1, 9, 21_000_000, june.found[0], 104, isLookedOver = true)
        compose.onNodeWithText("Juin 2020").assertIsDisplayed()
        compose.onNodeWithText("Mettre 1 photo à la corbeille").assertIsDisplayed()
        save("44-mois-page$name")
        shown = shown.copy(tidy = june.copy(found = emptyList(), last = 9, won = won))
        compose.onNodeWithText("Juin 2020, c’est fait !").assertExists()
        compose.onNodeWithText("9 photos revues").assertExists()
        compose.onNodeWithText("Mo gagnés", substring = true).assertExists()
        save("45-mois-fini$name")
        compose.onNodeWithText("Revenir sur la page d’avant").performClick()
        assertEquals("back", done.last())
        compose.onNodeWithText("Un autre mois").performClick()
        assertTrue(done.last() in shown.monthsLeft)
    }

    @Test
    fun `the challenge of the day leads where it can be won`() {
        show(withTrash.copy(challenge = Challenge(Quest.TIDY, 5)))
        compose.onNodeWithText("Enlever 12 photos ou vidéos grâce au ménage").performScrollTo().assertIsDisplayed()
        save("46-defi")
        shown = shown.copy(challenge = Challenge(Quest.TIDY, 12))
        // What was done is said, and there is nothing left to go to.
        compose.onNodeWithText("Défi du jour relevé !").assertIsDisplayed().assertHasNoClickAction()
        compose.onNodeWithText("12 photos ou vidéos enlevées grâce au ménage").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(emptyList<Any>(), done) }
        save("47-defi-releve")
        shown = shown.copy(challengeWon = Challenge(Quest.SPACE, 82_000_000), prizes = listOf(Trophy.FIRST))
        compose.onNodeWithText("82", substring = true).assertIsDisplayed()
        save("47-defi-bravo")
        compose.mainClock.advanceTimeBy(LOOK + 100)
        compose.onNodeWithText("Continuer").performClick()
        compose.onNodeWithText("Bravo, nouveau trophée gagné !").assertIsDisplayed()
        shown = shown.copy(prizes = emptyList())
        shown = shown.copy(challenge = Challenge(Quest.MONTH, 0))
        compose.onNodeWithText("Revoir un mois jusqu’au bout").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf<Any>("months"), done) }
    }

    @Test
    fun `a removed photo is seen large, then comes back, once`() {
        show(withTrash)
        compose.onNodeWithText("Corbeille").performClick()
        shown = shown.copy(removed = listOf(Removed("a"), Removed("b", isBack = true), Removed("c")))
        save("23-corbeille")
        compose.onNodeWithContentDescription("Photo 1").performClick()
        assertEquals("looking at it changes nothing", listOf<Any>("removed"), done)
        save("23-corbeille-photo")
        compose.onNodeWithText("Reprendre cette photo").performClick()
        compose.onNodeWithText("Un instant…").performClick()
        shown = shown.copy(removedLost = true)
        compose.onNodeWithText("Immich ne répond pas", substring = true).assertIsDisplayed()
        save("23-corbeille-panne")
        compose.onNodeWithText("Reprendre cette photo").performClick()
        shown = shown.copy(removedLost = false, removed = shown.removed?.map { it.copy(isBack = it.id != "c") })
        compose.onNodeWithText("✓ Reprise").performClick()
        assertEquals("not twice", listOf<Any>("removed", "a", "a"), done)
        compose.onNodeWithContentDescription("Retour").performClick()
        shown = shown.copy(removed = emptyList())
        compose.onNodeWithText("Aucune photo à reprendre ici.").assertIsDisplayed()
    }

    @Test
    fun `an API key takes the place of the email and the password`() {
        show(UiState(server = server))
        compose.onNodeWithText("Utiliser une clé d’API").performScrollTo().performClick()
        compose.onNodeWithText("Adresse e-mail").assertDoesNotExist()
        compose.onNodeWithText("user.read", substring = true).assertExists()
        compose.onNodeWithText("asset.delete", substring = true).assertExists()
        compose.onNodeWithText("Mettre à la corbeille", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("asset.delete", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Clé d’API").performScrollTo().performTextInput("abc")
        compose.onNodeWithText("Se connecter").performScrollTo().performClick()
        assertEquals(listOf("https://photos.exemple.fr", "abc", "false"), signedIn)
        shown = shown.copy(problem = ConnectionProblem.MISSING_RIGHTS, missingRights = listOf("face.read"))
        compose.onNodeWithText("Il manque des droits à cette clé :\nface.read").performScrollTo().assertIsDisplayed()
        save("24-cle")
    }

    @Test
    fun `through the browser, the address is enough`() {
        show(UiState(problem = ConnectionProblem.PASSWORD_LOGIN_OFF, server = server))
        compose.onNodeWithText("Passer par le navigateur (SSO)").performScrollTo().performClick()
        compose.onNodeWithText("Adresse e-mail").assertDoesNotExist()
        compose.onNodeWithText("Mot de passe").assertDoesNotExist()
        look()
        compose.onNodeWithText("Ouvrir la page de connexion").performScrollTo().performClick()
        assertEquals(listOf("https://photos.exemple.fr", "true"), signedIn)
        shown = shown.copy(problem = null)
        save("58-sso")
        for ((problem, text) in listOf(
            ConnectionProblem.SSO_OFF to "n’a pas de connexion par le navigateur",
            ConnectionProblem.SSO_REFUSED to "n’a pas accepté ce compte",
            ConnectionProblem.SSO_NO_BROWSER to "Aucun navigateur de ce téléphone",
        )) {
            shown = shown.copy(problem = problem)
            compose.onNodeWithText(text, substring = true).performScrollTo().assertIsDisplayed()
        }
        save("58-sso-navigateur")
        compose.onNodeWithText("Utiliser un mot de passe").performScrollTo().performClick()
        compose.onNodeWithText("Mot de passe").assertExists()
    }

    @Test
    fun `for the trash, the key in use may be kept`() {
        show(withTrash.copy(trash = false, asksTrash = true, way = Way.KEY, server = server))
        compose.onNodeWithText("asset.delete", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Se connecter").performScrollTo().performClick()
        assertEquals(listOf("https://photos.exemple.fr", "", "true"), signedIn)
    }

    @Test
    fun `the trophies within reach are on the home screen, all of them behind`() {
        val towards = Trophy.entries.associateWith { 0.1f } + mapOf(Trophy.GIGABYTE to 0.75f, Trophy.WEEK to 0.4f)
        show(withTrash.copy(trophies = setOf(Trophy.FIRST, Trophy.LIGHT), towards = towards))
        compose.onNodeWithContentDescription("1 Go gagnés, 75", substring = true).performScrollTo().assertIsDisplayed()
        save("25-accueil-trophees")
        compose.onNodeWithText("Trophées : 2 sur ${Trophy.entries.size}").performClick()
        compose.onNodeWithContentDescription("100 Mo gagnés, gagné").assertIsDisplayed()
        save("26-trophees")
        compose.onNodeWithContentDescription("20 Go gagnés, 10", substring = true).assertExists()
    }

    private val scores =
        listOf(
            FamilyScore("papi", "Papi", 1_250, 4_300_000_000, 120),
            FamilyScore("me", "Mamie", 312, 1_200_000_000, 40),
            FamilyScore("lea", "Léa", 80, 300_000_000, 0),
        )

    @Test
    fun `the family, the best week first, and nobody last`() {
        show(withTrash.copy(family = FamilyState(isOn = true, album = "Famille", me = "me", scores = scores)))
        compose.onNodeWithText("80 en tout").performScrollTo().assertIsDisplayed()
        save("27-famille-accueil")
        // The main figure leads there.
        compose.onNodeWithText("Niveau", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("Scores et trophées").assertIsDisplayed()
        compose.onNodeWithText("160 photos triées cette semaine").assertIsDisplayed()
        compose.onNodeWithText("🌟 Papi", substring = true).assertIsDisplayed()
        compose.onNodeWithText("0 photo triée cette semaine", substring = true).assertDoesNotExist()
        assertTrue("showFamily" in done)
        save("27-famille")
        compose.onNodeWithText("Album « Famille »").performScrollTo().performClick()
        compose.onNodeWithText("Retirer mes chiffres").performScrollTo().performClick()
        assertTrue("leaveFamily" in done)
    }

    @Test
    fun `the person knows that the app joined by itself, and may leave at once`() {
        show(
            withTrash.copy(
                family = FamilyState(isOn = true, album = "Famille", isNew = true, me = "me", scores = scores),
            ),
        )
        compose.onNodeWithText("dans l’album partagé « Famille »", substring = true).assertIsDisplayed()
        save("27-famille-nouveau")
        compose.onNodeWithText("D’accord").performScrollTo().performClick()
        assertTrue("stayInFamily" in done)
        compose.onNodeWithText("Retirer mes chiffres").performClick()
        assertTrue("leaveFamily" in done)
        shown = shown.copy(family = FamilyState(hasLeft = true))
        compose.onNodeWithText("En famille").assertDoesNotExist()
        shown = shown.copy(family = FamilyState())
        compose.onNodeWithText("En famille").performScrollTo().performClick()
        compose.onNodeWithText("Chacun voit les chiffres", substring = true).assertIsDisplayed()
    }

    @Test
    fun `the person is always among the first of the family`() {
        val many = (1..5).map { FamilyScore("$it", "$it", 10, 0, 10 - it) }
        assertEquals(listOf("1", "2", "5"), atAGlance(many, "5").map { it.userId })
        assertEquals(listOf("1", "2", "3"), atAGlance(many, "2").map { it.userId })
        assertEquals(listOf("1", "2", "3"), atAGlance(many, null).map { it.userId })
    }

    @Test
    fun `an album for the family, only once the person said yes`() {
        val albums = listOf(SharedAlbum("a", "Famille", 4), SharedAlbum("b", "Noël", 2))
        show(withTrash.copy(family = FamilyState(albums = albums)))
        compose.onNodeWithText("Trophées :", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("En famille").performClick()
        compose.onNodeWithText("Partagé avec 3 personnes").assertIsDisplayed()
        save("28-famille-album")
        compose.onNodeWithText("Famille").performClick()
        assertTrue("joinFamily" !in done)
        saveDialog("29-famille-question")
        compose.onNodeWithText("Montrer mes chiffres").performClick()
        assertTrue("joinFamily" in done)
        shown = shown.copy(family = FamilyState(albums = emptyList()))
        compose.onNodeWithText("Dans Immich, créez un album", substring = true).assertIsDisplayed()
        shown = shown.copy(family = FamilyState(lacksRights = true))
        compose.onNodeWithText("Se reconnecter").performClick()
        assertTrue("renewKey" in done)
    }

    @Test
    fun `among many shared albums, the one for the figures first, the others by their name`() {
        val names = List(20) { "Vacances ${it + 1}" } + listOf("Station de ski", "Stats de la famille", "Florilège")
        val albums = names.map { SharedAlbum(it, it, 3) }
        show(withTrash.copy(family = FamilyState(albums = albums)))
        compose.onNodeWithText("Trophées :", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("En famille").performClick()
        compose.onAllNodesWithText("Sans doute celui-ci", substring = true).assertCountEquals(1)
        compose.onNodeWithText("Stats de la famille").assertIsDisplayed()
        save("28-famille-albums")
        compose.onNodeWithText("Station de ski").assertDoesNotExist()
        compose.onNodeWithText("Chercher un album").performScrollTo().performTextInput("ski")
        compose.onNodeWithText("Station de ski").assertIsDisplayed()
        compose.onNodeWithText("Stats de la famille").assertDoesNotExist()
        save("28-famille-recherche")
        compose.onNodeWithContentDescription("Effacer").performClick()
        compose.onNodeWithText("Voir les 8 autres").performScrollTo().performClick()
        compose.onNodeWithText("Station de ski").performScrollTo().performClick()
        compose.onNodeWithText("Montrer mes chiffres").performClick()
        assertTrue("joinFamily" in done)
    }

    /** Until this many seconds after it came in. */
    private fun follow(
        visitor: Visitor,
        seconds: Int,
    ) {
        compose.mainClock.autoAdvance = false
        shown = shown.copy(visitor = visitor)
        compose.mainClock.advanceTimeUntil(20_000) {
            compose.onNodeWithContentDescription(visitor.french).run { exists() && getBoundsInRoot().right > 60.dp }
        }
        compose.mainClock.advanceTimeBy(seconds * 1_000L)
    }

    private val Visitor.french get() = RuntimeEnvironment.getApplication().getString(title)

    private fun SemanticsNodeInteraction.exists() = runCatching { assertExists() }.isSuccess

    @Test
    fun `a visitor crosses the home screen, is met once, answers to a touch and leaves`() {
        for (visitor in Visitor.entries) {
            // In front of the words for a moment, high up: the contrast found there is that of its own colors.
            val save = if (visitor == Visitor.BALLOON) { name -> picture(name, compose.onRoot()) } else ::save
            done.clear()
            if (visitor == Visitor.entries.first()) show(withTrash) else shown = withTrash
            follow(visitor, 2)
            save("30-visite-${visitor.name.lowercase()}")
            compose.onNodeWithContentDescription(visitor.french).performClick()
            compose.mainClock.advanceTimeBy(700)
            compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(visitor.answer)).assertExists()
            save("31-touche-${visitor.name.lowercase()}")
            compose.mainClock.advanceTimeBy(60_000)
            assertEquals(null, shown.visitor)
            assertEquals(listOf<Any>(visitor), done)
        }
    }

    @Test
    fun `the button under a visitor still works, and nobody comes beside the photos`() {
        show(withTrash.copy(waiting = series))
        follow(Visitor.CAT, 5)
        val cat = compose.onNodeWithContentDescription("Un chat").getBoundsInRoot()
        val button = compose.onNodeWithText("Continuer le tri")
        assertTrue("never over it", cat.bottom <= button.getBoundsInRoot().top)
        button.performClick()
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithContentDescription("Un chat").assertDoesNotExist()
        compose.onNodeWithText("OK pour ces 10 séries").assertIsDisplayed()
    }

    @Test
    fun `the notebook shows who was met, and hides the others`() {
        show(withTrash)
        compose.onNodeWithText("Carnet des visiteurs").assertDoesNotExist()
        shown = withTrash.copy(met = mapOf(Visitor.CAT to 3, Visitor.SNAIL to 1))
        compose.onNodeWithText("Carnet des visiteurs").performScrollTo().performClick()
        compose.onNodeWithText("3 visites").assertIsDisplayed()
        compose.onNodeWithText("Un hérisson").assertDoesNotExist()
        save("32-carnet")
        for (season in Season.entries) compose.onNodeWithText(season.liked).assertDoesNotExist()
        shown = withTrash.copy(met = Visitor.entries.associateWith { 2 })
        save("32-carnet-plein")
        shown = shown.copy(season = Season.WINTER)
        save("32-carnet-hiver")
        val robin = compose.onNodeWithText("Un rouge-gorge").getBoundsInRoot()
        assertTrue("on top", robin.top < compose.onNodeWithText("Un papillon").getBoundsInRoot().top)
    }

    private val Season.liked get() =
        when (this) {
            Season.SPRING -> "Elle aime le printemps"
            Season.SUMMER -> "Il aime l’été"
            Season.AUTUMN -> "Il aime l’automne"
            Season.WINTER -> "Il aime l’hiver"
        }

    @Test
    fun `those of a season are not counted among the six`() {
        show(withTrash.copy(met = mapOf(Visitor.CAT to 1, Visitor.ROBIN to 2, Visitor.CRAB to 1)))
        compose.onNodeWithText("1 visiteur rencontré sur 6", useUnmergedTree = true).assertExists()
    }

    private fun seasons(name: String) {
        val reward = Reward(sorted = 120, photos = 20, spareBytes = 48_000_000, best = advice.best, run = 1)
        showSeries(withTrash)
        compose.mainClock.autoAdvance = false
        for (season in listOf(null) + Season.entries) {
            shown = shown.copy(season = season, reward = null)
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(500)
            shown = shown.copy(reward = reward)
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(1_900)
            save("33-bravo-$name-${season?.name?.lowercase() ?: "sans"}")
        }
    }

    @Test
    fun `each season has its confetti`() = seasons("jour")

    @Test
    @Config(qualifiers = "+night")
    fun `each season has its confetti, in the dark too`() = seasons("nuit")

    @Test
    fun `an album or a period, in one touch`() {
        val albums = listOf(Album("1", "Bretagne", 240), Album("2", "Import Lightroom", 1_250))
        show(
            withTrash.copy(
                waiting = emptyList(),
                finished = false,
                albums = albums,
                albumsDone = 2,
                today = LocalDate.of(2026, 7, 2),
            ),
        )
        compose.onNodeWithText("Que trier ?").performScrollTo().performClick()
        save("27-que-trier")
        compose.onNodeWithText("L’été 2026").performClick()
        val summer = Selection.of(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 8, 31))
        shown = shown.copy(selection = summer)
        // Straight to the search, which tells what it looks through.
        compose.onNodeWithText("Du 1er juin 2026 au 31 août 2026").assertIsDisplayed()
        save("30-recherche")
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithText("Que trier ?").performScrollTo().performClick()
        compose.onNodeWithText("Import Lightroom").performScrollTo().performClick()
        assertEquals(listOf(summer, Selection(albums[1])), done)
        compose.mainClock.autoAdvance = false
        shown = shown.copy(selection = Selection(albums[1]), finished = true)
        compose.mainClock.advanceTimeBy(1_600)
        save("31-rien-confettis")
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Parfait !").assertIsDisplayed()
        compose.onNodeWithText("Import Lightroom").assertIsDisplayed()
        save("31-rien")
        // Leaving it another way brings the whole library back too.
        compose.runOnIdle { back.onBackPressed() }
        assertEquals("all", done.last())
        shown = shown.copy(selection = null)
        compose.onNodeWithText("Que trier ?").performScrollTo().performClick()
        compose.onNodeWithText("Choisir deux dates").performScrollTo().performClick()
        compose.onNodeWithText("Trier ces photos").assertDoesNotExist()
        save("28-dates")
    }

    @Test
    fun `the phone is only spoken of when there is something to do`() {
        val none = withTrash.copy(phone = PhoneState())
        show(none)
        save("29-telephone")
        compose.onNodeWithText("Non merci").performScrollTo().performClick()
        shown = none.copy(phone = PhoneState(on = true, canRead = false))
        compose.onNodeWithText("Autoriser").performScrollTo().performClick()
        shown = none.copy(phone = PhoneState(on = true, canRead = true, waiting = 3))
        compose.onNodeWithText("3 photos à mettre à la corbeille du téléphone").performScrollTo().assertIsDisplayed()
        look()
        compose.onNodeWithText("Ne plus demander à chaque fois").performScrollTo().performClick()
        assertEquals(listOf<Any>(false, "allow", "manage"), done)
        for (quiet in listOf(PhoneState(on = false), PhoneState(on = true, canRead = true, canManage = true))) {
            shown = none.copy(phone = quiet)
            compose.onNodeWithText("Libérer aussi ce téléphone ?").assertDoesNotExist()
        }
        shown = none.copy(trashed = 0)
        compose.onNodeWithText("Libérer aussi ce téléphone ?").assertDoesNotExist()
    }

    @Test
    fun `stopping holds, even for a hand that taps twice`() {
        val reward = Reward(1, 24, 0, advice.best, 87)
        showSeries(withTrash)
        shown = shown.copy(reward = reward)
        val stop = compose.onNodeWithText("Revenir à l’accueil").getBoundsInRoot()
        compose.onNodeWithText("Revenir à l’accueil").performClick()
        val go = compose.onNodeWithText("Continuer le tri").getBoundsInRoot()
        assertTrue("the same place: $stop, $go", go.top < stop.bottom && stop.top < go.bottom)
        compose.onNodeWithText("Continuer le tri").performClick()
        compose.onNodeWithText("Bonjour Mamie").assertIsDisplayed()
        look()
        compose.onNodeWithText("Continuer le tri").performClick()
        compose.onNodeWithText("Le choix proposé").assertIsDisplayed()
    }

    @Test
    fun `the series tells how many are left to see, and what is being sorted`() {
        val album = Album("1", "Bretagne", 240)
        showSeries(UiState(signedIn = true, waiting = series, selection = Selection(album)))
        compose.onNodeWithText("Album Bretagne").assertIsDisplayed()
        compose.onNodeWithText("Essai : aucune photo n’est retirée").assertIsDisplayed()
        compose.onNodeWithText("9 séries pas encore vues").assertIsDisplayed()
        save("49-serie-album")
        list().performScrollToIndex(11)
        compose.onNodeWithText("pas encore vue", substring = true).assertDoesNotExist()
        // Seen once, it is not asked again; the way back never leaves.
        list().performScrollToIndex(0)
        compose.onNodeWithText("pas encore vue", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Accueil").assertIsDisplayed()
    }

    @Test
    fun `an upright photo is seen whole in the series`() {
        // Red at both ends, where a head would be.
        solid = { id ->
            createBitmap(300, 400).also {
                val canvas = Canvas(it)
                canvas.drawColor(if (id == "b") Color.RED else Color.BLUE)
                canvas.drawRect(0f, 20f, 300f, 380f, Paint().apply { color = Color.GREEN })
            }
        }
        val photos = advice.photos.map { it.copy(width = 3000, height = 4000) }
        showSeries(UiState(signedIn = true, waiting = listOf(advice.copy(photos = photos)), finished = true))
        save("50-portraits")
        val screen = compose.onRoot().captureToImage().asAndroidBitmap()
        val rows = (0 until screen.height).filter { y -> (0 until screen.width).any { screen[it, y] == Color.RED } }
        assertTrue("both ends", rows.zipWithNext().any { (a, b) -> b - a > 100 })
    }

    @Test
    fun `a few albums at first, one is found by its name, and any year is there`() {
        val albums = List(40) { Album("$it", "Album $it", 1_250, cover = "a") } + Album("n", "Noël chez Mamie", 12)
        val years = mapOf(2026 to 1_200, 2012 to 340, 2009 to 1)
        show(withTrash.copy(albums = albums, years = years, today = LocalDate.of(2026, 12, 1)))
        compose.onNodeWithText("Que trier ?").performScrollTo().performClick()
        compose.onNodeWithText("L’année 2012").assertDoesNotExist()
        compose.onNodeWithText("D’autres années").performScrollTo().performClick()
        compose.onNodeWithText("340 photos", substring = true, useUnmergedTree = true).assertExists()
        save("51-annees")
        compose.onNodeWithText("Noël chez Mamie").assertDoesNotExist()
        compose.onNodeWithText("Voir les 15 autres").assertExists()
        compose.onNodeWithText("Chercher un album").performScrollTo().performTextInput("noël")
        compose.onNodeWithText("Noël chez Mamie").performScrollTo().assertIsDisplayed()
        save("52-albums")
        look()
        compose.onNodeWithText("L’année 2012").performScrollTo().performClick()
        assertEquals(Selection.of(LocalDate.of(2012, 1, 1), LocalDate.of(2012, 12, 31)), done.last())
    }

    @Test
    fun `the options say whose photos these are, and where help is`() {
        show(withTrash.copy(address = "https://photos.exemple.fr"))
        compose.onNodeWithText("Options").performClick()
        compose.onNodeWithText("Mamie, sur photos.exemple.fr").performScrollTo().assertIsDisplayed()
        save("53-options-compte")
        compose.onNodeWithText("Demander de l’aide").performScrollTo().performClick()
        assertEquals("help", done.last())
        look()
        compose.onNodeWithText("Ce site est public", substring = true).assertExists()
        compose.onNodeWithText("Signaler un problème").performScrollTo().performClick()
        assertEquals("report", done.last())
        save("54-options-aide")
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-420dpi", fontScale = 2f)
    fun `no word is cut with the largest text, and what goes on stays on screen`() {
        fun check(
            name: String,
            vararg buttons: String,
        ) {
            save("55-$name")
            nothingCut(name)
            if (shown.trash) compose.onNodeWithText("essai", substring = true).assertDoesNotExist()
            whole(*buttons)
        }
        show(UiState())
        check("debut")
        shown = shown.copy(server = server)
        check("connexion")
        for (ask in Ask.entries) {
            shown = UiState(asking = ask)
            check("permission-${ask.name.lowercase()}", "Continuer", "Pas maintenant")
        }
        shown = withTrash
        check("accueil", "Continuer le tri")
        compose.onNodeWithText("Continuer le tri").performClick()
        check("series")
        compare()
        check("serie", "Garder ce choix")
        // More than the title of a photo is seen of the photos.
        val photo = onScreen(hasContentDescription("Photo 1")).getBoundsInRoot()
        assertTrue("$photo", photo.height > 90.dp)
        onScreen(hasText("Agrandir")).performScrollTo().performClick()
        check("plein-ecran", "Gardée", "Corbeille")
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.runOnIdle { back.onBackPressed() }
        compose.runOnIdle { back.onBackPressed() }
        compose.onNodeWithText("Options").performClick()
        check("options")
    }

    /** What the accessibility checks do not see. */
    private fun nothingCut(where: String) {
        val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), true)
        for (node in texts.fetchSemanticsNodes()) {
            val layouts = ArrayList<TextLayoutResult>()
            if (node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) != true) continue
            val layout = layouts.single()
            // A field scrolls what is typed.
            if (SemanticsProperties.EditableText in node.config) continue
            val lines = layout.multiParagraph
            val text = "$where: ${layout.layoutInput.text}"
            assertTrue(text, lines.height <= layout.size.height + 1.5f)
            assertTrue(text, layout.lineCount > 1 || lines.maxIntrinsicWidth <= layout.size.width + 1.5f)
        }
    }

    /** « Je » is the app when it tells what it does, never what is touched. */
    @Test
    fun `what is touched never says I`() {
        val names =
            R.string::class.java.fields
                .map { it.name }
                .filter { name -> TOUCHED.any { name.startsWith(it) || name.endsWith(it) } && name !in PERSON }
        assertTrue("${names.size}", names.size > 60)
        val context = RuntimeEnvironment.getApplication()
        for (name in names) {
            val text = context.getString(R.string::class.java.getField(name).getInt(null))
            assertTrue(
                "$name: $text",
                !Regex("(?i)(^|[\\s«])(je|j’|me|m’|mon|ma|mes)(?=[\\s’]|\\p{L})\\b").containsMatchIn(text),
            )
        }
    }

    private fun details(photos: List<Photo>) = photos.associate { it.id to detail(Verdict.REMOVED, 0.5) }

    /** A scene of [count] photos, the first one kept. */
    private fun scene(
        count: Int,
        isTall: Boolean = false,
    ): Advice {
        val (width, height) = if (isTall) 3000 to 4000 else 4000 to 3000
        val photos = List(count) { Photo("${'a' + it % 3}$count-$it", "$it.jpg", 0, width, height) }
        return Advice(
            photos,
            photos[0],
            photos.drop(1).mapTo(HashSet()) { it.id },
            Confidence.SURE,
            emptyList(),
            details(photos),
        )
    }

    @Test
    fun `a card has all the photos of its scene, up to fifteen`() {
        val asked = HashSet<String>()
        solid = { id -> createBitmap(40, 30).also { asked += id } }
        showSeries(one())
        for (count in 2..15 step 3) {
            val scene = scene(count, isTall = count % 2 == 0)
            asked.clear()
            shown = shown.copy(waiting = listOf(scene))
            compose.waitForIdle()
            assertEquals(scene.photos.mapTo(HashSet()) { it.id }, asked)
        }
        shown = shown.copy(waiting = listOf(scene(14)))
        compare(14)
        compose.onNodeWithText("Garder ce choix").assertIsDisplayed()
    }

    @Test
    fun `cards of many photos are looked at`() {
        showSeries(UiState(signedIn = true, waiting = listOf(scene(5)), finished = true))
        for ((name, scene) in mapOf(
            "5" to scene(5),
            "9" to scene(9),
            "9-debout" to scene(9, true),
            "18" to scene(18),
        )) {
            shown = shown.copy(waiting = listOf(scene))
            save("50-carte-$name")
        }
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h640dp-420dpi", fontScale = 2f)
    fun `the scenes below are counted, even when none has been seen`() {
        showSeries(UiState(signedIn = true, waiting = series, answered = 30))
        compose.onNodeWithText("10 séries pas encore vues").assertIsDisplayed()
        save("51-rien-vu")
    }

    @Test
    fun `an album is found without its accents, word by word`() {
        assertTrue("Noël chez Mamie".isFoundWith("mamie noel"))
        assertTrue("Noël chez Mamie".isFoundWith(" NOËL "))
        assertTrue("Noël chez Mamie".isFoundWith(""))
        assertEquals(false, "Noël chez Mamie".isFoundWith("noel papi"))
    }

    @Test
    fun `what cannot be done is said`() {
        showSeries(UiState(signedIn = true, waiting = series, answered = 30, albumGone = true, tellsLater = true))
        compose.onNodeWithText("Cet album n’existe plus dans Immich", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Les autres reviendront plus tard.").assertIsDisplayed()
        save("52-album-disparu")
        for (mishap in Mishap.entries) {
            shown = shown.copy(mishap = mishap)
            saveDialog("52-${mishap.name.lowercase()}")
            compose.onNodeWithText("D’accord").performClick()
            look()
            compose.onNodeWithText("D’accord").assertDoesNotExist()
        }
    }

    @Test
    fun `albums that cannot be read say so, and an empty year is not offered`() {
        show(withTrash.copy(albumsLost = true, today = LocalDate.of(2026, 3, 1)))
        compose.onNodeWithText("Que trier", substring = true).performScrollTo().performClick()
        compose
            .onNodeWithText(
                "Je n’arrive pas à lire vos albums",
                substring = true,
            ).performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("L’année 2026").assertExists()
        shown = shown.copy(years = mapOf(2025 to 40))
        compose.onNodeWithText("L’année 2026").assertDoesNotExist()
        compose.onNodeWithText("L’année 2025").assertExists()
        save("53-albums-illisibles")
    }

    @Test
    fun `without the photos of the phone, there is a way out`() {
        show(UiState(signedIn = true, isLocal = true, trash = true))
        compose.onNodeWithText("Continuer").assertIsDisplayed()
        save("54-sans-photos")
        compose.onNodeWithText("Demander de l’aide").performClick()
        compose.onNodeWithText("Passer à Immich").performClick()
        assertEquals(listOf<Any>("help", "link"), done)
        shown = shown.copy(asksImmich = true)
        compose.onNodeWithText("Adresse de vos photos").assertExists()
        // Already without Immich.
        compose.onNodeWithText("Je n’ai pas de serveur Immich").assertDoesNotExist()
    }

    private companion object {
        /** Titles, buttons and options, by the way they are named. */
        val TOUCHED =
            listOf("_title", "_button", "_yes", "_no", "_ok", "_go", "_row", "_back", "_manage", "_renew") +
                listOf("vote_", "viewer_", "options_", "login_", "ask_never", "ask_later", "trash_see", "leftovers_")

        /** They tell what the app does, or are not touched. */
        val PERSON = setOf("wait_title", "wait_next_title", "leftovers_text")
    }
}
