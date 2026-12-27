package io.github.vipemee.frogtick

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import io.github.vipemee.pond.Confinement
import io.github.vipemee.pond.LoginFlow
import org.junit.Assert.assertTrue
import org.robolectric.Robolectric

/** The app's screens, and phones that sign in to a server kept in memory. */
abstract class PhoneTest {
    protected val app: TestApp get() = ApplicationProvider.getApplicationContext()

    protected fun <T : View> all(root: View, type: Class<T>): List<T> {
        val found = ArrayList<T>()
        fun walk(v: View) {
            if (type.isInstance(v)) found.add(type.cast(v)!!)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return found
    }

    protected fun texts(root: View) = all(root, TextView::class.java).map { it.text.toString() }

    protected inline fun <reified T : android.app.Activity> open(intent: Intent? = null): T {
        val controller = if (intent == null) Robolectric.buildActivity(T::class.java) else Robolectric.buildActivity(T::class.java, intent)
        return controller.setup().get()
    }

    protected fun press(dialog: androidx.appcompat.app.AlertDialog) {
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    protected fun idle() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

    protected fun latestDialog() = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog

    protected fun waitFor(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!condition()) {
            assertTrue("too long", System.currentTimeMillis() < end)
            Thread.sleep(5)
            idle()
        }
    }

    protected fun <T> State.now(work: io.github.vipemee.pond.Pond.Session.() -> T): T {
        var result: Result<T>? = null
        pond.run(work) { result = it }
        waitFor { result != null }
        return result!!.getOrThrow()
    }

    protected fun State.syncNow() {
        var ended = false
        pond.sync {
            ended = true
            if (it != null) throw it
        }
        waitFor { ended }
    }

    /** Kept while the app is started again: Windows cannot replace a file here. */
    protected class Kept : io.github.vipemee.pond.PondStorage {
        var account: LoginFlow.Account? = null
        @Volatile var groups: String? = null
        override fun loadAccount() = account
        override fun saveAccount(account: LoginFlow.Account?) { this.account = account }
        override fun loadGroups() = groups
        override fun saveGroups(text: String?) { groups = text }
    }

    protected fun started(folder: String, server: MemoryServer, kept: Kept): State {
        val dir = java.io.File(app.filesDir, folder).apply { mkdirs() }
        val context = object : android.content.ContextWrapper(app) {
            override fun getFilesDir() = dir
        }
        return object : State(context) {
            override val storage get() = kept
            override fun connect(account: LoginFlow.Account, guard: Confinement) = server.cloud(account.login, guard)
        }
    }

    protected fun State.signIn(login: String): State {
        pond.signedIn(LoginFlow.Account("https://127.0.0.1:1", login, "secret"))
        waitFor { pond.ready }
        return this
    }

    protected fun State.signOut() {
        var ended = false
        pond.signOut { ended = true }
        waitFor { ended }
    }
}
