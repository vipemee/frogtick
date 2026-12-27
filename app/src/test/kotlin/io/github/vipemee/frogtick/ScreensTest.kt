package io.github.vipemee.frogtick

import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import io.github.vipemee.frogtick.core.Codec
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
import org.robolectric.shadows.ShadowToast
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/** In-memory stand-in for the Android Keystore, which the simulated Android does not have. */
object FakeKeys {
    val keys = HashMap<String, SecretKey>()

    class Store : KeyStoreSpi() {
        override fun engineGetKey(alias: String, password: CharArray?): Key? = keys[alias]
        override fun engineLoad(stream: InputStream?, password: CharArray?) {}
        override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null
        override fun engineGetCertificate(alias: String): Certificate? = null
        override fun engineGetCreationDate(alias: String): Date? = null
        override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) {}
        override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) {}
        override fun engineSetCertificateEntry(alias: String, cert: Certificate) {}
        override fun engineDeleteEntry(alias: String) {}
        override fun engineAliases() = Collections.enumeration(keys.keys)
        override fun engineContainsAlias(alias: String) = alias in keys
        override fun engineSize() = keys.size
        override fun engineIsKeyEntry(alias: String) = alias in keys
        override fun engineIsCertificateEntry(alias: String) = false
        override fun engineGetCertificateAlias(cert: Certificate): String? = null
        override fun engineStore(stream: OutputStream?, password: CharArray?) {}
    }

    class Generator : KeyGeneratorSpi() {
        private var alias = ""
        override fun engineInit(random: SecureRandom?) {}
        override fun engineInit(params: AlgorithmParameterSpec, random: SecureRandom?) {
            alias = (params as KeyGenParameterSpec).keystoreAlias
        }
        override fun engineInit(keysize: Int, random: SecureRandom?) {}
        override fun engineGenerateKey(): SecretKey =
            SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "AES").also { keys[alias] = it }
    }

    fun install() {
        if (Security.getProvider("AndroidKeyStore") != null) return
        Security.addProvider(object : Provider("AndroidKeyStore", 1.0, "test") {
            init {
                put("KeyStore.AndroidKeyStore", Store::class.java.name)
                put("KeyGenerator.AES", Generator::class.java.name)
            }
        })
    }
}

