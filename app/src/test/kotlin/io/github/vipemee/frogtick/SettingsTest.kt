package io.github.vipemee.frogtick

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.widget.TextView
import io.github.vipemee.frogtick.core.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.io.ByteArrayOutputStream

/**
 * A folder of the phone. As some storages do, it would let two files have the same name. Not a DocumentsProvider:
 * Robolectric asks those in a form they refuse. It answers the same calls.
 */
class FakeFolder : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor {
        assertEquals(DocumentsContract.buildChildDocumentsUriUsingTree(TREE, "root"), uri)
        check(!unreadable)
        return MatrixCursor(arrayOf(Document.COLUMN_DISPLAY_NAME)).apply { names.forEach { addRow(arrayOf(it)) } }
    }
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        assertEquals("android:createDocument", method)
        assertEquals("text/markdown", extras!!.getString(Document.COLUMN_MIME_TYPE))
        val name = extras.getString(Document.COLUMN_DISPLAY_NAME)!!
        check(refused !in name)
        names.add(name)
        val file = DocumentsContract.buildDocumentUriUsingTree(TREE, name)
        shadowOf(context!!.contentResolver).registerOutputStream(file, ByteArrayOutputStream().also { written[name] = it })
        return Bundle().apply { putParcelable("uri", file) }
    }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        const val AUTHORITY = "test.folder"
        val TREE: Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root")
        val names = ArrayList<String>()
        val written = LinkedHashMap<String, ByteArrayOutputStream>()
        var refused = "nothing"
        var unreadable = false
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class SettingsTest : PhoneTest() {
    @Before fun folder() {
        FakeFolder.names.clear()
        FakeFolder.written.clear()
        FakeFolder.refused = "nothing"
        FakeFolder.unreadable = false
        Robolectric.buildContentProvider(FakeFolder::class.java).create(
            ProviderInfo().apply { authority = FakeFolder.AUTHORITY },
        )
    }

    private fun SettingsActivity.tap(text: String) = all(window.decorView, TextView::class.java).single { it.text.toString() == text }.performClick()

    @Test fun onlyTheTemplatesAreShownAtFirst() {
        val screen = open<SettingsActivity>()
        val rare = listOf("Export everything (JSON)", "Import everything (JSON)", "Import templates and items (Markdown)", "Journal", "Network timeout (seconds)")
        fun shown() = texts(screen.window.decorView)
        assertEquals(listOf("Settings", "Export templates", "Restore templates", "Show advanced settings"), shown())
        screen.tap("Show advanced settings")
        assertTrue(shown().toString(), shown().containsAll(rare + "Export templates"))
        screen.recreate()
        screen.tap("Hide advanced settings")
        assertTrue(shown().none { it in rare })
        assertTrue(shown().none { "Guided tour" in it || BuildConfig.VERSION_NAME in it })
    }

    /** Opens the choice, taps these lines, and picks the folder. */
    private fun export(vararg taps: String): SettingsActivity {
        val screen = open<SettingsActivity>()
        screen.tap("Export templates")
        val list = latestDialog().listView
        for (line in taps) shadowOf(list).performItemClick((0 until list.adapter.count).single { list.adapter.getItem(it) == line })
        ShadowToast.reset()
        press(latestDialog())
        val asked = shadowOf(screen).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, asked.intent.action)
        shadowOf(screen).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(FakeFolder.TREE))
        return screen
    }

    private fun said(text: String) = waitFor { ShadowToast.getTextOfLatestToast() == text }

    @Test fun eachTemplateGetsItsOwnFile() {
        val book = app.state.book
        val a = book.create(Kind.TEMPLATE, "Bag/gym", "sport").id
        book.add(a, "Towel", "2")
        book.add(book.create(Kind.TEMPLATE, "travel", "travel").id, "Tent")
        book.remember("Only an item", "other", "")
        FakeFolder.names.add("Weekly shopping.md")
        export()
        said("Templates exported: 5.")
        assertEquals(setOf("Bag-gym.md", "Sport bag.md", "Travel.md", "travel (2).md", "Weekly shopping (2).md"), FakeFolder.written.keys)
        for ((name, file) in FakeFolder.written) {
            assertEquals(name, 1, file.toString().lines().count { it.startsWith("# ") })
            assertFalse("Only an item" in file.toString())
        }
        assertTrue("- [ ] Towel × 2" in FakeFolder.written.getValue("Bag-gym.md").toString())
    }

    @Test fun aSelectionIsExported() {
        export("All", "Travel")
        said("Templates exported: 1.")
        assertEquals(setOf("Travel.md"), FakeFolder.written.keys)
        val screen = open<SettingsActivity>()
        screen.tap("Export templates")
        shadowOf(latestDialog().listView).performItemClick(0)
        assertFalse("nothing chosen", latestDialog().getButton(DialogInterface.BUTTON_POSITIVE).isEnabled)
    }

    @Test fun whatCouldNotBeWrittenIsNamed() {
        FakeFolder.refused = "Travel"
        export()
        fun message() = texts(latestDialog().window!!.decorView).joinToString("|")
        waitFor { "Not exported" in message() }
        assertTrue(message(), "Exported: 2 of 3.\nNot exported: Travel" in message())
        FakeFolder.refused = "nothing"
        FakeFolder.unreadable = true
        FakeFolder.written.clear()
        export("Sport bag")
        waitFor { "Exported: 0 of 2." in message() }
        assertTrue(FakeFolder.written.isEmpty())
    }

    @Test fun severalFilesAreImportedAtOnce() {
        val files = listOf("Camping" to "# Camping\n\n- [ ] Tent\n", "Party" to "- Candles\n", "Empty" to "").map { (name, text) ->
            java.io.File(app.filesDir, "$name.md").apply { writeText(text) }
        }
        val screen = open<SettingsActivity>()
        screen.tap("Show advanced settings")
        screen.tap("Import templates and items (Markdown)")
        val asked = shadowOf(screen).nextStartedActivityForResult
        assertTrue(asked.intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        val clip = android.content.ClipData.newRawUri("", Uri.fromFile(files[0]))
        files.drop(1).forEach { clip.addItem(android.content.ClipData.Item(Uri.fromFile(it))) }
        shadowOf(screen).receiveResult(asked.intent, Activity.RESULT_OK, Intent().apply { clipData = clip })
        waitFor { ShadowToast.getTextOfLatestToast()?.startsWith("Imported: 2 templates") == true }
        assertTrue("No list found, or too large:" in ShadowToast.getTextOfLatestToast())
        assertTrue(app.state.book.visible(Kind.TEMPLATE).any { it.name.value == "Camping" })
    }
}
