package co.milcent.florilege

import androidx.compose.ui.test.SemanticsNodeInteraction
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker
import com.github.takahirom.roborazzi.checkRoboAccessibility

/**
 * Names read out and contrast, by Google's own checks. Those of Compose
 * (enableAccessibilityChecks) turn themselves off under Robolectric and always pass.
 */
@OptIn(ExperimentalRoborazziApi::class)
internal fun SemanticsNodeInteraction.checkAccessibility() =
    checkRoboAccessibility(
        RoborazziATFAccessibilityCheckOptions(failureLevel = RoborazziATFAccessibilityChecker.CheckLevel.Warning),
    )
