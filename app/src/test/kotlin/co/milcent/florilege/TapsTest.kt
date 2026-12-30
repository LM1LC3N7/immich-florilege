package co.milcent.florilege

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Confidence
import co.milcent.florilege.engine.Detail
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Verdict
import co.milcent.florilege.immich.Album
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.FamilyScore
import co.milcent.florilege.immich.Selection
import co.milcent.florilege.immich.Server
import co.milcent.florilege.immich.SharedAlbum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Two taps at the same place do what one does, on each button of each screen that leads to something else. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-w400dp-h860dp-420dpi")
class TapsTest {
    @get:Rule
    val compose = createComposeRule()

    private var shown by mutableStateOf(UiState())
    private var run by mutableIntStateOf(0)
    private val done = ArrayList<String>()

    private val actions =
        Actions(
            findServer = { done += "find" },
            forgetServer = { shown = shown.copy(server = null) },
            signIn = { _, _, _, _ -> done += "sign in" },
            signInWithKey = { _, _, _ -> done += "key" },
            signInWithSso = { _, _ -> done += "sso" },
            accept = { series ->
                done += "OK ${series.size}"
                shown = shown.copy(waiting = shown.waiting.drop(series.size), reward = Reward(1, 9, 0, photo("z"), 9))
            },
            change = { scene, kept ->
                done += "change ${scene.key} $kept"
                shown = shown.copy(changes = shown.changes + (scene.key to kept))
            },
            goBack = {
                done += "undo"
                shown = shown.copy(waiting = listOf(scene("u${done.size}")) + shown.waiting, reward = null)
            },
            renew = {
                done += "renew"
                shown = shown.renewed()
            },
            rewardSeen = { shown = shown.copy(reward = null) },
            prizeSeen = { shown = shown.prizeSeen() },
            retry = { done += "retry" },
            signOut = { done += "sign out" },
            share = { done += "share" },
            askHelp = { done += "help" },
            reportProblem = { done += "report" },
            setAlwaysExplain = {},
            setVisits = {},
            setPrepares = {},
            offerCharge = {},
            meet = {},
            visitorGone = {},
            setSeriesSize = { shown = shown.copy(seriesSize = it) },
            setOrder = { shown = shown.copy(order = it) },
            update = {},
            setCheckUpdates = {},
            searchUpdate = {},
            setTrash = {
                done += "trash $it"
                shown = shown.copy(trash = it)
            },
            forgetTrash = {},
            applyTrial = { done += "apply" },
            tidy = { shown = shown.copy(tidy = tidy(it)) },
            leaveTidy = { shown = shown.copy(tidy = null) },
            keepTidy = {
                done += "keep $it"
                shown = shown.copy(tidy = shown.tidy?.copy(touched = setOf(it)))
            },
            acceptTidy = { page ->
                done += "tidy OK"
                shown = shown.copy(tidy = shown.tidy?.let { it.copy(found = it.found.drop(page.size), last = 12) })
            },
            showMonths = {},
            tidyMonth = {},
            films = Films { null },
            backTidy = {
                done += "tidy undo"
                shown = shown.copy(tidy = shown.tidy?.let { it.copy(found = photos("w${done.size}", 12) + it.found) })
            },
            showRemoved = {},
            recover = { done += "recover $it" },
            select = {
                done += "select ${it?.album?.name ?: it?.from}"
                shown = shown.copy(selection = it, finished = false, waiting = emptyList())
            },
            showAlbums = {},
            setPhone = { shown = shown.copy(phone = shown.phone.copy(on = it)) },
            allowPhone = { shown = shown.copy(asking = Ask.PHOTOS) },
            managePhone = {},
            tellReady = {},
            allow = { done += "allow $it" },
            forgetAsk = { shown = shown.copy(asking = null) },
            usePhone = { done += "phone" },
            linkImmich = { shown = shown.copy(asksImmich = true) },
            forgetImmich = { shown = shown.copy(asksImmich = false) },
            followLeftovers = { shown = shown.copy(leftovers = 0) },
            askPhone = {},
            forgetMishap = { shown = shown.copy(mishap = null) },
            seeMemory = {},
            leaveMemory = {},
            hideMemory = { id, isHidden ->
                done += "hide $id $isHidden"
                shown = shown.copy(memories = shown.memories.copy(hidden = if (isHidden) setOf(id) else emptySet()))
            },
            openInImmich = { done += "open $it" },
            renewKey = { done += "renewKey" },
            showFamily = { done += "showFamily" },
            joinFamily = { done += "joinFamily" },
            leaveFamily = { done += "leaveFamily" },
            stayInFamily = { done += "stayInFamily" },
            albumsOf = { null },
            picture = { _, _ -> null },
        )

