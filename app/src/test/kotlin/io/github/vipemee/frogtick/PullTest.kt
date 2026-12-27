package io.github.vipemee.frogtick

import android.app.Activity
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import io.github.vipemee.frogtick.core.Kind
import io.github.vipemee.pond.Cloud
import io.github.vipemee.pond.LoginFlow
import io.github.vipemee.pond.ui.GroupsActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.io.IOException
import java.time.Duration
import java.util.TreeMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

/** One account's files. Requests wait while [gate] is closed, and fail while [offline]. */
private class SlowCloud : Cloud {
    val files = TreeMap<String, ByteArray>()
    val requests = AtomicInteger()
    val searches = AtomicInteger()
    @Volatile var gate = CountDownLatch(0)
    @Volatile var offline = false

    private fun request() {
        requests.incrementAndGet()
        gate.await()
        if (offline) throw IOException("offline")
    }

    override fun list(path: String): List<Cloud.Entry> {
        request()
        return synchronized(files) { files.keys.filter { it.startsWith("$path/") }.map { it.removePrefix("$path/").substringBefore('/') } }
            .distinct().map { Cloud.Entry(it, "1", "$path/$it" !in files) }
    }
    override fun get(path: String): ByteArray {
        request()
        return files[path] ?: throw Cloud.NotFound(path)
    }
    override fun put(path: String, data: ByteArray) {
        request()
        synchronized(files) { files[path] = data }
    }
    override fun putIf(path: String, data: ByteArray, tag: String?): String {
        put(path, data)
        return "1"
    }
    override fun checkOwn(path: String) = request()
    override fun mkdir(path: String) = request()
    override fun delete(path: String) = request()
    override fun resolve(typed: String): String? = null
    override fun share(path: String, account: String, note: String) = 1L
    override fun unshare(shareId: Long) = request()
    override fun received(): List<Cloud.Received> {
        request()
        searches.incrementAndGet()
        return emptyList()
    }
}

