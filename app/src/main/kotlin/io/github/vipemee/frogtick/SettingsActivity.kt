package io.github.vipemee.frogtick

import android.content.DialogInterface
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.vipemee.frogtick.core.Backup
import io.github.vipemee.frogtick.core.Book
import io.github.vipemee.frogtick.core.Kind
import io.github.vipemee.frogtick.core.Markdown
import io.github.vipemee.frogtick.core.Names
import io.github.vipemee.pond.R as PondR
import io.github.vipemee.pond.pond
import io.github.vipemee.pond.ui.Page
import io.github.vipemee.pond.ui.ask
import io.github.vipemee.pond.ui.card
import io.github.vipemee.pond.ui.confirm
import java.io.ByteArrayOutputStream
import javax.crypto.AEADBadTagException
import kotlin.concurrent.thread

class SettingsActivity : AppCompatActivity() {
    private lateinit var page: Page

    private val createFile = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { export(it) } }
    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { import(it) } }

    private val openFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let { exportTemplates(it) } }
    // Several at once: templates are exported one to a file.
    private val openText = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) importText(uris) }

    /** Ids of the templates to export, while the folder is being chosen. */
    private var chosen = ArrayList<String>()
    private var advanced = false

    private val createLog = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        uri?.let { target ->
            runCatching { contentResolver.openOutputStream(target, "wt")!!.use { it.write(AppLog.text().toByteArray()) } }
                .onSuccess { toast(R.string.exported) }
                .onFailure { toast(PondR.string.pond_error, it.message.orEmpty()) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getStringArrayList("chosen")?.let { chosen = it }
        advanced = savedInstanceState?.getBoolean("advanced") ?: false
        page = Page(this, getString(R.string.settings), back = true)
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList("chosen", chosen)
        outState.putBoolean("advanced", advanced)
    }

    private fun toast(id: Int, vararg args: Any) = Toast.makeText(this, getString(id, *args), Toast.LENGTH_LONG).show()

    private fun render() {
        page.clear()
        page.button(getString(R.string.export_templates)) { chooseTemplates() }
        page.button(getString(R.string.restore_templates), outlined = true) {
            confirm(getString(R.string.restore_templates_text), getString(R.string.restore_templates)) {
                state.book.restoreProvided(language)
                state.save()
                toast(R.string.templates_restored)
            }
        }
        page.button(getString(if (advanced) R.string.set_advanced_hide else R.string.set_advanced_show), outlined = true) {
            advanced = !advanced
            render()
        }
        if (advanced) advanced()
    }

    private fun advanced() {
        page.heading(getString(R.string.backup))
        page.note(getString(R.string.export_explain))
        page.button(getString(R.string.export)) { createFile.launch("frogtick.json") }
        // Any type: that of a .json file is not known everywhere, and older exports have none.
        page.button(getString(R.string.import_file), outlined = true) { openFile.launch(arrayOf("*/*")) }
        page.heading(getString(R.string.import_heading))
        // Any type: phones often do not know the type of a .md file.
        page.button(getString(R.string.import_text), outlined = true) { openText.launch(arrayOf("*/*")) }
        page.heading(getString(R.string.journal))
        page.note(getString(R.string.journal_explain))
        page.button(getString(R.string.journal_save)) { createLog.launch(AppLog.fileName()) }
        if (pond.account != null) page.button(getString(R.string.journal_send), outlined = true) {
            toast(PondR.string.pond_working)
            pond.run({ state.sendLog(cloud) }) { r ->
                r.onSuccess { toast(R.string.journal_sent, it) }.onFailure { toast(PondR.string.pond_error, it.message.orEmpty()) }
            }
        }
        page.button(getString(R.string.journal_clear), outlined = true) {
            AppLog.clear()
            toast(R.string.journal_cleared)
        }
        page.heading(getString(R.string.settings))
        for (s in Setting.entries) {
            page.add(
                card(getString(s.label), s.get(this).toString(), onClick = {
                    ask(getString(s.label), "${s.min} – ${s.max}", s.get(this).toString(), InputType.TYPE_CLASS_NUMBER) { text ->
                        text.toIntOrNull()?.let {
                            s.set(this, it)
                            if (s == Setting.SYNC_BACKGROUND_MIN && pond.account != null) state.schedule(replace = true)
                            render()
                        }
                    }
                }),
            )
        }
    }

    /** All of them to begin with; the first line ticks or unticks all. */
    private fun chooseTemplates() {
        val templates = state.book.visible(Kind.TEMPLATE).sortedBy { Names.key(it.name.value) }
        if (templates.isEmpty()) return toast(R.string.nothing_yet)
        val ticked = BooleanArray(templates.size + 1) { true }
        val dialog = MaterialAlertDialogBuilder(this).setTitle(R.string.export_choose)
            .setMultiChoiceItems((listOf(getString(R.string.export_all)) + templates.map { it.name.value }).toTypedArray(), ticked) { d, i, on ->
                val list = (d as AlertDialog).listView
                if (i == 0) ticked.fill(on) else ticked[0] = (1..templates.size).all { ticked[it] }
                ticked.forEachIndexed { n, value -> list.setItemChecked(n, value) }
                d.getButton(DialogInterface.BUTTON_POSITIVE).isEnabled = (1..templates.size).any { ticked[it] }
            }
            .setPositiveButton(R.string.export_folder) { _, _ ->
                chosen = ArrayList(templates.filterIndexed { n, _ -> ticked[n + 1] }.map { it.id })
                openFolder.launch(null)
            }
            .setNegativeButton(PondR.string.pond_cancel, null).show()
        ticked.indices.forEach { dialog.listView.setItemChecked(it, true) } // also the lines not drawn yet
    }

    private fun exportTemplates(folder: Uri) {
        val templates = chosen.mapNotNull { state.book.docs[it] }.filter { !it.deleted.value }.map { it.name.value to Markdown.export(state.book, it) }
        toast(PondR.string.pond_working)
        thread {
            val result = runCatching { TemplateExport(contentResolver, folder).write(templates) }.onFailure { AppLog.error("export", it) }
            runOnUiThread {
                val missing = result.getOrElse { templates.map { it.first } }
                if (missing.isEmpty()) return@runOnUiThread toast(R.string.templates_exported, templates.size)
                if (isFinishing || isDestroyed) return@runOnUiThread toast(R.string.templates_not_exported, templates.size - missing.size, templates.size, missing.joinToString())
                MaterialAlertDialogBuilder(this).setTitle(R.string.export_templates)
                    .setMessage(getString(R.string.templates_not_exported, templates.size - missing.size, templates.size, missing.joinToString()))
                    .setPositiveButton(PondR.string.pond_ok, null).show()
            }
        }
    }

    private fun export(uri: Uri) {
        val text = Backup.export(state.book) // on the main thread, as every use of the book
        toast(PondR.string.pond_working)
        thread {
            val result = runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }
            runOnUiThread { result.onSuccess { toast(R.string.exported) }.onFailure { toast(PondR.string.pond_error, it.message.orEmpty()) } }
        }
    }

    private fun import(uri: Uri) {
        toast(PondR.string.pond_working)
        val limit = Setting.BACKUP_MAX_MB.get(this) * 1024 * 1024
        thread {
            val file = runCatching { read(uri, limit) }.getOrNull()
            if (file != null && Backup.isEncrypted(file)) runOnUiThread { askPassphrase(file) }
            else finishImport(runCatching { Backup.read(file!!) })
        }
    }

    /** Only for the encrypted exports of earlier versions. */
    private fun askPassphrase(file: ByteArray) {
        if (isFinishing || isDestroyed) return
        val hidden = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        ask(getString(R.string.passphrase_old), getString(R.string.passphrase), type = hidden) { typed ->
            toast(PondR.string.pond_working)
            thread {
                val result = runCatching { Backup.read(file, typed.toCharArray()) }
                if (result.exceptionOrNull() is AEADBadTagException) {
                    runOnUiThread {
                        toast(R.string.passphrase_wrong)
                        askPassphrase(file)
                    }
                } else {
                    finishImport(result)
                }
            }
        }
    }

    /** The file was read and checked as a whole first: a bad one changes nothing. */
    private fun finishImport(result: Result<Book>) = runOnUiThread {
        result.onSuccess {
            Backup.restore(state.book, it)
            state.save()
            toast(R.string.imported)
        }.onFailure { toast(R.string.import_failed) }
    }

    /** Reads no more than [limit] bytes: a wrong file must not fill the memory. */
    private fun read(uri: Uri, limit: Int): ByteArray = contentResolver.openInputStream(uri)!!.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(out.size() + n <= limit) { "too large" }
            out.write(buffer, 0, n)
        }
        out.toByteArray()
    }

    private fun importText(uris: List<Uri>) {
        val limit = Setting.IMPORT_MAX_KB.get(this) * 1024
        thread {
            val read = uris.map { uri ->
                val name = runCatching {
                    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                }.getOrNull()
                name to runCatching {
                    val bytes = read(uri, limit)
                    require(bytes.none { it == 0.toByte() })
                    Markdown.parse(String(bytes), name?.substringBeforeLast('.') ?: "Import")
                }.getOrDefault(emptyList())
            }
            runOnUiThread {
                val (bad, good) = read.partition { it.second.isEmpty() }
                if (good.isEmpty()) return@runOnUiThread toast(R.string.import_text_failed)
                val done = Markdown.import(state.book, good.flatMap { it.second })
                state.save()
                val told = getString(R.string.imported_counts, done.templates, done.items)
                val left = if (bad.isEmpty()) "" else "\n" + getString(R.string.import_text_left, bad.joinToString { it.first ?: "?" })
                Toast.makeText(this, told + left, Toast.LENGTH_LONG).show()
            }
        }
    }
}