    private fun photo(id: String) = Photo(id, "$id.jpg", 0, 4000, 3000)

    private fun photos(
        name: String,
        count: Int,
    ) = List(count) { photo("$name-$it") }

    private val detail = Detail(Verdict.REMOVED, emptyMap(), emptyMap())

    private fun scene(name: String): Advice {
        val photos = photos(name, 3)
        val rest = setOf(photos[1].id, photos[2].id)
        return Advice(photos, photos[0], rest, Confidence.SURE, emptyList(), photos.associate { it.id to detail })
    }

    private fun tidy(clutter: Clutter) = TidyState(clutter, photos("t", 30), finished = true, last = 12)

    private val home =
        UiState(
            signedIn = true,
            userName = "Mamie",
            trash = true,
            trashDays = 30,
            waiting = List(25) { scene("s$it") },
            finished = true,
            answered = 30,
            sorted = 87,
            canGoBack = true,
            hasReminders = true,
            today = LocalDate.of(2026, 8, 1),
            met = mapOf(Visitor.CAT to 2),
            albums = List(20) { Album("$it", "Album $it", 9) },
            years = (2015..2026).associateWith { 40 },
            removed = List(12) { Removed("r$it") },
        )

    private val month =
        MemoryState(
            listOf(2019, 2021, 2024).map {
                photo("m$it").copy(takenAt = LocalDate.of(it, 8, 5).toEpochDay() * 86_400_000L)
            },
        )

    private val score = FamilyScore("1", "Mamie", 87, 9_000_000, 9)

    private fun family(
        family: FamilyState,
        more: () -> Unit = {},
    ) = home.copy(family = family) to {
        tap("Trophées : 0 sur ${Trophy.entries.size}")
        tap("En famille")
        more()
    }

