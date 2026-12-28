package io.github.vipemee.frogtick

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.vipemee.frogtick.core.Category
import io.github.vipemee.frogtick.core.Draft
import io.github.vipemee.frogtick.core.Item
import io.github.vipemee.frogtick.core.Kind
import io.github.vipemee.frogtick.core.Names
import io.github.vipemee.pond.R as PondR
import io.github.vipemee.pond.pond
import io.github.vipemee.pond.ui.GroupsActivity
import io.github.vipemee.pond.ui.Page
import io.github.vipemee.pond.ui.ask
import io.github.vipemee.pond.ui.button
import io.github.vipemee.pond.ui.card
import io.github.vipemee.pond.ui.color
import io.github.vipemee.pond.ui.dp
import io.github.vipemee.pond.ui.input
import io.github.vipemee.pond.ui.label
import io.github.vipemee.pond.ui.padded

class MainActivity : AppCompatActivity() {
    private lateinit var page: Page
    private var tab = TAB_LISTS
    private lateinit var selectionBar: LinearLayout
    private val status by lazy {
        // HopMap's pill, 34 dp tall: the 4 dp above and below it only make the tap area taller.
        LinearLayout(this).apply {
            background = InsetDrawable(ContextCompat.getDrawable(context, R.drawable.status_chip_background), 0, dp(4), 0, dp(4))
            setPadding(dp(10), 0, dp(10), 0) // after the background, which brings its own
        }
    }
    private lateinit var accountSign: ImageView
    private lateinit var groupSign: ImageView

    /** Keys of the items ticked in the Items tab, to build a list or a template from. */
    private val selected = LinkedHashSet<String>()

