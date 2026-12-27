package io.github.vipemee.frogtick

import android.content.DialogInterface
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.github.vipemee.frogtick.core.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import androidx.appcompat.app.AlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class ReceiveTest : PhoneTest() {

    private fun share(text: String, subject: String = "Cake"): ReceiveActivity {
        val intent = Intent(app, ReceiveActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, subject)
        val screen = Robolectric.buildActivity(ReceiveActivity::class.java, intent).setup().get()
        idle()
        return screen
    }


    private fun dialog() = ShadowDialog.getLatestDialog() as AlertDialog

    private fun pick(index: Int) {
        shadowOf(dialog().listView).performItemClick(index)
        idle()
    }

    private fun entries(list: String) = app.state.book.visible(Kind.LIST).single { it.name.value == list }.active().associate { it.name.value to it.quantity.value }

    @Test fun sharedLinesGoToANewListThenAreMergedIntoIt() {
        val screen = share("- 200 g de farine\n- 3 oeufs")
        pick(0)
        dialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(mapOf("farine" to "200 g", "oeufs" to "3"), entries("Cake"))
        assertTrue(screen.isFinishing)

        share("- 100 g de farine\n- sel")
        pick(1)
        assertEquals(mapOf("farine" to "300 g", "oeufs" to "3", "sel" to ""), entries("Cake"))
    }

    @Test fun nothingChangesWithoutAChoice() {
        val screen = share("- sel")
        dialog().getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()
        assertTrue(screen.isFinishing)
        assertTrue(app.state.book.visible(Kind.LIST).isEmpty())
        assertTrue(share("   ").isFinishing)
    }
}
