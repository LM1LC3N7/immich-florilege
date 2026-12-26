package co.milcent.immichtri

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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
