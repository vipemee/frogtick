package io.github.vipemee.frogtick

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import io.github.vipemee.frogtick.core.Backup
import io.github.vipemee.frogtick.core.Book
import io.github.vipemee.frogtick.core.Markdown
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

    private val createText = registerForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri -> uri?.let { exportText(it) } }
    private val openText = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { importText(it) } }

    private val createLog = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        uri?.let { target ->
            runCatching { contentResolver.openOutputStream(target, "wt")!!.use { it.write(AppLog.text().toByteArray()) } }
                .onSuccess { toast(R.string.exported) }
                .onFailure { toast(PondR.string.pond_error, it.message.orEmpty()) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = Page(this, getString(R.string.settings), back = true)
        render()
    }

    private fun toast(id: Int, vararg args: Any) = Toast.makeText(this, getString(id, *args), Toast.LENGTH_LONG).show()

    private fun render() {
        page.clear()
        page.button(getString(R.string.tour_name), outlined = true) { startActivity(Intent(this, TourActivity::class.java)) }
        page.heading(getString(R.string.backup))
        page.note(getString(R.string.export_explain))
        page.button(getString(R.string.export)) { createFile.launch("frogtick.json") }
        // Any type: that of a .json file is not known everywhere, and older exports have none.
        page.button(getString(R.string.import_file), outlined = true) { openFile.launch(arrayOf("*/*")) }
        page.heading(getString(R.string.exchange))
        page.note(getString(R.string.exchange_explain))
        page.button(getString(R.string.export_text)) { createText.launch("frogtick.md") }
        // Any type: phones often do not know the type of a .md file.
        page.button(getString(R.string.import_text), outlined = true) { openText.launch(arrayOf("*/*")) }
        page.heading(getString(R.string.tab_templates))
        page.button(getString(R.string.restore_templates), outlined = true) {
            confirm(getString(R.string.restore_templates_text), getString(R.string.restore_templates)) {
                state.book.restoreProvided(language)
                state.save()
                toast(R.string.templates_restored)
            }
        }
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
        page.note(getString(R.string.about, BuildConfig.VERSION_NAME))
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

    private fun exportText(uri: Uri) {
        val text = Markdown.export(state.book)
        runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }
            .onSuccess { toast(R.string.exported) }
            .onFailure { toast(PondR.string.pond_error, it.message.orEmpty()) }
    }

    private fun importText(uri: Uri) {
        val limit = Setting.IMPORT_MAX_KB.get(this) * 1024
        thread {
            val result = runCatching {
                val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                val bytes = read(uri, limit)
                require(bytes.none { it == 0.toByte() })
                Markdown.parse(String(bytes), name?.substringBeforeLast('.') ?: "Import")
            }
            runOnUiThread {
                val blocks = result.getOrNull()
                if (blocks.isNullOrEmpty()) {
                    toast(R.string.import_text_failed)
                } else {
                    val done = Markdown.import(state.book, blocks)
                    state.save()
                    toast(R.string.imported_counts, done.templates, done.items)
                }
            }
        }
    }
}
