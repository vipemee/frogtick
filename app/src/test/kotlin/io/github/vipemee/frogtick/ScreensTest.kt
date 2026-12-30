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
import io.github.vipemee.frogtick.core.Book
import io.github.vipemee.frogtick.core.Codec
import io.github.vipemee.frogtick.core.Kind
import io.github.vipemee.pond.Cloud
import io.github.vipemee.pond.Confinement
import io.github.vipemee.pond.LoginFlow
import io.github.vipemee.pond.ui.GroupsActivity
import io.github.vipemee.pond.ui.groupMark
import org.json.JSONObject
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

    /** When set, stands for the server. */
    var cloud: Cloud? = null

    override fun makeState(): State = object : State(this@TestApp) {
        override fun connect(account: LoginFlow.Account, guard: Confinement) = cloud ?: super.connect(account, guard)
    }
}

/** The files and shares of a few accounts, each request checked by the app's guard. */
class MemoryServer {
    private class Share(val id: Long, val owner: String, val path: String, val with: String, val note: String)
    val files = java.util.TreeMap<String, ByteArray>()
    private val shares = ArrayList<Share>()
    private var version = 0L
    private val tags = HashMap<String, Long>()
    /** Accounts whose FrogTick folder is shared with someone. */
    val lent = HashSet<String>()