    /** How to get to each screen from the first one. */
    private val screens: Map<String, Pair<UiState, () -> Unit>> =
        mapOf(
            "first" to (UiState() to {}),
            "login" to (UiState(server = Server("https://photos.exemple.fr")) to {}),
            "faces" to (UiState() to { tap("Je n’ai pas de serveur Immich") }),
            "home" to (home to {}),
            "phone" to (home.copy(trashed = 3) to {}),
            "memories" to (home.copy(memories = month) to {}),
            "one memory" to
                (
                    home.copy(memories = month) to {
                        compose.onNodeWithContentDescription("Photo de 2019").performScrollTo().performClick()
                        rest()
                    }
                ),
            "leftovers" to (home.copy(leftovers = 3, phone = PhoneState(on = false)) to {}),
            "series" to (home to { tap("Continuer le tri") }),
            "scene" to
                (
                    home to {
                        tap("Continuer le tri")
                        tapFirstScene()
                    }
                ),
            "last scene" to
                (
                    home.copy(waiting = listOf(scene("s"))) to {
                        tap("Continuer le tri")
                        tapFirstScene()
                    }
                ),
            "viewer" to
                (
                    home to {
                        tap("Continuer le tri")
                        tapFirstScene()
                        compose.onNodeWithContentDescription("Agrandir, Photo 1").performClick()
                        rest()
                    }
                ),
            "prize" to (home.copy(prizes = listOf(Trophy.FIRST)) to {}),
            "challenge" to (home.copy(challengeWon = Challenge(Quest.MONTH, 1), prizes = listOf(Trophy.FIRST)) to {}),
            "reward" to (home.copy(reward = Reward(1, 9, 0, photo("z"), 9)) to { tap("Continuer le tri") }),
            "end" to (home.copy(waiting = emptyList()) to { tap("Continuer le tri") }),
            "album end" to
                (
                    home.copy(waiting = emptyList(), selection = Selection(Album("1", "Bretagne", 9))) to {
                        tap("Continuer le tri")
                    }
                ),
            "selection" to (home to { tap("Que trier ?") }),
            "options" to (home to { tap("Options") }),
            "sign out" to
                (
                    home to {
                        tap("Options")
                        tap("Changer de compte")
                    }
                ),
            "tidy menu" to (home to { tap("Ménage") }),
            "tidy" to
                (
                    home.copy(tidy = tidy(Clutter.BLURRED)) to { tap("Ménage") }
                ),
            "tidy end" to
                (
                    home.copy(tidy = TidyState(Clutter.BLURRED, finished = true, last = 12)) to { tap("Ménage") }
                ),
            "trophies" to (home to { tap("Trophées : 0 sur ${Trophy.entries.size}") }),
            "family" to (family(FamilyState(albums = listOf(SharedAlbum("1", "Famille", 3))))),
            "family scores" to
                (
                    home.copy(family = FamilyState(isOn = true, album = "Famille", me = "1", scores = listOf(score))) to
                        {
                            tap("Trophées : 0 sur ${Trophy.entries.size}")
                            tap("Album « Famille »")
                        }
                ),
            "family news" to
                (
                    home.copy(
                        family =
                            FamilyState(
                                isOn = true,
                                album = "Famille",
                                isNew = true,
                                me = "1",
                                scores = listOf(score),
                            ),
                    ) to
                        {}
                ),
            "family question" to
                family(FamilyState(albums = listOf(SharedAlbum("1", "Famille", 3))), more = { tap("Famille") }),
            "removed" to (home to { tap("Corbeille") }),
            "first wait" to
                (home.copy(waiting = emptyList(), finished = false, goesOn = true) to { tap("Continuer le tri") }),
            "permission" to (home.copy(asking = Ask.PHOTOS) to {}),
            "no photos" to (home.copy(isLocal = true) to {}),
        )

    private fun rest() = compose.mainClock.advanceTimeBy(LOOK + 200)

    private fun tap(text: String) {
        val node = compose.onNodeWithText(text)
        if (compose
                .onAllNodes(
                    hasScrollAction() and hasAnyDescendant(hasText(text)),
                ).fetchSemanticsNodes()
                .isNotEmpty()
        ) {
            node.performScrollTo()
        }
        node.performClick()
        rest()
    }

