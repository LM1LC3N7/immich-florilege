package co.milcent.florilege

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityViewCheckException
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The checks of [ScreensTest] would be worth nothing if they never saw anything. */
@RunWith(RobolectricTestRunner::class)
class AccessibilityProbeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a button without a name is seen`() {
        compose.setContent { Column(Modifier.padding(80.dp)) { Box(Modifier.size(48.dp).clickable {}) } }
        assertThrows(AccessibilityViewCheckException::class.java) { compose.onRoot().checkAccessibility() }
    }

    @Test
    fun `a pale text is seen`() {
        compose.setContent {
            Box(Modifier.background(Color.White).padding(80.dp)) { Text("Pale", color = Color(0xFFDDDDDD)) }
        }
        assertThrows(AccessibilityViewCheckException::class.java) { compose.onRoot().checkAccessibility() }
    }
}