/** Pulling down, with real touches, on every screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class PullTest {
    private val app: TestApp get() = ApplicationProvider.getApplicationContext()
    private val cloud = SlowCloud()

    @After fun open() = cloud.gate.countDown()

    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (true) {
            idle()
            if (condition()) return
            assertTrue("still waiting: $what; last said: ${ShadowToast.getTextOfLatestToast()}", System.currentTimeMillis() < end)
            Thread.sleep(5)
        }
    }

    private fun signIn(withGroup: Boolean = true): String {
        app.cloud = cloud
        app.state.pond.signedIn(LoginFlow.Account("https://127.0.0.1:1", "alice", "secret"))
        if (!withGroup) return ""
        var made = false
        app.state.pond.run({ create("Family") }) { made = it.isSuccess }
        waitFor("group") { made }
        return app.state.pond.views.single().id
    }

    private fun <T : View> all(root: View, type: Class<T>): List<T> =
        (if (type.isInstance(root)) listOf(type.cast(root)!!) else emptyList()) +
            if (root is ViewGroup) (0 until root.childCount).flatMap { all(root.getChildAt(it), type) } else emptyList()

    private val Activity.root: View get() = window.decorView
    private val Activity.puller get() = all(root, SwipeRefreshLayout::class.java).single()
    private val Activity.scroll get() = puller.getChildAt(0).let { all(puller, ScrollView::class.java).single() }
    private fun Activity.shows(text: String) = all(root, TextView::class.java).any { it.text.toString() == text }

    private inline fun <reified T : Activity> start(intent: Intent = Intent(app, T::class.java)): ActivityController<T> =
        Robolectric.buildActivity(T::class.java, intent).setup().also { idle() }

    private fun list(vararg names: String, kind: Kind = Kind.LIST): String {
        val id = app.state.book.create(kind, "Week", "shopping").id
        names.forEach { app.state.book.add(id, it) }
        return id
    }
    private fun openDoc(id: String) = start<DocActivity>(Intent(app, DocActivity::class.java).putExtra("doc", id))

    /** A finger going down the middle of the content by [dy] pixels. */
    private fun drag(screen: Activity, dy: Int, from: Int = 20) {
        val place = IntArray(2).also { screen.puller.getLocationInWindow(it) }
        val x = place[0] + screen.puller.width / 2f
        val y = place[1] + from.toFloat()
        val start = SystemClock.uptimeMillis()
        fun touch(action: Int, at: Float, t: Long) =
            MotionEvent.obtain(start, start + t, action, x, at, 0).let { screen.root.dispatchTouchEvent(it); it.recycle() }
        touch(MotionEvent.ACTION_DOWN, y, 0)
        for (i in 1..10) touch(MotionEvent.ACTION_MOVE, y + dy * i / 10f, i * 20L)
        touch(MotionEvent.ACTION_UP, y + dy, 220)
    }

    /** Pulls, and lets the circle settle: only then does Android tell the app. */
    private fun pull(screen: Activity) {
        drag(screen, 300)
        settle(screen)
    }

    /** The circle's animation ends with the last drawn frame, and the simulated Android draws none. */
    private fun settle(screen: Activity) {
        idle(500)
        val circle = all(screen.puller, ImageView::class.java).first { it.parent === screen.puller }
        View::class.java.getDeclaredMethod("onAnimationEnd").apply { isAccessible = true }.invoke(circle)
        idle()
    }

    private fun checkScreen(screen: Activity) {
        waitFor("quiet") { var quiet = false; app.state.pond.sync { quiet = true }; waitFor("round") { quiet }; quiet }
        val name = screen.javaClass.simpleName
        // Success.
        cloud.gate = CountDownLatch(1)
        val before = cloud.requests.get()
        pull(screen)
        assertTrue("$name: turning", screen.puller.isRefreshing)
        waitFor("$name: request") { cloud.requests.get() > before }
        assertTrue("$name: until the end", screen.puller.isRefreshing)
        ShadowToast.reset()
        cloud.gate.countDown()
        waitFor("$name: stopped") { !screen.puller.isRefreshing }
        assertEquals(name, null, ShadowToast.getTextOfLatestToast())
        // Failure.
        cloud.offline = true
        pull(screen)
        waitFor("$name: stopped after a failure") { !screen.puller.isRefreshing }
        assertTrue(name, ShadowToast.showedToast("Sync failed: offline"))
        cloud.offline = false
    }

    @Test fun listsTemplatesAndItems() {
        signIn()
        val screen = start<MainActivity>().get()
        checkScreen(screen)
        val nav = all(screen.root, BottomNavigationView::class.java).single()
        for (tab in listOf(1, 2)) {
            nav.selectedItemId = nav.menu.getItem(tab).itemId
            idle()
            checkScreen(screen)
        }
    }

    @Test fun anOpenListAndTemplate() {
        val group = signIn()
        val shared = app.state.book.share(list("Milk"), group)
        checkScreen(openDoc(shared).get())
        checkScreen(openDoc(list("Milk", kind = Kind.TEMPLATE)).get())
        checkScreen(openDoc(list()).get()) // empty
    }

    @Test fun trashAndSettings() {
        signIn()
        checkScreen(start<TrashActivity>().get())
        checkScreen(start<SettingsActivity>().get())
    }

    @Test fun groupsAlsoLooksForInvitations() {
        signIn(withGroup = false)
        val screen = start<GroupsActivity>().get()
        waitFor("first look") { screen.shows("No invitation received.") }
        val before = cloud.searches.get()
        ShadowToast.reset()
        cloud.gate = CountDownLatch(1)
        pull(screen)
        assertTrue(screen.puller.isRefreshing)
        cloud.gate.countDown()
        waitFor("stopped") { !screen.puller.isRefreshing }
        assertEquals(before + 1, cloud.searches.get())
        assertEquals(null, ShadowToast.getTextOfLatestToast())
        assertTrue(screen.shows("Sync now"))

        signIn()
        idle()
        checkScreen(screen)
    }

    @Test fun signedOutItSaysWhyAndWithoutAGroupItSavesTheLists() {
        app.cloud = cloud
        val screens = listOf(start<MainActivity>().get(), start<GroupsActivity>().get(), start<TrashActivity>().get(), start<SettingsActivity>().get())
        for (screen in screens) {
            ShadowToast.reset()
            pull(screen)
            assertFalse(screen.puller.isRefreshing)
            assertEquals("Nothing to update: you are not signed in to Murena.", ShadowToast.getTextOfLatestToast())
        }
        assertEquals(0, cloud.requests.get())
        signIn(withGroup = false)
        ShadowToast.reset()
        pull(screens[0])
        waitFor("stopped") { !screens[0].puller.isRefreshing }
        assertEquals(null, ShadowToast.getTextOfLatestToast())
        assertEquals(setOf("FrogTick/backup/frogtick-backup.json"), cloud.files.keys)
    }

    @Test fun signingOutOrLeavingTheScreenStopsTheCircle() {
        signIn()
        val controller = start<MainActivity>()
        val screen = controller.get()
        cloud.gate = CountDownLatch(1)
        pull(screen)
        assertTrue(screen.puller.isRefreshing)
        controller.pause().stop()
        assertFalse(screen.puller.isRefreshing)
        ShadowToast.reset()
        cloud.offline = true
        cloud.gate.countDown()
        var ended = false
        app.state.pond.sync { ended = true }
        waitFor("rounds") { ended }
        assertEquals("nothing said on another screen", null, ShadowToast.getTextOfLatestToast())
        cloud.offline = false

        controller.start().resume()
        idle()
        cloud.gate = CountDownLatch(1)
        pull(screen)
        app.state.pond.signOut()
        cloud.gate.countDown()
        waitFor("stopped") { !screen.puller.isRefreshing }
    }

    @Test fun callsMadeDuringARoundShareOneMoreAndAreAnsweredAtItsEnd() {
        signIn()
        var quiet = false // the first round also writes the backup
        app.state.pond.sync { quiet = true }
        waitFor("quiet") { quiet }
        cloud.gate = CountDownLatch(1)
        val ended = ArrayList<Int>()
        app.state.pond.sync { ended.add(1) }
        val calls = 5
        // The first answer must not wait for the round the others asked for.
        repeat(calls) { app.state.pond.sync { ended.add(2) } }
        var first: List<Int>? = null
        app.state.pond.listen { if (ended.isNotEmpty() && first == null) first = ended.toList() }
        val before = cloud.requests.get()
        cloud.gate.countDown()
        waitFor("all") { ended.size == calls + 1 }
        assertEquals(listOf(1) + List(calls) { 2 }, ended)
        assertEquals(listOf(1), first)
        val two = cloud.requests.get() - before
        var one = false
        app.state.pond.sync { one = true }
        waitFor("one round") { one }
        assertTrue("$two requests", two <= 2 * (cloud.requests.get() - before - two))
    }

    @Test fun itOnlyStartsAtTheTopAndKeepsThePlaceAndTheWords() {
        val group = signIn()
        val id = app.state.book.share(list(*Array(60) { "Item $it" }), group)
        val screen = openDoc(id).get()
        var quiet = false
        app.state.pond.sync { quiet = true }
        waitFor("quiet") { quiet }
        val field = all(screen.root, EditText::class.java).first()
        field.requestFocus()
        field.setText("Potat")
        idle()
        screen.scroll.scrollTo(0, 700)
        idle()
        assertEquals(700, screen.scroll.scrollY)
        drag(screen, 200)
        settle(screen)
        assertFalse("scrolls back instead", screen.puller.isRefreshing)
        assertTrue(screen.scroll.scrollY < 700)

        screen.scroll.scrollTo(0, 700)
        val other = app.state.book.docs.getValue(id)
        app.state.book.setChecked(id, other.toPick().last().id, true)
        app.state.offerUndo("Removed") {}
        app.state.save() // as at the end of a round
        idle(100)
        assertEquals(700, screen.scroll.scrollY)
        assertEquals("Potat", field.text.toString())
        assertTrue(field.isFocused)
        assertEquals("Removed", app.state.undo?.message)
        // A tap at the top still ticks, and does not pull.
        screen.scroll.scrollTo(0, 0)
        val ticked = app.state.book.docs.getValue(id).picked().size
        all(screen.root, CheckBox::class.java).first().performClick()
        assertEquals(ticked + 1, app.state.book.docs.getValue(id).picked().size)
        assertFalse(screen.puller.isRefreshing)
    }

    @Test fun searchingItemsIsNotInterrupted() {
        app.state.book.remember("Milk", "shopping", "")
        val screen = start<MainActivity>().get()
        val nav = all(screen.root, BottomNavigationView::class.java).single()
        nav.selectedItemId = nav.menu.getItem(2).itemId
        idle()
        val search = all(screen.root, EditText::class.java).single()
        search.requestFocus()
        search.setText("Mi")
        app.state.book.remember("Mint", "shopping", "")
        app.state.save()
        idle()
        assertTrue(search.isFocused)
        assertEquals("Mi", search.text.toString())
        assertTrue(screen.shows("Mint"))
    }
}
