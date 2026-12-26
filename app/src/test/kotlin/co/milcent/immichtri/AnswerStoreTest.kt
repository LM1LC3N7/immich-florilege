package co.milcent.immichtri

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import co.milcent.immichtri.engine.Photo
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
        val session = Session(listOf(answer), setOf("z"))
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
    fun `the days fill the week, and are not sent`() {
        val session =
            Session(listOf(answer.copy(day = 100), answer.copy(photos = listOf("c"), day = 94), answer.copy(day = 93)))
        assertEquals(listOf(1, 0, 0, 0, 0, 0, 2), session.week(100))
        AnswerStore(context).save(session)
        assertEquals(session, AnswerStore(context).load())
        assertTrue("day" !in AnswerStore(context).export(session))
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
