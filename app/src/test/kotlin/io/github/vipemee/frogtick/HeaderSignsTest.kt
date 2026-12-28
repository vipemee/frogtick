package io.github.vipemee.frogtick

import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The account and group signs of the main screen, sized as in HopMap (values in dp). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class, qualifiers = "w360dp-h720dp-xhdpi")
class HeaderSignsTest : PhoneTest() {
    @Test fun thePillAndItsSignsHaveHopMapsSizes() {
        val window = open<MainActivity>().window.decorView
        idle()
        val account = all(window, ImageView::class.java).single { it.contentDescription == app.getString(R.string.status_account_off) }
        val pill = account.parent as ViewGroup
        val density = app.resources.displayMetrics.density
        fun dp(px: Int) = px / density
        fun box(v: View) = listOf(dp(v.width), dp(v.height))
        fun padding(v: View) = listOf(dp(v.paddingLeft), dp(v.paddingTop), dp(v.paddingRight), dp(v.paddingBottom))
        fun margins(v: View) = v.background.let { d -> android.graphics.Rect().also { d.getPadding(it) } }
            .let { listOf(dp(it.left), dp(it.top), dp(it.right), dp(it.bottom)) }

        assertEquals(2, pill.childCount)
        assertEquals(listOf(88f, 42f), box(pill))
        assertEquals(listOf(0f, 4f, 0f, 4f), margins(pill)) // 34 dp drawn, 4 dp under the title bar
        assertEquals(0, (pill.parent as View).top - (pill.parent as ViewGroup).let { (it.parent as ViewGroup).getChildAt(0).bottom })
        for (i in 0 until 2) {
            val sign = pill.getChildAt(i)
            assertEquals(listOf(34f, 42f), box(sign))
            assertEquals(listOf(6f, 10f, 6f, 10f), margins(sign)) // a dot of 22 dp
            assertEquals(listOf(9f, 13f, 9f, 13f), padding(sign)) // a glyph of 16 dp
            assertEquals(10f + 34f * i, dp(sign.left), 0f)
            assertEquals(0, sign.top)
        }
    }
}