    private fun tapFirstScene() {
        val button = hasText("Comparer les 3 photos")
        val list =
            compose.onNode(
                hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange),
            )
        // By hand: performScrollTo does not move a card that holds photos to slide.
        val place = compose.onAllNodes(button)[0].fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }
        val hidden = place - list.fetchSemanticsNode().boundsInRoot.bottom
        if (hidden > 0) list.performSemanticsAction(SemanticsActions.ScrollBy) { assertTrue(it(0f, hidden)) }
        compose.onAllNodes(button)[0].performClick()
        rest()
    }

    private fun open(name: String) {
        val (state, way) = screens.getValue(name)
        compose.runOnIdle {
            shown = state
            run++
        }
        rest()
        way()
        compose.waitForIdle()
        done.clear()
    }

    /** The window on top: a dialog, when there is one. */
    private fun top(): SemanticsNodeInteraction {
        val roots = compose.onAllNodes(isRoot())
        return roots[roots.fetchSemanticsNodes().lastIndex]
    }

    private fun words(): List<String> {
        val nodes = compose.onAllNodes(SemanticsMatcher("any") { true }, true)
        return nodes.fetchSemanticsNodes().flatMap { node ->
            node.config
                .getOrNull(SemanticsProperties.Text)
                .orEmpty()
                .map { it.text } +
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                listOfNotNull(node.config.getOrNull(SemanticsProperties.Selected)?.toString())
        }
    }

    /** The middle of everything that can be tapped in the window on top, and that is not a switch. */
    private fun targets(): List<Pair<String, Offset>> {
        val root = top().fetchSemanticsNode()
        val screen = root.boundsInRoot
        val buttons = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        return buttons
            .filter { it.root == root.root && SemanticsProperties.ToggleableState !in it.config }
            .filter { SemanticsActions.SetText !in it.config }
            .map {
                val text = it.config.getOrNull(SemanticsProperties.Text)?.joinToString { word -> word.text }
                val name = text ?: it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                "$name" to it.boundsInRoot.center
            }.filter { (_, place) -> screen.contains(place) }
    }

    /** What is on screen and what was done, at the same time after the first tap; null when it changed nothing. */
    private fun tapped(
        name: String,
        place: Offset,
        wait: Long,
        isTwice: Boolean,
    ): Pair<List<String>, List<String>>? {
        open(name)
        val before = words()
        // To the millisecond: by itself the clock runs until the animations end.
        compose.mainClock.autoAdvance = false
        top().performTouchInput { click(place) }
        pass(wait)
        if (isTwice) top().performTouchInput { click(place) }
        pass(1_000)
        val after = words() to done.toList()
        compose.mainClock.autoAdvance = true
        return after.takeIf { it.first != before }
    }

    private fun pass(time: Long) {
        // A state changed by a tap is only seen once it is announced.
        repeat((time / 100).toInt()) {
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(100)
        }
    }

    private fun twice(names: List<String>) {
        compose.setContent { TriTheme { key(run) { TriApp(shown, actions) } } }
        val wrong = ArrayList<String>()
        var tried = 0
        for (name in names) {
            open(name)
            for ((button, place) in targets()) {
                if (button in AGAIN) continue
                for (wait in listOf(300L, 700L)) {
                    val once = tapped(name, place, wait, isTwice = false) ?: break
                    tried++
                    val twice = tapped(name, place, wait, isTwice = true)
                    if (twice != once) wrong += "$name, $button, $wait ms: ${twice?.second}, not ${once.second}"
                }
            }
        }
        assertEquals("", wrong.joinToString("\n"))
        assertTrue("$tried", tried >= names.size)
    }

    @Test
    fun `starting, twice`() = twice(listOf("first", "login", "faces", "permission", "no photos"))

    @Test
    fun `home, twice`() = twice(listOf("home", "phone", "leftovers", "memories", "one memory"))

    @Test
    fun `sorting, twice`() = twice(listOf("series", "scene", "last scene", "viewer"))

    @Test
    fun `the end, twice`() = twice(listOf("reward", "prize", "challenge", "end", "album end", "selection"))

    @Test
    fun `the rest, twice`() = twice(listOf("options", "sign out", "tidy menu", "tidy", "tidy end", "removed"))

    @Test
    fun `the family, twice`() = twice(listOf("trophies", "family", "family news", "family question", "family scores"))

    @Test
    @Config(qualifiers = "fr-w860dp-h400dp-land-420dpi")
    fun `sorting on its side, twice`() = twice(listOf("series", "scene", "last scene", "viewer", "one memory"))

    @Test
    fun `elsewhere, or where nothing has changed, a tap counts at once`() {
        val taps = Taps()
        assertTrue(taps.accepts(Offset.Zero, 0, 100f))
        assertTrue("nothing has changed", taps.accepts(Offset.Zero, 200, 100f))
        taps.changed()
        assertTrue("elsewhere", taps.accepts(Offset(150f, 0f), 400, 100f))
        taps.changed()
        assertEquals(false, taps.accepts(Offset(150f, 0f), 700, 100f))
        assertTrue("not held back for ever", taps.accepts(Offset(150f, 0f), 1_500, 100f))
    }

    private companion object {
        /** Made to be tapped again at once. */
        val AGAIN =
            setOf("Série précédente", "Série suivante", "Photo précédente", "Photo suivante", "Voir")
    }
}
