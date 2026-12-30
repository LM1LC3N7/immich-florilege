@file:Suppress("ktlint:standard:package-name")

package android.animation

object ValueAnimator {
    /** The person may have asked the phone for less movement. */
    fun areAnimatorsEnabled(): Boolean = !isStill()
}

private fun isStill(): Boolean = js("matchMedia('(prefers-reduced-motion: reduce)').matches")
