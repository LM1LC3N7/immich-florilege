package co.milcent.florilege

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Clutter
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
    fun `the cleaning of an older version is read again, and so is one that nobody knows`() {
        val photo = Photo("p", "p.jpg", 0, 10, 10, fileSize = 7)
        for (name in listOf("SCREENSHOTS", "RECEIPTS", "BLURRED", "REMINDERS", "OF_ANOTHER_DAY")) {
            val saved = SavedAnswer(photo, isKept = false, Clutter.REMINDERS, day = 5).copy(clutter = name)
            AnswerStore(context).save(Session(listOf(saved)))
            val session = AnswerStore(context).load()
            assertEquals(name, 1, session.cleaned)
            assertTrue(session.scenes.isEmpty())
        }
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
                rules = AnswerStore.RULES,
            )
        assertEquals(listOf(1, 0, 0, 0, 0, 0, 2), session.week(100))
        AnswerStore(context).save(session)
        assertEquals(session, AnswerStore(context).load())
    }

    @Test
    fun `what was sorted elsewhere counts, but was not answered here`() {
        val elsewhere = Past().plus(listOf(answer.copy(day = 99, spareBytes = 40_000_000)))
        val session = Session(listOf(answer.copy(day = 100, spareBytes = 10_000_000)), elsewhere = elsewhere)
        assertEquals(2 * answer.photos.size, session.sorted)
        assertEquals(50_000_000, session.spareBytes)
        assertEquals(1, session.count)
        assertEquals(listOf(0, 0, 0, 0, 0, elsewhere.days[99], elsewhere.days[99]), session.week(100))
        assertEquals("days in a row over two phones", 2, session.run(100))
        // This phone only tells what it did itself, and only once it is done.
        assertEquals(Past(), session.done)
        assertEquals(1, session.copy(answers = session.answers.map { it.copy(applied = true) }).done.scenes)
        AnswerStore(context).save(session)
        assertEquals(elsewhere, AnswerStore(context).load().elsewhere)
    }

    @Test
    fun `days in a row, and the trophies they bring`() {
        fun session(vararg days: Long) = Session(days.map { answer.copy(day = it, spareBytes = 40_000_000) })
        assertEquals("today is not over", 3, session(97, 98, 99).run(100))
        assertEquals(1, session(97, 98, 100).run(100))
        assertEquals(0, session(97).run(100))
        assertEquals(3, session(1, 2, 3, 9).longestRun)
        assertEquals(setOf(Trophy.FIRST), Trophy.of(session(1, 2)))
        assertEquals(setOf(Trophy.FIRST, Trophy.LIGHT, Trophy.THREE_DAYS), Trophy.of(session(4, 5, 6)))
        // Day 2 of 1970 was a Saturday.
        assertEquals(
            setOf(
                Trophy.FIRST,
                Trophy.WEEKEND,
                Trophy.BACK,
            ),
            Trophy.of(
                session(2, 3, 30).copy(
                    answers =
                        session(2, 3, 30).answers.map {
                            it.copy(spareBytes = 0)
                        },
                ),
            ),
        )
        assertEquals(0.5f, Trophy.GIGABYTE.progress(Session(listOf(answer.copy(spareBytes = 500_000_000)))))
        assertTrue(Trophy.of(Session()).isEmpty())
    }

    @Test
    fun `videos have trophies of their own, over all the phones`() {
        val copy =
            answer.copy(
                photos = listOf("best", "copy"),
                kept = listOf("best"),
                clutter = Clutter.VIDEO_COPIES.name,
                spareBytes = 100_000_000,
            )
        val short = copy.copy(photos = listOf("short"), kept = emptyList(), clutter = Clutter.VIDEO_SHORT.name)
        val photo = copy.copy(clutter = Clutter.BLURRED.name)
        val session = Session(listOf(copy, copy, short, photo, answer))
        assertEquals(5, session.films)
        assertEquals(2, session.filmCopies)
        assertEquals(300_000_000L, session.filmBytes)
        assertEquals(session.films, Session(past = Past() + session.answers).films)
        assertEquals(0.5f, Trophy.FILMS.progress(session))
        assertTrue(Trophy.FILMS in Trophy.of(session.copy(elsewhere = Past(films = 5))))
        assertEquals(0.2f, Trophy.FILM_COPIES.progress(session))
        assertEquals(0.3f, Trophy.FILM_GIGABYTE.progress(session))
    }

    @Test
    fun `of the copies of a photo, only those that go are dealt with`() {
        val copy =
            answer.copy(
                photos = listOf("best", "copy"),
                kept = listOf("best"),
                clutter = "PHOTO_COPIES",
            )
        val session = Session(listOf(copy.copy(real = true)))
        assertEquals(setOf("copy"), session.answered)
        assertEquals(1, session.sorted)
        assertEquals("among the scenes", 0, session.cleaned)
        assertEquals("kept by its sorting only", 0, session.applied(session.answers.single(), trashed = 1).tagged)
        val undone = session.without(listOf(setOf("best", "copy"))).undone.single()
        assertEquals(Undone(setOf("best"), setOf("copy"), sorts = false), undone)
        assertEquals("both were kept", 0, Session(listOf(copy.copy(kept = copy.photos))).sorted)
    }

    @Test
    fun `after years, the file stays small and the figures stay true`() {
        val archived = ArrayList<String>()
        var session = Session(rules = AnswerStore.RULES)
        var plain = Session()
        repeat(1_500) { n ->
            val real =
                answer.copy(
                    photos = listOf("a$n", "b$n"),
                    kept = listOf("a$n"),
                    proposed = listOf(if (n % 2 == 0) "a$n" else "b$n"),
                    day = n / 100L,
                    spareBytes = 10,
                    real = n != 3,
                    applied = n != 3 && n != 7,
                    trashed = if (n != 3 && n != 7) 1 else 0,
                    years = setOf(2000 + n % 12),
                )
            session = session.with(listOf(real), archived::addAll)
            plain = plain.copy(answers = plain.answers + real)
        }
        assertTrue("${session.answers.size}", session.answers.size in 1_000..1_202)
        assertEquals(1_500, session.answers.size + archived.size / 2)
        assertTrue("still to do, or only a trial", listOf("a3", "a7").all { it in session.answered && it !in archived })

        fun Session.figures() =
            listOf(
                sorted,
                spare,
                spareBytes,
                trashed,
                tagged,
                count,
                agreed,
                pending,
                aside,
                longestRun,
                bestDay,
                week(14),
            ) +
                listOf(years, days, Trophy.of(this))
        assertEquals(plain.figures(), session.figures())
        AnswerStore(context).save(session)
        assertEquals(session, AnswerStore(context).load())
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
