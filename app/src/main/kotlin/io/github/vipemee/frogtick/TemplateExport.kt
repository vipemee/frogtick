package io.github.vipemee.frogtick

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import io.github.vipemee.frogtick.core.Markdown
import java.io.IOException

/** Writes one new file for each template, in a folder chosen in Android's own file picker. */
class TemplateExport(private val resolver: ContentResolver, private val tree: Uri) {
    private val root = DocumentsContract.getTreeDocumentId(tree)

    private fun names(): List<String> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, root)
        val found = resolver.query(children, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null) ?: throw IOException("unreadable folder")
        return found.use { c -> generateSequence { if (c.moveToNext()) c.getString(0).orEmpty() else null }.toList() }
    }

    private fun create(name: String, text: String) {
        // Android makes a new file, whatever is there already: it never replaces one.
        val file = DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, root), "text/markdown", name)
            ?: throw IOException("not created")
        try {
            (resolver.openOutputStream(file, "w") ?: throw IOException("not opened")).use { it.write(text.toByteArray()) }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, file) } // half a file would pass for a good one
            throw e
        }
    }

    /** [templates]: name and text. Returns the names of those not written; throws when the folder cannot be used at all. */
    fun write(templates: List<Pair<String, String>>): List<String> {
        val files = Markdown.fileNames(templates.map { it.first }, names())
        return templates.zip(files).filter { (template, file) ->
            runCatching { create(file, template.second) }.onFailure { AppLog.write("export", it.javaClass.simpleName) }.isFailure
        }.map { it.first.first }
    }
}