    /** Kept across redraws so that typing is not interrupted; only the results below it change. */
    private lateinit var search: EditText
    private lateinit var results: LinearLayout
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
        // Under the bar rather than in it: there is room whatever the size of the text.
        page.root.addView(FrameLayout(this).apply { addView(status, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) }, 1)
        accountSign = statusIcon()
        groupSign = statusIcon()
        search = input(getString(R.string.search_items))
        search.setText(savedInstanceState?.getString("search").orEmpty())
        search.doAfterTextChanged { if (tab == TAB_ITEMS) showItems() }
        if (savedInstanceState == null && !TourActivity.shown(this)) startActivity(Intent(this, TourActivity::class.java))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
        outState.putString("search", search.text.toString())
        outState.putStringArrayList("selected", ArrayList(selected))
    }

    override fun onStart() {
        super.onStart()
        pond.listen(redraw)
        render()
        pond.sync()
    }

    override fun onResume() {
        super.onResume()
        page.showUndo()
    }

    override fun onStop() {
        asked?.dismiss()
        asked = null
        pond.unlisten(redraw)
        super.onStop()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, GROUPS, 0, R.string.account_groups).setIcon(R.drawable.ic_group).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        menu.add(0, SETTINGS, 1, R.string.settings).setIcon(R.drawable.ic_settings).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        menu.add(0, TOUR, 2, R.string.tour_name).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        menu.add(0, ABOUT, 3, R.string.menu_about).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        for (i in 0 until menu.size()) menu.getItem(i).icon?.mutate()?.setTint(color(PondR.color.hm_on_topbar))
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val target = when (item.itemId) {
            GROUPS -> GroupsActivity::class.java
            SETTINGS -> SettingsActivity::class.java
            TOUR -> TourActivity::class.java
            else -> {
                MaterialAlertDialogBuilder(this).setTitle(R.string.menu_about)
                    .setMessage(getString(R.string.about_message, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
                    .setPositiveButton(PondR.string.pond_ok, null).show()
                return true
            }
        }
        startActivity(Intent(this, target))
        return true
    }

    /** Two small signs, as in HopMap: a blue dot when it is so, a struck grey one when not. A tap says it in words. */
    private fun statusIcon() = ImageView(this).also {
        it.setColorFilter(Color.WHITE)
        status.addView(it, LinearLayout.LayoutParams(dp(34), dp(42))) // the sign is small, the place to tap is larger
    }

    private fun showStatus(view: ImageView, ok: Boolean, icon: Int, on: Int, off: Int, tell: () -> Unit) {
        val sign = ContextCompat.getDrawable(this, icon)!!
        view.setImageDrawable(if (ok) sign else LayerDrawable(arrayOf(sign, ContextCompat.getDrawable(this, R.drawable.ic_strike)!!)))
        view.background = InsetDrawable(ContextCompat.getDrawable(this, if (ok) R.drawable.status_dot_ok else R.drawable.status_dot_off), dp(6), dp(10), dp(6), dp(10)) // a dot of 22 dp
        view.setPadding(dp(9), dp(13), dp(9), dp(13)) // a glyph of 16 dp; after the background, which brings its own
        view.alpha = if (ok) 1f else 0.75f
        view.contentDescription = getString(if (ok) on else off)
        view.setOnClickListener { tell() }
    }

    private fun updateStatusIcons() {
        val account = pond.account
        fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
        showStatus(accountSign, account != null, R.drawable.ic_person, R.string.status_account, R.string.status_account_off) {
            val question = state.backup.question(again = true)
            when {
                account == null -> say(getString(R.string.status_tip_account_off))
                question != null -> ask(question)
                else -> say(getString(R.string.status_tip_account_on, account.login) + " " + state.backup.words())
            }
        }
        val joined = pond.views.filter { it.joined }
        showStatus(groupSign, joined.isNotEmpty(), R.drawable.ic_group, R.string.status_group, R.string.status_group_off) {
            say(
                when {
                    joined.isNotEmpty() -> getString(R.string.status_tip_group_on, joined.joinToString { it.name })
                    pond.views.isNotEmpty() -> getString(R.string.status_tip_group_waiting)
                    else -> getString(R.string.status_tip_group_off)
                },
            )
        }
    }

    private var asked: AlertDialog? = null

    /** Before anything is saved in Murena. It comes back at the next start as long as it has no answer. */
    private fun ask(question: MurenaBackup.Question) {
        if (asked?.isShowing == true) return
        val first = question == MurenaBackup.Question.FIRST_TIME
        fun answer(yes: Boolean) {
            state.backup.answer(yes)
            if (yes) pond.sync()
        }
        asked = MaterialAlertDialogBuilder(this)
            .setTitle(if (first) R.string.backup_ask_title else R.string.backup_other_title)
            .setMessage(if (first) R.string.backup_ask_text else R.string.backup_other_text)
            .setPositiveButton(R.string.backup_yes) { _, _ -> answer(true) }
            .setNegativeButton(R.string.backup_no) { _, _ -> answer(false) }
            .show()
    }

    private fun render() {
        state.notices.forEach { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        state.notices.clear()
        updateStatusIcons()
        // Meanwhile signed out, or answered: the question no longer stands.
        if (state.backup.question(again = true) == null) asked?.dismiss()
        state.backup.question()?.let { ask(it) }
        // While items are searched only the results change: the keyboard stays open.
        if (tab == TAB_ITEMS && search.parent != null) {
            showItems()
            showSelection()
            return
        }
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
        if (state.book.visible(Kind.LIST).isNotEmpty()) {
            selectionBar.addView(button(getString(R.string.add_to_list, selected.size), outlined = true) { addToList(picked()) })
        }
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
            val who = when {
                shared != null -> getString(R.string.shared_with, shared)
                state.isCopy(d.id) -> getString(R.string.shared_copy)
                state.isPaused(d.id) -> getString(R.string.shared_paused)
                else -> getString(R.string.private_list)
            }
            val kept = if (book.isKept(d.id)) " · " + getString(R.string.kept) else ""
            page.add(card(d.name.value, "${categoryName(d.category.value)} · $who$kept · $count", onClick = { DocActivity.open(this, d.id) }))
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
            .setNegativeButton(PondR.string.pond_cancel, null)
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
                if (kind == Kind.LIST) askQuantities(entries, onDone = ::make) else make(entries)
            }
            .show()
    }

    private fun items() {
        page.note(getString(R.string.items_explain))
        page.add(search)
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.add(results)
        showItems()
    }

    private fun showItems() {
        val book = state.book
        val wanted = Names.key(search.text.toString())
        results.removeAllViews()
        fun put(view: View, top: Int = 0) =
            results.addView(view, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(top), 0, dp(8)) })
        val byCategory = book.items.entries.filter { Names.key(it.value.name).contains(wanted) }.groupBy { it.value.category }
        for (category in book.categories.values) {
            val found = byCategory[category.id].orEmpty()
            if (wanted.isNotEmpty() && found.isEmpty()) continue
            put(label(categoryName(category), muted = true, size = 13f).apply { setTypeface(typeface, Typeface.BOLD) }, top = 8)
            found.sortedBy { Names.key(it.value.name) }.forEach { put(itemRow(it.key, it.value)) }
            if (wanted.isEmpty()) put(button(getString(R.string.add_to_category, categoryName(category)), outlined = true) { addItem(category) })
        }
        if (wanted.isNotEmpty()) {
            if (byCategory.isEmpty()) put(label(getString(R.string.no_item_found), muted = true))
            return
        }
        put(button(getString(R.string.new_category)) {
            ask(getString(R.string.new_category), getString(R.string.name)) {
                if (it.isNotBlank()) {
                    book.addCategory(it)
                    state.save()
                }
            }
        })
        val count = book.trashedTemplates().size + book.itemTrash.size
        if (count > 0) put(button(getString(R.string.trash_count, count), outlined = true) {
            startActivity(Intent(this, TrashActivity::class.java))
        })
    }

    private fun editItem(item: Item) {
        val book = state.book
        val name = input(getString(R.string.name), item.name)
        val quantity = input(getString(R.string.quantity), item.quantity)
        val section = sectionInput(item.category, item.section)
        val current = book.categoriesOf(item.name)
        val boxes = book.categories.values.map { category ->
            category.id to CheckBox(this).apply {
                text = categoryName(category)
                isChecked = category.id in current
            }
        }
        val fields = padded(name, quantity, section, label(getString(R.string.categories), muted = true), *boxes.map { it.second }.toTypedArray())
        MaterialAlertDialogBuilder(this)
            .setView(ScrollView(this).apply { addView(fields) })
            .setNegativeButton(PondR.string.pond_cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val chosen = boxes.filter { it.second.isChecked }.map { it.first }.toSet()
                val was = current.map { "$it\n${Names.key(item.name)}" }
                val wasSelected = was.any { it in selected }
                val keys = book.editItem(item, name.text.toString(), chosen, quantity.text.toString(), section.text.toString())
                if (keys.isEmpty()) {
                    Toast.makeText(this, R.string.item_needs, Toast.LENGTH_LONG).show()
                } else {
                    selected.removeAll(was.toSet())
                    if (wasSelected) selected.add(keys.first())
                    state.save()
                }
            }
            .show()
    }

    /** Adds the ticked items to a list; those already in it are not written twice. */
    private fun addToList(picked: List<Item>) {
        val book = state.book
        val lists = book.visible(Kind.LIST).sortedByDescending { it.name.stamp.at }
        choose(getString(R.string.choose_list), lists.map { "${it.name.value} (${categoryName(it.category.value)})" }) { index ->
            val id = lists[index].id
            val list = book.docs.getValue(id)
            val present = list.active().mapTo(HashSet()) { Names.key(it.name.value) }
            val (there, missing) = picked.distinctBy { Names.key(it.name) }.partition { Names.key(it.name) in present }
            val drafts = missing.map { Draft(it.name, it.quantity, if (it.category == list.category.value) it.section else "") }
            askQuantities(drafts, R.string.add) { chosen ->
                chosen.forEach { book.add(id, it.name, it.quantity, it.section) }
                // Already there: left as it is, only unticked, as when typed again.
                there.forEach { book.add(id, it.name) }
                selected.clear()
                state.save()
                Toast.makeText(this, getString(R.string.added_counts, chosen.size, there.size), Toast.LENGTH_LONG).show()
                DocActivity.open(this, id)
            }
        }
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
        return card(item.name, detail, box, delete) { box.performClick() }.apply {
            setOnLongClickListener {
                editItem(item)
                true
            }
        }
    }

    private fun addItem(category: Category) {
        val name = input(getString(R.string.name))
        val quantity = input(getString(R.string.quantity))
        val section = sectionInput(category.id)
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.add_to_category, categoryName(category)))
            .setView(padded(name, quantity, section))
            .setNegativeButton(PondR.string.pond_cancel, null)
            .setPositiveButton(R.string.add) { _, _ ->
                state.book.remember(name.text.toString(), category.id, quantity.text.toString(), section.text.toString())
                state.save()
            }
            .show()
    }

    private companion object {
        const val GROUPS = 1
        const val SETTINGS = 2
        const val TOUR = 3
        const val ABOUT = 4
        const val TAB_LISTS = 101
        const val TAB_TEMPLATES = 102
        const val TAB_ITEMS = 103
    }
}
