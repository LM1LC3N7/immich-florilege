package co.milcent.immichtri

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which key may follow which. That the keys are real is for Android to check. */
class ApkInstallerTest {
    private fun follows(
        own: String,
        vararg history: String,
    ) = ApkInstaller.follows(setOf(history.last()), history.toSet(), setOf(own))

    @Test
    fun `the same key, or one that it has named`() {
        assertTrue(follows("a", "a"))
        assertTrue(follows("a", "a", "b"))
        assertTrue("a version was missed", follows("a", "a", "b", "c"))
        assertTrue(follows("b", "a", "b", "c"))
    }

    @Test
    fun `not a key of somebody else`() {
        assertFalse(follows("a", "x"))
        assertFalse(follows("a", "x", "y"))
        assertFalse("unsigned", ApkInstaller.follows(emptySet(), emptySet(), setOf("a")))
        assertFalse("nothing to compare with", ApkInstaller.follows(emptySet(), emptySet(), emptySet()))
    }

    @Test
    fun `once changed, the old key is worth nothing`() {
        assertFalse(follows("b", "a"))
        assertFalse("nor what a thief names with it", follows("b", "a", "x"))
    }

    @Test
    fun `several keys at once cannot be followed by one`() {
        assertFalse(ApkInstaller.follows(setOf("a"), setOf("a"), setOf("a", "b")))
        assertFalse(ApkInstaller.follows(setOf("a", "x"), emptySet(), setOf("a")))
        assertTrue(ApkInstaller.follows(setOf("a", "b"), emptySet(), setOf("a", "b")))
    }
}
