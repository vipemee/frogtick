package io.github.vipemee.frogtick

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.vipemee.frogtick.core.Kind
import io.github.vipemee.frogtick.core.Provided

class MainActivity : AppCompatActivity() {
    private lateinit var page: Page
    private var tab = TAB_LISTS
    private val redraw: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = savedInstanceState?.getInt("tab") ?: TAB_LISTS
        val nav = BottomNavigationView(this)
        nav.menu.add(0, TAB_LISTS, 0, R.string.tab_lists).setIcon(R.drawable.ic_tab_lists)
        nav.menu.add(0, TAB_TEMPLATES, 1, R.string.tab_templates).setIcon(R.drawable.ic_tab_templates)
        nav.menu.add(0, TAB_ITEMS, 2, R.string.tab_items).setIcon(R.drawable.ic_tab_items)
        nav.selectedItemId = tab
        nav.setOnItemSelectedListener {
            tab = it.itemId
            render()
            true
        }
        page = Page(this, getString(R.string.app_name), back = false, bottom = nav)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    override fun onStart() {
        super.onStart()
        state.listen(redraw)
        render()
        state.sync()
    }

    override fun onStop() {
        state.unlisten(redraw)
        super.onStop()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, R.string.groups).setIcon(R.drawable.ic_group).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        menu.add(0, 2, 1, R.string.settings).setIcon(R.drawable.ic_settings).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        for (i in 0 until menu.size()) menu.getItem(i).icon?.mutate()?.setTint(color(R.color.hm_on_topbar))
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val target = if (item.itemId == 1) GroupsActivity::class.java else SettingsActivity::class.java
        startActivity(Intent(this, target))
        return true
    }

    private fun render() {
        state.notices.forEach { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        state.notices.clear()
        page.clear()
        when (tab) {
            TAB_ITEMS -> items()
            TAB_TEMPLATES -> docs(Kind.TEMPLATE)
            else -> docs(Kind.LIST)
        }
    }

    private fun docs(kind: Kind) {
        val book = state.book
        page.button(getString(if (kind == Kind.LIST) R.string.new_list else R.string.new_template)) { newDoc(kind) }
        val docs = book.visible(kind).sortedByDescending { it.name.stamp.at }
        for (d in docs) {
            val shared = state.groupName(book.groupOf[d.id])
            val count = if (kind == Kind.LIST) getString(R.string.ticked_count, d.picked().size, d.active().size)
            else getString(R.string.entry_count, d.active().size)
            val who = if (shared == null) getString(R.string.private_list) else getString(R.string.shared_with, shared)
            page.add(card(d.name.value, "${categoryName(d.category.value)} · $who · $count", onClick = { DocActivity.open(this, d.id) }))
        }
        if (kind == Kind.TEMPLATE) {
            Provided.templates.forEachIndexed { i, t ->
                val detail = "${categoryName(t.category)} · ${getString(R.string.provided)} · ${getString(R.string.entry_count, t.entries(language).size)}"
                page.add(card(t.name(language), detail, onClick = { DocActivity.openProvided(this, i) }))
            }
        } else if (docs.isEmpty()) {
            page.note(getString(R.string.nothing_yet))
        }
    }

    private fun newDoc(kind: Kind) {
        val book = state.book
        val name = input(getString(R.string.name))
        val categories = book.categories.values.toList()
        val category = Spinner(this)
        category.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            categories.map { categoryName(it) } + getString(R.string.new_category),
        )
        val newCategory = input(getString(R.string.new_category))
        val from = Spinner(this)

        // Templates of the chosen category only, the user's first; a template is optional.
        var choices: List<Pair<String, () -> List<Pair<String, String>>>> = emptyList()
        fun fillTemplates() {
            val id = categories.getOrNull(category.selectedItemPosition)?.id
            newCategory.gone(id != null)
            val empty: Pair<String, () -> List<Pair<String, String>>> = getString(R.string.empty_list) to { emptyList() }
            val mine = book.visible(Kind.TEMPLATE).filter { it.category.value == id }.map { t ->
                t.name.value to { t.active().sortedBy { it.order }.map { it.name.value to it.quantity.value } }
            }
            val provided = Provided.templates.filter { it.category == id }.map { t ->
                "${t.name(language)} (${getString(R.string.provided)})" to { t.entries(language).map { it to "" } }
            }
            choices = listOf(empty) + mine + provided
            from.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, choices.map { it.first })
        }
        category.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = fillTemplates()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        fillTemplates()

        val views = mutableListOf(name, label(getString(R.string.category), muted = true), category, newCategory)
        if (kind == Kind.LIST) views += listOf(label(getString(R.string.start_from), muted = true), from)
        MaterialAlertDialogBuilder(this)
            .setTitle(if (kind == Kind.LIST) R.string.new_list else R.string.new_template)
            .setView(padded(*views.toTypedArray()))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.create) { _, _ ->
                val id = categories.getOrNull(category.selectedItemPosition)?.id
                    ?: newCategory.text.toString().takeIf { it.isNotBlank() }?.let { book.addCategory(it).id }
                    ?: "other"
                val doc = book.create(kind, name.text.toString().ifBlank { categoryName(id) }, id)
                if (kind == Kind.LIST) {
                    choices.getOrNull(from.selectedItemPosition)?.second?.invoke()?.forEach { book.add(doc.id, it.first, it.second) }
                }
                state.save()
                DocActivity.open(this, doc.id)
            }
            .show()
    }

    private fun items() {
        val book = state.book
        val byCategory = book.items.values.groupBy { it.category }
        if (byCategory.isEmpty()) page.note(getString(R.string.nothing_yet))
        for (category in book.categories.values) {
            val items = byCategory[category.id] ?: continue
            page.heading(categoryName(category))
            for (item in items.sortedBy { it.name.lowercase() }) {
                page.add(
                    card(item.name, item.quantity, onClick = {
                        confirm(getString(R.string.delete_text, item.name), getString(R.string.delete)) {
                            book.forget(item)
                            state.save()
                        }
                    }),
                )
            }
        }
    }

    private companion object {
        const val TAB_LISTS = 101
        const val TAB_TEMPLATES = 102
        const val TAB_ITEMS = 103
    }
}