class TestApp : App() {
    override fun onCreate() {
        FakeKeys.install()
        super.onCreate()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class ScreensTest {
    private val app: TestApp get() = ApplicationProvider.getApplicationContext()

    private fun <T : View> all(root: View, type: Class<T>): List<T> {
        val found = ArrayList<T>()
        fun walk(v: View) {
            if (type.isInstance(v)) found.add(type.cast(v)!!)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return found
    }

    private fun texts(root: View) = all(root, TextView::class.java).map { it.text.toString() }

    private inline fun <reified T : android.app.Activity> open(intent: Intent? = null): T {
        val controller = if (intent == null) Robolectric.buildActivity(T::class.java) else Robolectric.buildActivity(T::class.java, intent)
        return controller.setup().get()
    }

    @Test fun mainScreenStarts() {
        val screen = open<MainActivity>()
        val shown = texts(screen.window.decorView)
        assertTrue(shown.toString(), "New list" in shown)
        assertTrue(shown.toString(), "Nothing here yet." in shown)
    }

    @Config(qualifiers = "fr-night")
    @Test fun mainScreenStartsInFrenchAndDark() {
        assertTrue("Nouvelle liste" in texts(open<MainActivity>().window.decorView))
    }

    @Test fun tickingAnEntryMovesItDownAndIsSaved() {
        val book = app.state.book
        val list = book.create(Kind.LIST, "Trip", "travel")
        book.add(list.id, "Socks")
        book.add(list.id, "Pants", "3")
        app.state.save()

        val screen = open<DocActivity>(Intent(app, DocActivity::class.java).putExtra("doc", list.id))
        // Windows (the build machine) cannot rename over an existing file, which AtomicFile relies on
        // and Android allows: start from no file so that the write made by the tick lands.
        assertTrue(java.io.File(app.filesDir, "book.bin").delete())
        all(screen.window.decorView, CheckBox::class.java).first().performClick()

        assertEquals(1, book.docs.getValue(list.id).picked().size)
        // A fresh start of the app reads the tick back from the encrypted file.
        val reread = State(app).book.docs.getValue(list.id)
        assertEquals(1, reread.picked().size)
        assertEquals(2, reread.active().size)
    }

    @Test fun listOfListsShowsTheCount() {
        val list = app.state.book.create(Kind.LIST, "Trip", "travel")
        app.state.book.add(list.id, "Socks")
        app.state.save()
        val shown = texts(open<MainActivity>().window.decorView)
        assertTrue(shown.toString(), shown.any { it.endsWith("private · 0 of 1 ticked") })
    }

    @Test fun providedTemplatesCanBeEditedLikeAnyOther() {
        val travel = app.state.book.visible(Kind.TEMPLATE).first { it.name.value == "Travel" }
        val screen = open<DocActivity>(Intent(app, DocActivity::class.java).putExtra("doc", travel.id))
        assertTrue("Use this template" in texts(screen.window.decorView))
        assertTrue("Socks" in texts(screen.window.decorView))
        val menu = android.widget.PopupMenu(screen, screen.window.decorView).menu
        screen.onCreateOptionsMenu(menu)
        val entries = (0 until menu.size()).map { menu.getItem(it).title.toString() }
        assertTrue(entries.toString(), "Rename" in entries && "Delete" in entries)
    }

    @Test fun tickedItemsMakeAList() {
        app.state.book.remember("Socks", "travel", "3")
        app.state.book.remember("Hat", "travel", "")
        app.state.book.remember("Milk", "shopping", "")
        val screen = open<MainActivity>()
        val root = screen.window.decorView
        all(root, com.google.android.material.bottomnavigation.BottomNavigationView::class.java).single().selectedItemId = 103
        assertTrue("Add an item to Sport" in texts(root))

        all(root, CheckBox::class.java).filter { it.contentDescription in listOf("Socks", "Hat") }.forEach { it.performClick() }
        all(root, TextView::class.java).single { it.text.toString() == "New list with these items (2)" }.performClick()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        press(dialog)
        // Second step: quantities, pre-filled and optional.
        val quantities = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        all(quantities.window!!.decorView, android.widget.EditText::class.java)
            .single { it.contentDescription == "Quantity of Hat" }.setText("2")
        press(quantities)

        val list = app.state.book.visible(Kind.LIST).single()
        assertEquals("travel", list.category.value)
        assertEquals(setOf("Socks" to "3", "Hat" to "2"), list.active().map { it.name.value to it.quantity.value }.toSet())
    }

    private fun press(dialog: androidx.appcompat.app.AlertDialog) {
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test fun anItemCanBeAddedWithItsQuantity() {
        val list = app.state.book.create(Kind.LIST, "Trip", "travel")
        app.state.save()
        val screen = open<DocActivity>(Intent(app, DocActivity::class.java).putExtra("doc", list.id))
        val fields = all(screen.window.decorView, android.widget.EditText::class.java)
        fields[0].setText("Socks")
        fields[1].setText("5")
        fun icon(name: String) = all(screen.window.decorView, android.widget.ImageButton::class.java).single { it.contentDescription == name }
        icon("Subcategory").performClick()
        val choices = latestDialog().listView
        org.robolectric.Shadows.shadowOf(choices).performItemClick(choices.adapter.count - 1) // "Other…"
        idle()
        all(latestDialog().window!!.decorView, android.widget.EditText::class.java).single().setText("Bag")
        press(latestDialog())
        assertTrue("Subcategory: Bag" in texts(screen.window.decorView))
        icon("Add an item…").performClick()
        val entry = app.state.book.docs.getValue(list.id).active().single()
        assertEquals(listOf("Socks", "5", "Bag"), listOf(entry.name.value, entry.quantity.value, entry.section.value))
        assertEquals("", fields[1].text.toString())
    }

    private fun idle() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

    private fun itemsTab(): View {
        val root = open<MainActivity>().window.decorView
        all(root, com.google.android.material.bottomnavigation.BottomNavigationView::class.java).single().selectedItemId = 103
        return root
    }

    @Test fun deletingAnItemCanBeUndone() {
        app.state.book.remember("Socks", "travel", "")
        val root = itemsTab()
        all(root, TextView::class.java).single { it.text.toString() == "✕" }.performClick()
        idle()
        assertTrue(app.state.book.items.isEmpty())
        assertTrue("Trash (1)" in texts(root))
        all(root, TextView::class.java).single { it.text.toString() == "Undo" }.performClick()
        idle()
        assertEquals("Socks", app.state.book.items.values.single().name)
        assertTrue(app.state.book.itemTrash.isEmpty())
    }

    @Test fun theTrashRestoresATemplate() {
        val template = app.state.book.create(Kind.TEMPLATE, "Camp", "travel")
        app.state.book.delete(template.id)
        app.state.save()
        val root = open<TrashActivity>().window.decorView
        all(root, TextView::class.java).single { it.contentDescription == "Restore Camp" }.performClick()
        assertTrue(app.state.book.trashedTemplates().isEmpty())
        assertTrue("The trash is empty." in texts(root))
    }

    @Test fun aListShowsItsSections() {
        val list = app.state.book.create(Kind.LIST, "Week", "shopping")
        listOf("Milk", "Bread").forEach { app.state.book.add(list.id, it) }
        app.state.save()
        val shown = texts(open<DocActivity>(Intent(app, DocActivity::class.java).putExtra("doc", list.id)).window.decorView)
        assertTrue(shown.toString(), shown.indexOf("Bakery") in 0 until shown.indexOf("Dairy and eggs"))
        assertTrue(shown.indexOf("Bread") < shown.indexOf("Dairy and eggs"))
    }

    @Test fun theTourShowsAtTheFirstStartOnly() {
        val main = open<MainActivity>()
        val started = org.robolectric.Shadows.shadowOf(main).nextStartedActivity
        assertEquals(TourActivity::class.java.name, started.component?.className)

        val tour = open<TourActivity>()
        val root = tour.window.decorView
        fun tap(label: String) = all(root, TextView::class.java).single { it.text.toString() == label }.performClick()
        assertTrue("Welcome to FrogTick" in texts(root))
        listOf("With or without an account", "Who can see what?", "Share and exchange", "What FrogTick asks Android, and why", "Ready").forEach {
            tap("Next")
            assertTrue(it, it in texts(root))
        }
        tap("Start")
        assertTrue(tour.isFinishing)
        assertEquals(null, org.robolectric.Shadows.shadowOf(open<MainActivity>()).nextStartedActivity)
    }

    @Test fun aLongPressEditsAnItem() {
        app.state.book.remember("Sock", "travel", "")
        val root = itemsTab()
        val row = all(root, TextView::class.java).single { it.text.toString() == "Sock" }.parent.parent as View
        row.performLongClick()
        idle()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        val content = dialog.window!!.decorView
        all(content, android.widget.EditText::class.java)[0].setText("Socks")
        all(content, CheckBox::class.java).single { it.text.toString() == "Sport" }.performClick()
        press(dialog)
        assertEquals(setOf("travel", "sport"), app.state.book.categoriesOf("Socks"))
    }

    @Test fun itemsAreSearchedByName() {
        app.state.book.remember("Crème solaire", "travel", "")
        app.state.book.remember("Milk", "shopping", "")
        val root = itemsTab()
        all(root, android.widget.EditText::class.java).single().setText("creme")
        val shown = texts(root)
        assertTrue(shown.toString(), "Crème solaire" in shown)
        assertTrue(shown.toString(), "Milk" !in shown)
    }

    @Test fun tickedItemsJoinAListWithoutDuplicates() {
        val list = app.state.book.create(Kind.LIST, "Week", "shopping")
        app.state.book.add(list.id, "Milk", "1 l")
        app.state.book.remember("Bread", "shopping", "")
        val root = itemsTab()
        all(root, CheckBox::class.java).forEach { it.performClick() }
        all(root, TextView::class.java).single { it.text.toString() == "Add to a list (2)" }.performClick()
        val choice = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        org.robolectric.Shadows.shadowOf(choice.listView).performItemClick(0)
        idle()
        press(org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog)
        val entries = app.state.book.docs.getValue(list.id).active()
        assertEquals(listOf("Bread", "Milk"), entries.map { it.name.value }.sorted())
        assertEquals("1 l", entries.single { it.name.value == "Milk" }.quantity.value)
    }

    private fun latestDialog() = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog

    @Test fun anItemIsTransferredToANewList() {
        val list = app.state.book.create(Kind.LIST, "Shop A", "shopping")
        app.state.book.add(list.id, "Milk", "2")
        app.state.save()
        val screen = open<DocActivity>(Intent(app, DocActivity::class.java).putExtra("doc", list.id))
        val row = all(screen.window.decorView, TextView::class.java).single { it.text.toString() == "Milk" }.parent.parent as View
        row.performClick()
        idle()
        all(latestDialog().window!!.decorView, TextView::class.java).single { it.text.toString() == "Transfer to another list…" }.performClick()
        idle()
        org.robolectric.Shadows.shadowOf(latestDialog().listView).performItemClick(0)
        idle()
        all(latestDialog().window!!.decorView, android.widget.EditText::class.java).single().setText("Shop B")
        press(latestDialog())
        val book = app.state.book
        assertTrue(book.docs.getValue(list.id).active().isEmpty())
        val other = book.visible(Kind.LIST).single { it.name.value == "Shop B" }
        assertEquals(listOf("Milk" to "2"), other.active().map { it.name.value to it.quantity.value })
    }

    @Test fun theJournalKeepsErrorsAndShowsAStateOnlyWhenItChanges() {
        AppLog.clear()
        AppLog.state("invitations: 0 waiting")
        AppLog.state("invitations: 0 waiting")
        AppLog.error("sync", java.io.IOException("boom"))
        val text = AppLog.text()
        assertEquals(1, Regex("invitations: 0 waiting").findAll(text).count())
        assertTrue(text, "IOException: boom" in text)
    }

    @Test fun groupsScreenAsksToSignIn() {
        assertTrue("Sign in with Murena" in texts(open<GroupsActivity>().window.decorView))
    }

    @Test fun settingsScreenStarts() {
        val shown = texts(open<SettingsActivity>().window.decorView)
        assertTrue("Export everything (JSON)" in shown)
        assertTrue("Import everything (JSON)" in shown)
        assertTrue(shown.none { "assphrase hardening" in it })
        assertTrue("Restore the provided templates" in shown)
        assertTrue("Import templates and items (Markdown)" in shown)
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            assertTrue("still waiting: $what; last said: ${ShadowToast.getTextOfLatestToast()}", System.currentTimeMillis() < end)
            Thread.sleep(5)
        }
    }

    /** Presses [button], then picks [file] in Android's file chooser. Returns what the app asked the chooser. */
    private fun pick(screen: SettingsActivity, button: String, file: java.io.File): Intent {
        ShadowToast.reset()
        all(screen.window.decorView, TextView::class.java).first { it.text.toString() == button }.performClick()
        val asked = shadowOf(screen).nextStartedActivityForResult
        shadowOf(screen).receiveResult(asked.intent, android.app.Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
        return asked.intent
    }

    private fun said(text: String) = waitFor(text) { ShadowToast.getTextOfLatestToast() == text }

    @Test fun exportAndImportTakeOneStep() {
        val book = app.state.book
        val list = book.create(Kind.LIST, "Trip", "travel")
        book.add(list.id, "Socks")
        val screen = open<SettingsActivity>()
        val file = java.io.File(app.filesDir, "export.json")
        // The simulated Android cannot open a real file for writing on this Java version.
        shadowOf(app.contentResolver).registerOutputStream(Uri.fromFile(file), file.outputStream())
        val asked = pick(screen, "Export everything (JSON)", file)
        assertEquals("application/json", asked.type)
        assertEquals("frogtick.json", asked.getStringExtra(Intent.EXTRA_TITLE))
        said("Export saved.")
        assertTrue("Socks" in file.readText())

        book.docs.remove(list.id)
        pick(screen, "Import everything (JSON)", file)
        said("Import done.")
        assertEquals("Socks", book.docs.getValue(list.id).active().single().name.value)

        val before = Codec.book(book)
        file.writeText(file.readText().dropLast(50))
        pick(screen, "Import everything (JSON)", file)
        said("Nothing was imported: this is not a full FrogTick export, or it is damaged or too large.")
        Setting.BACKUP_MAX_MB.set(app, 4)
        file.writeBytes(ByteArray(5 * 1024 * 1024))
        pick(screen, "Import everything (JSON)", file)
        said("Nothing was imported: this is not a full FrogTick export, or it is damaged or too large.")
        assertEquals(before, Codec.book(book))
    }

    @Test fun onlyAnEncryptedExportOfBeta6AsksForItsPassphrase() {
        val screen = open<SettingsActivity>()
        val file = java.io.File("../core/src/test/resources/beta6-export.ftx").absoluteFile
        fun answer(typed: String) {
            val last = ShadowDialog.getLatestDialog()
            waitFor("question") { ShadowDialog.getLatestDialog()?.isShowing == true }
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            all(dialog.window!!.decorView, EditText::class.java).single().setText(typed)
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            waitFor("answer taken") { !dialog.isShowing || last !== dialog }
        }
        pick(screen, "Import everything (JSON)", file)
        answer("wrong")
        said("Wrong passphrase, or damaged file. Nothing was imported.")
        assertTrue(app.state.book.visible(Kind.LIST).isEmpty())
        answer("old passphrase")
        said("Import done.")
        assertEquals(setOf("Été", "Week"), app.state.book.visible(Kind.LIST).map { it.name.value }.toSet())
    }
}
