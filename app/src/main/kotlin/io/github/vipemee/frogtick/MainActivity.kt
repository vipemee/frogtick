package io.github.vipemee.frogtick

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.vipemee.frogtick.core.Category
import io.github.vipemee.frogtick.core.Draft
import io.github.vipemee.frogtick.core.Item
import io.github.vipemee.frogtick.core.Kind

class MainActivity : AppCompatActivity() {
    private lateinit var page: Page
    private var tab = TAB_LISTS
    private lateinit var selectionBar: LinearLayout

    /** Keys of the items ticked in the Items tab, to build a list or a template from. */
    private val selected = LinkedHashSet<String>()
    private val redraw: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = savedInstanceState?.getInt("tab") ?: TAB_LISTS
        savedInstanceState?.getStringArrayList("selected")?.let { selected.addAll(it) }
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
        selectionBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
        }
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bottom.addView(selectionBar)
        bottom.addView(nav)
        page = Page(this, getString(R.string.app_name), back = false, bottom = bottom)
        if (savedInstanceState == null && !TourActivity.shown(this)) startActivity(Intent(this, TourActivity::class.java))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
        outState.putStringArrayList("selected", ArrayList(selected))
    }

    override fun onStart() {
        super.onStart()
        state.listen(redraw)
        render()
        state.sync()
    }

    override fun onResume() {
        super.onResume()
        page.showUndo()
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
        showSelection()
    }

    private fun showSelection() {
        selectionBar.removeAllViews()
        selected.retainAll(state.book.items.keys)
        if (tab != TAB_ITEMS || selected.isEmpty()) return
        fun picked() = selected.mapNotNull { state.book.items[it] }
        selectionBar.addView(button(getString(R.string.list_from_items, selected.size)) { newDoc(Kind.LIST, picked()) })
        selectionBar.addView(button(getString(R.string.template_from_items, selected.size), outlined = true) { newDoc(Kind.TEMPLATE, picked()) })
        selectionBar.addView(button(getString(R.string.clear_selection), outlined = true) {
            selected.clear()
            render()
        })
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
        if (docs.isEmpty()) page.note(getString(R.string.nothing_yet))
        if (kind == Kind.TEMPLATE) trashButton()
    }

    /** With [picked], the new list or template holds those items; else it may start from a template. */
    private fun newDoc(kind: Kind, picked: List<Item>? = null) {
        val book = state.book
        val name = input(getString(R.string.name))
        val categories = book.categories.values.toList()
        val category = Spinner(this)
        category.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            categories.map { categoryName(it) } + getString(R.string.new_category),
        )
        val newCategory = input(getString(R.string.new_category))
        // Items may come from several categories: propose the most frequent one.
        picked?.groupBy { it.category }?.maxByOrNull { it.value.size }?.let { most ->
            category.setSelection(categories.indexOfFirst { it.id == most.key }.coerceAtLeast(0))
        }
        val from = Spinner(this)

        // Templates of the chosen category only, the user's first; a template is optional.
        var choices: List<Pair<String, () -> List<Draft>>> = emptyList()
        fun fillTemplates() {
            val id = categories.getOrNull(category.selectedItemPosition)?.id
            newCategory.gone(id != null)
            val empty: Pair<String, () -> List<Draft>> = getString(R.string.empty_list) to { emptyList() }
            val mine = book.visible(Kind.TEMPLATE).filter { it.category.value == id }.map { t ->
                t.name.value to { t.active().sortedBy { it.order }.map { Draft(it.name.value, it.quantity.value, it.section.value) } }
            }
            choices = listOf(empty) + mine
            from.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, choices.map { it.first })
        }
        category.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = fillTemplates()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        fillTemplates()

        val views = mutableListOf(name, label(getString(R.string.category), muted = true), category, newCategory)
        if (kind == Kind.LIST && picked == null) views += listOf(label(getString(R.string.start_from), muted = true), from)
        MaterialAlertDialogBuilder(this)
            .setTitle(if (kind == Kind.LIST) R.string.new_list else R.string.new_template)
            .setView(padded(*views.toTypedArray()))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.create) { _, _ ->
                val chosen = categories.getOrNull(category.selectedItemPosition)?.id
                val typed = newCategory.text.toString()
                val title = name.text.toString()
                val entries = picked?.map { Draft(it.name, it.quantity, it.section) }
                    ?: choices.getOrNull(from.selectedItemPosition)?.second?.invoke().takeIf { kind == Kind.LIST }.orEmpty()
                fun make(entries: List<Draft>) {
                    val id = chosen ?: typed.takeIf { it.isNotBlank() }?.let { book.addCategory(it).id } ?: "other"
                    val doc = book.create(kind, title.ifBlank { categoryName(id) }, id)
                    entries.forEach { book.add(doc.id, it.name, it.quantity, it.section) }
                    if (picked != null) selected.clear()
                    state.save()
                    DocActivity.open(this, doc.id)
                }
                // A list first offers its quantities; nothing is created if that step is cancelled.
                if (kind == Kind.LIST) askQuantities(entries, ::make) else make(entries)
            }
            .show()
    }

    private fun items() {
        val book = state.book
        page.note(getString(R.string.items_explain))
        val byCategory = book.items.entries.groupBy { it.value.category }
        for (category in book.categories.values) {
            page.heading(categoryName(category))
            for ((key, item) in byCategory[category.id].orEmpty().sortedBy { it.value.name.lowercase() }) {
                page.add(itemRow(key, item))
            }
            page.button(getString(R.string.add_to_category, categoryName(category)), outlined = true) { addItem(category) }
        }
        page.button(getString(R.string.new_category)) {
            ask(getString(R.string.new_category), getString(R.string.name)) {
                if (it.isNotBlank()) {
                    book.addCategory(it)
                    state.save()
                }
            }
        }
        trashButton()
    }

    private fun trashButton() {
        val count = state.book.trashedTemplates().size + state.book.itemTrash.size
        if (count > 0) page.button(getString(R.string.trash_count, count), outlined = true) {
            startActivity(Intent(this, TrashActivity::class.java))
        }
    }

    private fun itemRow(key: String, item: Item): View {
        val box = CheckBox(this).apply {
            isChecked = key in selected
            contentDescription = item.name
            setOnClickListener {
                if (isChecked) selected.add(key) else selected.remove(key)
                showSelection()
            }
        }
        val delete = label("✕", muted = true, size = 18f).apply {
            gravity = Gravity.CENTER
            minWidth = dp(48)
            minHeight = dp(48)
            contentDescription = getString(R.string.delete_text, item.name)
            setOnClickListener {
                val removed = state.book.forget(item)
                state.offerUndo(getString(R.string.deleted, item.name)) { state.book.restoreItem(removed) }
                state.save()
                page.showUndo()
            }
        }
        val detail = listOf(item.quantity, item.section).filter { it.isNotEmpty() }.joinToString(" · ")
        return card(item.name, detail, box, delete) { box.performClick() }
    }

    private fun addItem(category: Category) {
        val name = input(getString(R.string.name))
        val quantity = input(getString(R.string.quantity))
        val section = sectionInput(category.id)
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.add_to_category, categoryName(category)))
            .setView(padded(name, quantity, section))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.add) { _, _ ->
                state.book.remember(name.text.toString(), category.id, quantity.text.toString(), section.text.toString())
                state.save()
            }
            .show()
    }

    private companion object {
        const val TAB_LISTS = 101
        const val TAB_TEMPLATES = 102
        const val TAB_ITEMS = 103
    }
}
