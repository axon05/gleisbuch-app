package io.github.axon05.gleisbuch.app

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.axon05.gleisbuch.app.ui.social.ReportDialog
import io.github.axon05.gleisbuch.app.ui.theme.GleisbuchTheme
import io.github.axon05.gleisbuch.app.ui.theme.Nachtgleis
import io.github.axon05.gleisbuch.shared.ReportReason
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Bausteine der Oberfläche auf einem echten Gerät, ohne Server. */
@RunWith(AndroidJUnit4::class)
class ComponentTest {

    @get:Rule val compose = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun reportNeedsAReason() {
        var sent: ReportReason? = null
        compose.setContent {
            GleisbuchTheme(Nachtgleis) { ReportDialog(onDismiss = {}, onSend = { reason, _ -> sent = reason }) }
        }
        val send = context.getString(R.string.report_send)
        compose.onNodeWithText(send).assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.report_spam)).performClick()
        compose.onNodeWithText(send).assertIsEnabled().performClick()
        assertEquals(ReportReason.SPAM, sent)
    }
}