    fun cloud(user: String, guard: Confinement) = object : Cloud {
        private fun real(path: String): String {
            guard.check(path)
            val first = path.substringBefore('/')
            val share = shares.firstOrNull { it.with == user && it.path.endsWith(first) } ?: return "$user:$path"
            return "${share.owner}:${share.path}${path.removePrefix(first)}"
        }
        override fun list(path: String) = real(path).let { dir ->
            files.keys.filter { it.startsWith("$dir/") }.groupBy { it.removePrefix("$dir/").substringBefore('/') }
                .map { (name, inside) -> Cloud.Entry(name, "${tags["$dir/$name"]}", inside.any { it != "$dir/$name" }) }
        }
        override fun get(path: String) = files[real(path)] ?: throw Cloud.NotFound(path)
        override fun put(path: String, data: ByteArray) {
            files[real(path)] = data
            tags[real(path)] = ++version
        }
        override fun putIf(path: String, data: ByteArray, tag: String?): String {
            val p = real(path)
            if (tag != files[p]?.let { "${tags[p]}" }) throw Cloud.Changed()
            put(path, data)
            return "${tags[p]}"
        }
        override fun checkOwn(path: String) {
            guard.check(path)
            if (user in lent) throw Cloud.NotOwn()
        }
        override fun mkdir(path: String) = guard.check(path)
        override fun delete(path: String) {
            val p = real(path)
            files.keys.removeAll { it == p || it.startsWith("$p/") }
        }
        override fun resolve(typed: String) = typed.takeIf { it != user }
        override fun share(path: String, account: String, note: String): Long {
            guard.checkShare(path)
            shares.add(Share(++version, user, path, account, note))
            return version
        }
        override fun unshare(shareId: Long) { shares.removeAll { it.id == shareId } }
        override fun received() = shares.filter { it.with == user }.map { it.path.substringAfterLast('/') to it }
            .map { (name, share) -> Cloud.Received("/$name", name, share.owner, share.note) }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class ScreensTest : PhoneTest() {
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

    @Test fun listOfListsShowsWhatIsLeft() {
        val list = app.state.book.create(Kind.LIST, "Trip", "travel")
        listOf("Socks", "Hat", "Bag").forEach { app.state.book.add(list.id, it) }
        app.state.book.setChecked(list.id, app.state.book.docs.getValue(list.id).active().first().id, true)
        app.state.save()
        val root = open<MainActivity>().window.decorView
        assertTrue(texts(root).toString(), "Travel · private" in texts(root))
        assertEquals("2", all(root, TextView::class.java).single { it.contentDescription == "2 items left" }.text.toString())
        assertTrue(all(root, android.widget.ImageView::class.java).none { it.contentDescription?.startsWith("shared with") == true })
    }

    @Test fun aKeptListIsEmptiedButNotDeleted() {
        val book = app.state.book
        val list = book.create(Kind.LIST, "Shop", "shopping")
        listOf("Milk", "Bread").forEach { book.add(list.id, it) }
        app.state.save()
        val screen = open<DocActivity>(Intent(app, DocActivity::class.java).putExtra("doc", list.id))
        fun item(title: String): android.view.MenuItem {
            val menu = android.widget.PopupMenu(screen, screen.window.decorView).menu
            screen.onCreateOptionsMenu(menu)
            screen.onPrepareOptionsMenu(menu)
            return (0 until menu.size()).map { menu.getItem(it) }.single { it.title.toString() == title }
        }
        fun choose(title: String) = screen.onOptionsItemSelected(item(title)).also { idle() }

        assertTrue(!item("Keep this list").isChecked)
        choose("Keep this list")
        assertTrue(item("Keep this list").isChecked)
        val lists = open<MainActivity>().window.decorView
        assertTrue(texts(lists).toString(), texts(lists).any { it.endsWith("private · kept") })
        longPress(lists, "Shop").pick(2)
        assertTrue(ShadowToast.getTextOfLatestToast().startsWith("“Shop” is kept."))
        assertEquals(1, book.visible(Kind.LIST).size)

        choose("Remove all items")
        press(latestDialog())
        idle()
        assertTrue(book.docs.getValue(list.id).active().isEmpty())
        assertTrue(!item("Remove all items").isEnabled)
        all(screen.window.decorView, TextView::class.java).single { it.text.toString() == "Undo" }.performClick()
        idle()
        assertEquals(2, book.docs.getValue(list.id).active().size)

        choose("Keep this list")
        press(longPress(open<MainActivity>().window.decorView, "Shop").pick(2))
        idle()
        assertTrue(book.visible(Kind.LIST).isEmpty())
    }

    @Test fun providedTemplatesCanBeEditedLikeAnyOther() {
        val travel = app.state.book.visible(Kind.TEMPLATE).first { it.name.value == "Travel" }
        val screen = open<DocActivity>(Intent(app, DocActivity::class.java).putExtra("doc", travel.id))
        assertTrue("Use this template" in texts(screen.window.decorView))
        assertTrue("Socks" in texts(screen.window.decorView))
        val menu = android.widget.PopupMenu(screen, screen.window.decorView).menu
        screen.onCreateOptionsMenu(menu)
        val entries = (0 until menu.size()).map { menu.getItem(it).title.toString() }
        assertEquals(listOf("Sort by"), entries) // sharing, renaming and deleting: a long press in the list
        longPress(templatesTab(), "Travel")
    }

    private fun templatesTab(): View {
        val root = open<MainActivity>().window.decorView
        all(root, com.google.android.material.bottomnavigation.BottomNavigationView::class.java).single().selectedItemId = 102
        return root
    }

    /** The choices of a long press on this list or template. */
    private fun longPress(root: View, name: String): AlertDialog {
        (all(root, TextView::class.java).single { it.text.toString() == name }.parent.parent as View).performLongClick()
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(listOf("Rename", "Share with…", "Delete"), (0 until dialog.listView.count).map { dialog.listView.getItemAtPosition(it).toString() })
        return dialog
    }

    private fun AlertDialog.pick(position: Int): AlertDialog {
        listView.performItemClick(null, position, position.toLong())
        idle()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun row(root: View, name: String) = all(root, TextView::class.java).single { it.text.toString() == name }.parent.parent as View

    @Test fun aTapTicksAnEntryAndALongPressEditsIt() {
        val book = app.state.book
        val list = book.create(Kind.LIST, "Trip", "travel")
        book.add(list.id, "Socks")
        app.state.save()
        val before = ShadowDialog.getLatestDialog()
        val root = open<DocActivity>(Intent(app, DocActivity::class.java).putExtra("doc", list.id)).window.decorView
        fun entry() = book.docs.getValue(list.id).active().single()
        row(root, "Socks").performClick()
        idle()
        assertTrue(entry().checked.value)
        row(root, "Socks").performClick()
        idle()
        assertTrue(!entry().checked.value)
        assertTrue("a tap opens nothing", ShadowDialog.getLatestDialog() === before)
        all(root, CheckBox::class.java).single().performLongClick() // the box edits as the rest of the row
        idle()
        assertTrue(!entry().checked.value)
        all(latestDialog().window!!.decorView, EditText::class.java)[0].setText("Hat")
        press(latestDialog())
        assertEquals("Hat", entry().name.value)
    }

    @Test fun aTemplateEntryIsEditedByALongPressOnly() {
        val template = app.state.book.create(Kind.TEMPLATE, "Camp", "travel")
        app.state.book.add(template.id, "Tent")
        app.state.save()
        val root = open<DocActivity>(Intent(app, DocActivity::class.java).putExtra("doc", template.id)).window.decorView
        assertTrue(!row(root, "Tent").hasOnClickListeners())
        row(root, "Tent").performLongClick()
        idle()
        assertEquals("Tent", all(latestDialog().window!!.decorView, EditText::class.java)[0].text.toString())
    }

    @Test fun sharingFromALongPressAsksForAGroupFirst() {
        app.state.book.create(Kind.LIST, "Trip", "travel")
        app.state.save()
        val question = longPress(open<MainActivity>().window.decorView, "Trip").pick(1)
        assertTrue("Join or create a group first." in texts(question.window!!.decorView))
    }

    @Test fun aLongPressStopsSharingAList() {
        val book = app.state.book
        val list = book.create(Kind.LIST, "Trip", "travel")
        book.share(list.id, "g1")
        app.state.save()
        row(open<MainActivity>().window.decorView, "Trip").performLongClick()
        idle()
        assertEquals("Stop sharing", latestDialog().listView.getItemAtPosition(1).toString())
        press(latestDialog().pick(1))
        idle()
        assertTrue("withdrawn at the next sync", book.docs.getValue(list.id).unshared.value)
        assertEquals(listOf("Trip"), book.visible(Kind.LIST).map { it.name.value })
    }

    @Test fun aLongPressRenamesAList() {
        val list = app.state.book.create(Kind.LIST, "Trip", "travel")
        app.state.save()
        val root = open<MainActivity>().window.decorView
        val dialog = longPress(root, "Trip").pick(0)
        all(dialog.window!!.decorView, EditText::class.java).single().setText("Holidays")
        press(dialog)
        assertEquals("Holidays", app.state.book.docs.getValue(list.id).name.value)
        assertTrue("Holidays" in texts(root) && "Trip" !in texts(root))
    }

    @Test fun aLongPressDeletesAListOnceConfirmedAndItCanBeUndone() {
        app.state.book.create(Kind.LIST, "Trip", "travel")
        app.state.save()
        val root = open<MainActivity>().window.decorView
        val question = longPress(root, "Trip").pick(2)
        assertTrue("Delete “Trip”?" in texts(question.window!!.decorView))
        assertEquals(1, app.state.book.visible(Kind.LIST).size)
        press(question)
        assertTrue(app.state.book.visible(Kind.LIST).isEmpty())
        assertTrue("Trip" !in texts(root))
        all(root, TextView::class.java).single { it.text.toString() == "Undo" }.performClick()
        idle()
        assertTrue("Trip" in texts(root))
    }

    @Test fun aLongPressPutsATemplateInTheTrash() {
        val root = templatesTab()
        longPress(root, "Travel").pick(2)
        assertEquals(listOf("Travel"), app.state.book.trashedTemplates().map { it.name.value })
        assertTrue("Travel" !in texts(root) && "Undo" in texts(root))
    }

    @Test fun tickedItemsMakeAList() {
        app.state.book.remember("Socks", "travel")
        app.state.book.remember("Hat", "travel")
        app.state.book.remember("Milk", "shopping")
        val screen = open<MainActivity>()
        val root = screen.window.decorView
        all(root, com.google.android.material.bottomnavigation.BottomNavigationView::class.java).single().selectedItemId = 103
        assertEquals("one way to add, not one for each category", 1, all(root, View::class.java).count { it.contentDescription?.startsWith("Add an item") == true })

        all(root, CheckBox::class.java).filter { it.contentDescription in listOf("Socks", "Hat") }.forEach { it.performClick() }
        all(root, TextView::class.java).single { it.text.toString() == "New list with these items (2)" }.performClick()
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        press(dialog)
        // Second step: quantities, optional.
        val quantities = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        all(quantities.window!!.decorView, android.widget.EditText::class.java)
            .single { it.contentDescription == "Quantity of Hat" }.setText("2")
        press(quantities)

        val list = app.state.book.visible(Kind.LIST).single()
        assertEquals("travel", list.category.value)
        assertEquals(setOf("Socks" to "", "Hat" to "2"), list.active().map { it.name.value to it.quantity.value }.toSet())
    }

    @Test fun aTemplateFromTickedItemsAsksTheQuantities() {
        app.state.book.remember("Socks", "travel")
        val root = itemsTab()
        all(root, CheckBox::class.java).single { it.contentDescription == "Socks" }.performClick()
        all(root, TextView::class.java).single { it.text.toString() == "New template with these items (1)" }.performClick()
        all(latestDialog().window!!.decorView, EditText::class.java).first().setText("Bag")
        press(latestDialog())
        all(latestDialog().window!!.decorView, EditText::class.java).single { it.contentDescription == "Quantity of Socks" }.setText("4")
        press(latestDialog())
        val template = app.state.book.visible(Kind.TEMPLATE).single { it.name.value == "Bag" }
        assertEquals(listOf("Socks" to "4"), template.active().map { it.name.value to it.quantity.value })
    }

    @Test fun anItemHasNoQuantityField() {
        app.state.book.remember("Sock", "travel")
        val root = itemsTab()
        (all(root, TextView::class.java).single { it.text.toString() == "Sock" }.parent.parent as View).performLongClick()
        idle()
        assertTrue(all(latestDialog().window!!.decorView, EditText::class.java).none { it.hint == "Quantity" })
        latestDialog().dismiss()
        all(root, EditText::class.java).single().setText("Hat")
        all(root, View::class.java).single { it.contentDescription == "Add “Hat”" }.performClick()
        assertTrue(all(latestDialog().window!!.decorView, EditText::class.java).none { it.hint == "Quantity" })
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

    private fun itemsTab(): View {
        val root = open<MainActivity>().window.decorView
        all(root, com.google.android.material.bottomnavigation.BottomNavigationView::class.java).single().selectedItemId = 103
        return root
    }

    @Test fun deletingAnItemCanBeUndone() {
        app.state.book.remember("Socks", "travel")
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
        assertTrue("On a list or a template: share, rename or delete it. On an item: edit it. A simple tap ticks or unticks the item." in texts(root))
        listOf("With or without an account", "Who can see what?", "Share and exchange", "Ready").forEach {
            tap("Next")
            assertTrue(it, it in texts(root))
        }
        tap("Start")
        assertTrue(tour.isFinishing)
        assertEquals(null, org.robolectric.Shadows.shadowOf(open<MainActivity>()).nextStartedActivity)
    }

    @Test fun aLongPressEditsAnItem() {
        app.state.book.remember("Sock", "travel")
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

    @Test fun anItemIsAddedFromTheSearchWithItsCategoryAndSubcategory() {
        val root = itemsTab()
        all(root, EditText::class.java).single().setText("Rope")
        all(root, View::class.java).single { it.contentDescription == "Add “Rope”" }.performClick()
        val content = latestDialog().window!!.decorView
        assertTrue("the name is not asked again", all(content, EditText::class.java).none { it.hint == "Name" })
        all(content, android.widget.Spinner::class.java).single().setSelection(app.state.book.categories.keys.indexOf("sport"))
        idle()
        val section = all(content, android.widget.AutoCompleteTextView::class.java).single()
        val proposed = (0 until section.adapter.count).map { section.adapter.getItem(it) }
        assertEquals(app.sectionChoices("sport"), proposed)
        assertTrue(proposed != app.sectionChoices("shopping"))
        section.setText("Climbing")
        press(latestDialog())
        val item = app.state.book.items.values.single()
        assertEquals(listOf("Rope", "sport", "Climbing"), listOf(item.name, item.category, item.section))
        assertTrue("found at once", "Rope" in texts(root))
    }

    @Test fun anItemCanGoInANewCategory() {
        val root = itemsTab()
        val search = all(root, EditText::class.java).single()
        search.setText("Seeds")
        search.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
        val content = latestDialog().window!!.decorView
        all(content, android.widget.Spinner::class.java).single().let { it.setSelection(it.count - 1) }
        idle()
        val fields = all(content, EditText::class.java)
        fields.single { it.hint == "New category…" }.also { assertEquals(View.VISIBLE, it.visibility) }.setText("Garden")
        press(latestDialog())
        assertEquals("Garden", app.state.book.categories.getValue(app.state.book.items.values.single().category).name)
    }

    @Test fun nothingIsAddedWithoutANameOrWhenAlreadyThere() {
        app.state.book.remember("Milk", "shopping")
        val root = itemsTab()
        org.robolectric.shadows.ShadowDialog.reset()
        val search = all(root, EditText::class.java).single()
        all(root, View::class.java).single { it.contentDescription == "Add an item…" }.performClick()
        assertTrue("the search is where to type", search.isFocused)
        search.setText("milk")
        search.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
        assertEquals(null, org.robolectric.shadows.ShadowDialog.getLatestDialog())
        assertEquals(1, app.state.book.items.size)
    }

    @Test fun theKeyboardLeavesRoomForWhatIsFound() {
        app.state.book.remember("Sugar", "shopping")
        val screen = open<MainActivity>()
        val root = screen.window.decorView
        val nav = all(root, com.google.android.material.bottomnavigation.BottomNavigationView::class.java).single()
        fun keyboard(open: Boolean) {
            val insets = androidx.core.view.WindowInsetsCompat.Builder()
                .setVisible(androidx.core.view.WindowInsetsCompat.Type.ime(), open).build()
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(screen.findViewById(android.R.id.content), insets)
            idle()
        }
        keyboard(true)
        assertEquals("the other tabs do not change", View.VISIBLE, nav.visibility)
        keyboard(false)
        nav.selectedItemId = 103
        all(root, CheckBox::class.java).single().performClick()
        assertTrue("New list with these items (1)" in texts(root))
        keyboard(true)
        assertEquals(View.GONE, nav.visibility)
        val shown = texts(root)
        assertTrue(shown.toString(), "Ticked items (1)…" in shown && "New list with these items (1)" !in shown && "Clear the selection" !in shown)
        assertTrue("Sugar" in shown)
        keyboard(false)
        assertEquals(View.VISIBLE, nav.visibility)
        assertTrue("New list with these items (1)" in texts(root))
    }

    @Test fun itemsAreSearchedByName() {
        app.state.book.remember("Crème solaire", "travel")
        app.state.book.remember("Milk", "shopping")
        val root = itemsTab()
        all(root, android.widget.EditText::class.java).single().setText("creme")
        val shown = texts(root)
        assertTrue(shown.toString(), "Crème solaire" in shown)
        assertTrue(shown.toString(), "Milk" !in shown)
    }

    @Test fun tickedItemsJoinAListWithoutDuplicates() {
        val list = app.state.book.create(Kind.LIST, "Week", "shopping")
        app.state.book.add(list.id, "Milk", "1 l")
        app.state.book.remember("Bread", "shopping")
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

    @Test fun anItemIsTransferredToANewList() {
        val list = app.state.book.create(Kind.LIST, "Shop A", "shopping")
        app.state.book.add(list.id, "Milk", "2")
        app.state.save()
        val screen = open<DocActivity>(Intent(app, DocActivity::class.java).putExtra("doc", list.id))
        val row = all(screen.window.decorView, TextView::class.java).single { it.text.toString() == "Milk" }.parent.parent as View
        row.performLongClick()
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
        val shown = texts(open<GroupsActivity>().window.decorView)
        assertTrue("Sign in with Murena" in shown)
        // The library's screen, with FrogTick's own words where they differ.
        assertTrue(shown.toString(), shown.any { "Murena could technically read them" in it && "FrogTick folder" in it })
    }

    @Config(qualifiers = "fr")
    @Test fun groupsScreenSpeaksFrench() {
        assertTrue("Se connecter avec Murena" in texts(open<GroupsActivity>().window.decorView))
    }

    /** As 0.1.0-beta6 wrote its files. */
    private fun writeAsBeta6(name: String, text: String) {
        val key = FakeKeys.keys.getOrPut("frogtick-files") { SecretKeySpec(ByteArray(32) { 7 }, "AES") }
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(name.toByteArray())
        java.io.File(app.filesDir, name).writeBytes(cipher.iv + cipher.doFinal(text.toByteArray()))
    }

    @Test fun accountGroupsAndListsOfBeta6AreKept() {
        val groups = JSONObject(javaClass.getResource("/beta6-groups.json")!!.readText())
        val id = groups.keys().next()
        val book = Book()
        val list = book.create(Kind.LIST, "Week", "shopping")
        val shared = book.share(list.id, id)
        writeAsBeta6("account.bin", """{"server":"https://127.0.0.1:1","login":"bob","password":"secret"}""")
        writeAsBeta6("groups.bin", groups.toString())
        writeAsBeta6("book.bin", Codec.book(book))

        val state = State(app)
        assertEquals("bob", state.pond.account!!.login)
        assertEquals("secret", state.pond.account!!.appPassword)
        val group = state.pond.views.single()
        assertEquals(listOf("Family", "alice", "bob"), listOf(group.name) + group.members.map { it.account })
        assertTrue(group.joined && !group.isCreator)
        assertEquals(id, state.book.groupOf[shared])
        assertEquals("Family", state.groupName(id))
        // What was read, and who has which phone, is still known.
        assertEquals(1, state.pond.data(id)!!.getJSONObject("seen").length())
        assertEquals(0, state.animalOf(shared, "fedcba9876543210fedcba9876543210"))

        // Its card names what it shares, and nothing else.
        val screen = open<GroupsActivity>()
        fun rows() = state.groupRows(screen, group).flatMap { texts(it) }
        assertEquals(listOf("Shared with this group", "Week", "List"), rows())
        state.book.create(Kind.LIST, "Mine", "shopping")
        val camping = state.book.share(state.book.create(Kind.TEMPLATE, "Camping", "travel").id, id)
        state.book.share(state.book.create(Kind.LIST, "Bakery", "shopping").id, "another group")
        assertEquals(listOf("Shared with this group", "Week", "List", "Camping", "Template"), rows())
        state.groupRows(screen, group)[1].performClick()
        assertEquals(DocActivity::class.java.name, shadowOf(screen).nextStartedActivity.component!!.className)
        state.book.delete(camping)
        state.book.delete(shared)
        assertEquals(listOf("Shared with this group", "No list or template is shared yet."), rows())
        state.book.restore(shared)

        // Written again and read again, nothing is lost. (See above about files and Windows.)
        assertTrue(java.io.File(app.filesDir, "groups.bin").delete())
        assertTrue(state.pond.messages(id)!!.encryptApplicationMessage(ByteArray(1)).isNotEmpty())
        val again = State(app)
        assertEquals(listOf("alice", "bob"), again.pond.views.single().members.map { it.account })
        assertEquals(setOf("seen", "written", "people"), again.pond.data(id)!!.keys().asSequence().toSet())
    }

    /** One phone of [login], with its own files, on a server kept in memory. */
    private fun phone(login: String, server: MemoryServer): State {
        val folder = java.io.File(app.filesDir, login).apply { mkdirs() }
        val context = object : android.content.ContextWrapper(app) {
            override fun getFilesDir() = folder
        }
        return object : State(context) {
            override fun connect(account: LoginFlow.Account, guard: Confinement) = server.cloud(login, guard)
        }.also { it.pond.signedIn(LoginFlow.Account("https://127.0.0.1:1", login, "secret")) }
    }

    private fun State.entries(id: String) = book.docs.getValue(id).entries.values.filter { !it.removed.value }
        .associate { it.name.value to it.checked.value }

    /** [pausesAsCreator]: who signs out. The lists go on on both sides, and meet again. */
    private fun pausedAndBack(pausesAsCreator: Boolean) {
        val server = MemoryServer()
        val kept = mapOf("alice" to Kept(), "bob" to Kept())
        val phones = kept.mapValues { (name, k) -> started(name, server, k).signIn(name) }.toMutableMap()
        val alice = phones.getValue("alice")
        val id = alice.now { create("Family") }
        alice.now { invite(id, "bob") }
        phones.getValue("bob").now { join(invitations().single()) }
        alice.syncNow()
        phones.getValue("bob").syncNow()
        val list = alice.book.create(Kind.LIST, "Week", "shopping")
        for (name in listOf("Milk", "Bread", "Eggs")) alice.book.add(list.id, name)
        val doc = alice.book.share(list.id, id)
        alice.syncNow()
        phones.getValue("bob").syncNow()

        val me = if (pausesAsCreator) "alice" else "bob"
        val there = phones.getValue(if (pausesAsCreator) "bob" else "alice")
        fun entry(s: State, name: String) = s.book.docs.getValue(doc).entries.values.single { it.name.value == name }.id
        phones.getValue(me).signOut()
        assertTrue(phones.getValue(me).isPaused(doc))
        // Another account: the list stays out of its groups, though the phone goes on with it.
        phones.getValue(me).signIn("eve")
        val eves = phones.getValue(me).now { create("Eve's") }
        phones.getValue(me).syncNow()
        assertTrue(server.files.none { (path, data) -> path.startsWith("eve:") && (doc in path || doc in String(data)) })
        assertTrue(phones.getValue(me).isPaused(doc))
        phones.getValue(me).signOut()

        java.io.File(app.filesDir, "$me/book.bin").delete()
        phones.getValue(me).persist()
        val here = started(me, server, kept.getValue(me))
        assertEquals(id, here.book.groupOf[doc])
        here.book.setChecked(doc, entry(here, "Milk"), true)
        here.book.add(doc, "Tea")
        here.save()
        there.book.setChecked(doc, entry(there, "Bread"), true)
        there.book.remove(doc, entry(there, "Eggs"))
        there.syncNow()

        here.signIn(me)
        assertEquals("Family", here.groupName(here.book.groupOf[doc]))
        assertTrue(!here.pond.views.any { it.id == eves })
        here.syncNow()
        there.syncNow()
        val expected = mapOf("Milk" to true, "Bread" to true, "Tea" to false)
        assertEquals(expected, here.entries(doc))
        assertEquals(expected, there.entries(doc))
        for (s in listOf(here, there)) {
            assertEquals(1, s.book.visible(Kind.LIST).size)
            assertEquals(id, s.book.groupOf[doc])
            assertTrue(s.notices.isEmpty())
        }
    }

    @Test fun aMemberWhoSignsInAgainFindsTheListsInTheirGroup() = pausedAndBack(pausesAsCreator = false)

    @Test fun theCreatorWhoSignsInAgainFindsTheListsInTheirGroup() = pausedAndBack(pausesAsCreator = true)

    @Test fun listsBecomePrivateWhenTheGroupIsDeletedWhileSignedOut() {
        val server = MemoryServer()
        val alice = started("alice", server, Kept()).signIn("alice")
        val bob = started("bob", server, Kept()).signIn("bob")
        val id = alice.now { create("Family") }
        alice.now { invite(id, "bob") }
        bob.now { join(invitations().single()) }
        val doc = alice.book.share(alice.book.create(Kind.LIST, "Week", "shopping").id, id)
        alice.syncNow()
        bob.syncNow()
        bob.signOut()
        alice.now { leave(id) }
        bob.signIn("bob")
        bob.syncNow()
        assertTrue(doc !in bob.book.groupOf)
        assertEquals("Week", bob.book.docs.getValue(doc).name.value)
        assertTrue(bob.notices.single().startsWith("The group “Family” is no longer available."))
    }

    @Test fun aPausedListSaysSo() {
        val server = MemoryServer()
        app.cloud = server.cloud("alice", Confinement("FrogTick") { emptyList() })
        app.state.pond.signedIn(LoginFlow.Account("https://127.0.0.1:1", "alice", "secret"))
        val id = app.state.now { create("Family") }
        app.state.book.share(app.state.book.create(Kind.LIST, "Week", "shopping").id, id)
        app.state.save()
        fun shown() = texts(open<MainActivity>().window.decorView)
        assertTrue("the mark says it, not the text", shown().none { "shared" in it })
        val marks = all(open<MainActivity>().window.decorView, android.widget.ImageView::class.java).map { it.contentDescription }
        assertEquals(1, marks.count { it == "shared with Family" })

        // A list of another group: another colour, and the one chosen for the group is followed.
        val work = app.state.now { create("Work") }
        app.state.book.share(app.state.book.create(Kind.LIST, "Office", "shopping").id, work)
        app.state.save()
        val screen = open<MainActivity>()
        fun color(group: String) = all(screen.window.decorView, android.widget.ImageView::class.java).single { it.contentDescription == "shared with $group" }.colorFilter
        assertTrue(color("Family") != color("Work"))
        app.state.pond.setColor(id, 2)
        app.state.pond.setColor(work, 3)
        assertEquals(listOf(2, 3).map { screen.groupMark(it).colorFilter }, listOf(color("Family"), color("Work")))
        app.state.now { leave(work) }
        app.state.signOut()
        assertTrue(shown().toString(), shown().any { "shared, paused (signed out)" in it })
    }

    @Test fun aListIsSharedThroughAGroup() {
        val server = MemoryServer()
        val alice = phone("alice", server)
        val bob = phone("bob", server)
        val id = alice.now { create("Family") }
        alice.now { invite(id, "bob") }
        bob.now { join(invitations().single()) }
        alice.syncNow()
        bob.syncNow()

        val list = alice.book.create(Kind.LIST, "Week", "shopping")
        alice.book.add(list.id, "Milk")
        val shared = alice.book.share(list.id, id)
        alice.syncNow()
        bob.syncNow()
        val milk = bob.book.docs.getValue(shared).active().single()
        assertEquals("Milk", milk.name.value)
        assertEquals(0, bob.animalOf(shared, milk.actor.value))
        bob.book.setChecked(shared, milk.id, true)
        bob.syncNow()
        alice.syncNow()
        assertEquals(1, alice.book.docs.getValue(shared).picked().size)
        assertEquals(1, alice.animalOf(shared, alice.book.docs.getValue(shared).active().single().actor.value))
        // End-to-end encrypted in the group; readable in each member's own backup, and only there.
        assertEquals(setOf("alice:FrogTick/backup/frogtick-backup.json", "bob:FrogTick/backup/frogtick-backup.json"), server.files.filterValues { "Milk" in String(it, Charsets.ISO_8859_1) }.keys)

        // Deleted by alice: bob keeps the list, as his own, and is told.
        alice.now { leave(id) }
        waitFor { shared !in alice.book.groupOf }
        assertTrue(alice.notices.isEmpty())
        bob.syncNow()
        assertTrue(shared !in bob.book.groupOf)
        assertEquals("Week", bob.book.docs.getValue(shared).name.value)
        assertTrue(bob.notices.single().startsWith("The group “Family” is no longer available."))

        val second = alice.now { create("Work") }
        val other = alice.book.share(alice.book.create(Kind.LIST, "Desk", "other").id, second)
        alice.pond.signOut()
        assertTrue(alice.isPaused(other))
        assertTrue(alice.pond.views.isEmpty())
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
        fun find(text: String) = all(screen.window.decorView, TextView::class.java).firstOrNull { it.text.toString() == text }
        find("Show advanced settings")?.performClick()
        find(button)!!.performClick()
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
