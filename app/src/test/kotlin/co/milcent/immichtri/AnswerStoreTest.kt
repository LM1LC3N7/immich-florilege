package co.milcent.immichtri

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import co.milcent.immichtri.engine.Photo
import co.milcent.immichtri.immich.Clutter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** The answers are hours of work of the person: they must survive everything. */
@RunWith(RobolectricTestRunner::class)
class AnswerStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val file = File(context.filesDir, "answers.json")
    private val answer =
        SavedAnswer("LIKELY", listOf("a", "b"), listOf("b"), "a", listOf("SHARPER"), kept = emptyList(), opened = true)

    @Test
    fun `the answers come back, even when none was kept`() {
        val session = Session(listOf(answer), setOf("z"), AnswerStore.RULES)
        AnswerStore(context).save(session)
        assertEquals(session, AnswerStore(context).load())
        assertEquals(setOf("a", "b"), AnswerStore(context).load().answered)
    }

    @Test
    fun `the answers of the first version are still read`() {
        file.writeText(
            """{"answers":[{"confidence":"UNSURE","photos":["a","b"],"advisedRemoval":[],"best":"a",""" +
                """"reasons":[],"kept":["a"],"unknown":1}]}""",
        )
        val old = AnswerStore(context).load().answers.single()
        assertEquals(null, old.proposed)
        assertEquals(setOf("a"), old.toAnswer().kept)
    }

    @Test
    fun `an answer taken back while it was sent, then given again, is sent again`() {
        val real = answer.copy(real = true, kept = listOf("a"))
        val sending = Session(listOf(real), rules = AnswerStore.RULES)
        assertEquals(0, sending.applied(real, 1).pending)
        val back = sending.without(listOf(setOf("a", "b")))
        assertEquals(listOf(Undone(setOf("a"), setOf("b"))), back.undone)
        val again = back.copy(answers = listOf(real)).applied(real, 1)
        assertEquals(2, again.pending)
        assertEquals(0, again.copy(undone = emptyList()).applied(real, 1).pending)
        AnswerStore(context).save(again)
        assertEquals(again, AnswerStore(context).load())
    }

    @Test
    fun `a photo taken back from the trash counts as kept`() {
        val real = answer.copy(real = true, applied = true, trashed = 2, kept = emptyList(), spareBytes = 100)
        val session = Session(listOf(answer, real), rules = AnswerStore.RULES)
        assertEquals(listOf("a", "b"), session.lastTrashed(30))
        assertEquals(0, session.tagged)
        val back = session.recovered("a")
        assertEquals(1, back.trashed)
        assertEquals(1, back.tagged)
        assertEquals(50L, back.answers.last().spareBytes)
        assertEquals(listOf("b"), back.lastTrashed(30))
        assertEquals("once is enough", back, back.recovered("a"))
        assertEquals("only what was done", answer, back.answers.first())
    }

    @Test
    fun `the cleaning counts as sorted, and says nothing of the engine`() {
        val photo = Photo("p", "p.png", 0, 10, 10, fileSize = 7)
        val gone = SavedAnswer(photo, isKept = false, Clutter.SCREENSHOTS, day = 5)
        val session = Session(listOf(gone, SavedAnswer(photo.copy(id = "q"), true, Clutter.BLURRED, 5)))
        assertEquals(setOf("p", "q"), session.answered)
        assertEquals(7L, session.spareBytes)
        assertEquals(2, session.pending)
        assertEquals(0, session.agreed)
        assertEquals(0, session.aside)
        assertTrue(session.scenes.isEmpty())
        AnswerStore(context).save(session)
        assertEquals(session.answers, AnswerStore(context).load().answers)
    }

    @Test
    fun `an answer of the trial leaves nothing to undo`() {
        assertEquals(Session(), Session(listOf(answer)).without(listOf(answer.photos.toSet())))
        assertEquals(2, Session(listOf(answer)).aside)
    }

    @Test
    fun `the days fill the week`() {
        val session =
            Session(
                listOf(answer.copy(day = 100), answer.copy(photos = listOf("c"), day = 94), answer.copy(day = 93)),
                rules = 2,
            )
        assertEquals(listOf(1, 0, 0, 0, 0, 0, 2), session.week(100))
        AnswerStore(context).save(session)
        assertEquals(session, AnswerStore(context).load())
    }

    @Test
    fun `days in a row, and the trophies they bring`() {
        fun session(vararg days: Long) = Session(days.map { answer.copy(day = it, spareBytes = 40_000_000) })
        assertEquals("today is not over", 3, session(97, 98, 99).run(100))
        assertEquals(1, session(97, 98, 100).run(100))
        assertEquals(0, session(97).run(100))
        assertEquals(3, session(1, 2, 3, 9).longestRun)
        assertEquals(setOf(Trophy.FIRST), Trophy.of(session(1, 2)))
        assertEquals(setOf(Trophy.FIRST, Trophy.LIGHT, Trophy.THREE_DAYS), Trophy.of(session(1, 2, 3)))
        assertTrue(Trophy.of(Session()).isEmpty())
    }

    @Test
    fun `new rules look again at the photos without a scene, and keep the answers`() {
        AnswerStore(context).save(Session(listOf(answer), setOf("z"), rules = 1))
        assertEquals(Session(listOf(answer), rules = AnswerStore.RULES), AnswerStore(context).load())
    }

    @Test
    fun `the size of the spare photos comes with the library, once`() {
        val library = listOf(Photo("a", "", 0, 1, 1, fileSize = 5), Photo("b", "", 0, 1, 1, fileSize = 7))
        val sized = Session(listOf(answer.copy(kept = listOf("a")), answer.copy(spareBytes = 1))).sized(library)
        assertEquals(listOf(7L, 1L), sized.answers.map { it.spareBytes })
        assertSame(sized, sized.sized(library))
    }

    @Test
    fun `a choice left as proposed is an agreement`() {
        val same = answer.copy(proposed = listOf("a"), kept = listOf("a"))
        assertEquals(1, Session(listOf(same, answer)).agreed)
    }

    @Test
    fun `a write cut short leaves the previous answers`() {
        AnswerStore(context).save(Session(listOf(answer)))
        File(context.filesDir, "answers.json.new").writeText("{\"answers\":[{")
        assertEquals(listOf(answer), AnswerStore(context).load().answers)
    }

    @Test
    fun `a damaged file is put aside, not overwritten`() {
        file.writeText("{\"answers\":[{\"confidence\"")
        assertTrue(AnswerStore(context).load().answers.isEmpty())
        AnswerStore(context).save(Session())
        assertTrue(File(context.filesDir, "answers.damaged.json").readText().startsWith("{\"answers\":[{"))
    }
}
