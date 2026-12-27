package io.github.vipemee.frogtick

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import io.github.vipemee.pond.pond
import io.github.vipemee.pond.ui.Page
import io.github.vipemee.pond.ui.button
import io.github.vipemee.pond.ui.card
import io.github.vipemee.pond.ui.confirm

/** Deleted templates and items, until restored or the trash is emptied. */
class TrashActivity : AppCompatActivity() {
    private lateinit var page: Page
    private val redraw: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = Page(this, getString(R.string.trash), back = true)
    }

    override fun onStart() {
        super.onStart()
        pond.listen(redraw)
        render()
    }

    override fun onStop() {
        pond.unlisten(redraw)
        super.onStop()
    }

    private fun render() {
        val book = state.book
        page.clear()
        val templates = book.trashedTemplates()
        if (templates.isEmpty() && book.itemTrash.isEmpty()) {
            page.note(getString(R.string.trash_empty))
            return
        }
        fun row(title: String, detail: String, restore: () -> Unit) {
            val button = button(getString(R.string.restore), outlined = true) {
                restore()
                state.save()
                if (book.groupOf.isNotEmpty()) pond.sync()
            }
            button.contentDescription = getString(R.string.restore_named, title)
            page.add(card(title, detail, end = button))
        }
        if (templates.isNotEmpty()) page.heading(getString(R.string.tab_templates))
        templates.forEach { t -> row(t.name.value, categoryName(t.category.value)) { book.restore(t.id) } }
        if (book.itemTrash.isNotEmpty()) page.heading(getString(R.string.tab_items))
        book.itemTrash.entries.toList().forEach { (key, item) -> row(item.name, categoryName(item.category)) { book.restoreItem(key) } }
        page.button(getString(R.string.empty_trash)) {
            confirm(getString(R.string.empty_trash_text), getString(R.string.empty_trash)) {
                book.emptyTrash()
                state.save()
            }
        }
    }
}
