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
import android.view.inputmethod.EditorInfo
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.vipemee.frogtick.core.Book
import io.github.vipemee.frogtick.core.Doc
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
import io.github.vipemee.pond.ui.confirm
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
    private lateinit var explain: View
    private lateinit var addButton: View

    /** The search with its "+": what is typed there is also the name of the item to add. */
    private lateinit var searchRow: LinearLayout
    private lateinit var nav: BottomNavigationView

    /** While the keyboard is open, the Items tab keeps the search and its results, and hides the rest. */
    private var keyboard = false

    /** The category of the last item added, proposed for the next one. */
    private var lastCategory: String? = null
    private val redraw: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = savedInstanceState?.getInt("tab") ?: TAB_LISTS
        savedInstanceState?.getStringArrayList("selected")?.let { selected.addAll(it) }
        nav = BottomNavigationView(this)
        nav.menu.add(0, TAB_LISTS, 0, R.string.tab_lists).setIcon(R.drawable.ic_tab_lists)
        nav.menu.add(0, TAB_TEMPLATES, 1, R.string.tab_templates).setIcon(R.drawable.ic_tab_templates)
        nav.menu.add(0, TAB_ITEMS, 2, R.string.tab_items).setIcon(R.drawable.ic_tab_items)
        nav.selectedItemId = tab
        nav.setOnItemSelectedListener {
            tab = it.itemId
            makeRoom()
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
        search = input(getString(R.string.search_items)).apply { imeOptions = EditorInfo.IME_ACTION_DONE }
        search.setText(savedInstanceState?.getString("search").orEmpty())
        search.doAfterTextChanged { if (tab == TAB_ITEMS) showItems() }
        explain = label(getString(R.string.items_explain), muted = true)
        search.setOnEditorActionListener { _, _, _ ->
            val typed = Names.key(search.text.toString())
            // Already there: what is found is shown, nothing to add.
            if (typed.isEmpty() || state.book.items.values.any { Names.key(it.name) == typed }) closeKeyboard() else addItem()
            true
        }
        addButton = iconButton(R.drawable.ic_add, getString(R.string.add_item)) { addItem() }
        searchRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        searchRow.addView(search, LinearLayout.LayoutParams(0, -2, 1f))
        searchRow.addView(addButton, LinearLayout.LayoutParams(dp(48), dp(48)))
        // Above the page, which consumes the insets.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { _, insets ->
            val open = insets.isVisible(WindowInsetsCompat.Type.ime())
            if (open != keyboard) {
                keyboard = open
                makeRoom()
                showSelection()
            }
            insets
        }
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
        menu.add(0, GROUPS, 0, PondR.string.pond_groups).setIcon(R.drawable.ic_group).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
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
        if (tab == TAB_ITEMS && searchRow.parent != null) {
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

    private val searching get() = keyboard && tab == TAB_ITEMS

    private fun makeRoom() {
        nav.gone(searching)
        (status.parent as View).gone(searching)
        explain.gone(searching)
    }

    private fun closeKeyboard() {
        search.clearFocus()
        ViewCompat.getWindowInsetsController(search)?.hide(WindowInsetsCompat.Type.ime())
    }

    private fun showSelection() {
        selectionBar.removeAllViews()
        selected.retainAll(state.book.items.keys)
        if (tab != TAB_ITEMS || selected.isEmpty()) return
        if (searching) {
            // One line while typing; closing the keyboard shows the choices.
            selectionBar.addView(button(getString(R.string.ticked_items, selected.size)) { closeKeyboard() })
            return
        }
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
            val shared = state.group(book.groupOf[d.id])
            val who = when {
                shared != null -> null // the mark says it
                state.isCopy(d.id) -> getString(R.string.shared_copy)
                state.isPaused(d.id) -> getString(R.string.shared_paused)
                else -> getString(R.string.private_list)
            }
            val count = if (kind == Kind.TEMPLATE) getString(R.string.entry_count, d.active().size) else null
            val kept = if (book.isKept(d.id)) getString(R.string.kept) else null
            val detail = listOfNotNull(categoryName(d.category.value), who, kept, count).joinToString(" · ")
            val end = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                if (shared != null) addView(sharedMark(shared), LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(10) })
                if (kind == Kind.LIST) addView(leftBadge(d.toPick().size), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) })
            }
            page.add(
                card(d.name.value, detail, end = end) { DocActivity.open(this, d.id) }.apply {
                    setOnLongClickListener {
                        val share = if (book.groupOf.containsKey(d.id)) R.string.stop_sharing else R.string.share_with
                        choose(d.name.value, listOf(R.string.rename, share, R.string.delete).map { getString(it) }) {
                            when (it) {
                                0 -> rename(d)
                                1 -> share(d)
                                else -> delete(d)
                            }
                        }
                        true
                    }
                },
            )
        }
        if (docs.isEmpty()) page.note(getString(R.string.nothing_yet))
        if (kind == Kind.TEMPLATE) trashButton()
    }

    private fun rename(d: Doc) = ask(getString(R.string.rename), getString(R.string.name), d.name.value) {
        state.book.rename(d.id, it)
        state.save()
    }

    private fun share(d: Doc) {
        if (state.book.groupOf.containsKey(d.id)) {
            confirm(getString(R.string.stop_sharing_text), getString(R.string.stop_sharing)) {
                state.book.withdraw(d.id)
                state.save()
                pond.sync()
            }
            return
        }
        val groups = pond.views.filter { it.joined }
        if (groups.isEmpty()) {
            confirm(getString(R.string.no_group), getString(PondR.string.pond_groups)) {
                startActivity(Intent(this, GroupsActivity::class.java))
            }
            return
        }
        choose(getString(R.string.share_with), groups.map { it.name }) { i ->
            state.book.share(d.id, groups[i].id)
            state.save()
            pond.sync()
        }
    }

    private fun delete(d: Doc) {
        if (state.book.isKept(d.id)) {
            Toast.makeText(this, getString(R.string.kept_text, d.name.value), Toast.LENGTH_LONG).show()
            return
        }
        val shared = state.book.groupOf.containsKey(d.id)
        fun remove() {
            state.book.delete(d.id)
            state.offerUndo(getString(R.string.deleted, d.name.value)) {
                state.book.restore(d.id)
                if (shared) pond.sync()
            }
            state.save()
            page.showUndo()
            if (shared) pond.sync()
        }
        // A private template goes to the trash: nothing to confirm.
        val question = when {
            state.isCopy(d.id) -> R.string.delete_copy_text
            shared -> R.string.delete_shared_text
            d.kind == Kind.LIST -> R.string.delete_text
            else -> return remove()
        }
        confirm(getString(question, d.name.value), getString(R.string.delete)) { remove() }
    }

    /** Which category: a known one, or a new one to name. [onChange] gets the id, or null for a new one. */
    private inner class CategoryChoice(start: String?, onChange: (String?) -> Unit) {
        private val categories = state.book.categories.values.toList()
        private val typed = input(getString(R.string.new_category))
        private val spinner = Spinner(this@MainActivity)
        val views = listOf(label(getString(R.string.category), muted = true), spinner, typed)
        private val known get() = categories.getOrNull(spinner.selectedItemPosition)?.id

        init {
            spinner.adapter = ArrayAdapter(
                this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                categories.map { categoryName(it) } + getString(R.string.new_category),
            )
            spinner.setSelection(categories.indexOfFirst { it.id == start }.coerceAtLeast(0))
            fun changed() {
                typed.gone(known != null)
                onChange(known)
            }
            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = changed()
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
            changed()
        }

        /** Creates the new one; without a name it is "other". */
        fun chosen(): String = known ?: typed.text.toString().takeIf { it.isNotBlank() }?.let { state.book.addCategory(it).id } ?: "other"
    }

    /** With [picked], the new list or template holds those items; else it may start from a template. */
    private fun newDoc(kind: Kind, picked: List<Item>? = null) {
        val book = state.book
        val name = input(getString(R.string.name))
        val from = Spinner(this)

        // Templates of the chosen category only, the user's first; a template is optional.
        var choices: List<Pair<String, () -> List<Draft>>> = emptyList()
        fun fillTemplates(id: String?) {
            val empty: Pair<String, () -> List<Draft>> = getString(R.string.empty_list) to { emptyList() }
            val mine = book.visible(Kind.TEMPLATE).filter { it.category.value == id }.map { t ->
                t.name.value to { t.active().sortedBy { it.order }.map { Draft(it.name.value, it.quantity.value, it.section.value) } }
            }
            choices = listOf(empty) + mine
            from.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, choices.map { it.first })
        }
        // Items may come from several categories: propose the most frequent one.
        val category = CategoryChoice(picked?.groupBy { it.category }?.maxByOrNull { it.value.size }?.key, ::fillTemplates)

        val views = (listOf<View>(name) + category.views).toMutableList()
        if (kind == Kind.LIST && picked == null) views += listOf(label(getString(R.string.start_from), muted = true), from)
        MaterialAlertDialogBuilder(this)
            .setTitle(if (kind == Kind.LIST) R.string.new_list else R.string.new_template)
            .setView(padded(*views.toTypedArray()))
            .setNegativeButton(PondR.string.pond_cancel, null)
            .setPositiveButton(R.string.create) { _, _ ->
                val title = name.text.toString()
                val entries = picked?.map { Draft(it.name, section = it.section) }
                    ?: choices.getOrNull(from.selectedItemPosition)?.second?.invoke().takeIf { kind == Kind.LIST }.orEmpty()
                fun make(entries: List<Draft>) {
                    val id = category.chosen()
                    val doc = book.create(kind, title.ifBlank { categoryName(id) }, id)
                    entries.forEach { book.add(doc.id, it.name, it.quantity, it.section) }
                    if (picked != null) selected.clear()
                    state.save()
                    DocActivity.open(this, doc.id)
                }
                // Its quantities are offered first; nothing is created if that step is cancelled.
                askQuantities(entries, onDone = ::make)
            }
            .show()
    }

    private fun items() {
        page.add(explain)
        page.add(searchRow)
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.add(results)
        showItems()
    }

    private fun showItems() {
        val book = state.book
        val typed = search.text.toString().trim()
        val wanted = Names.key(typed)
        addButton.contentDescription = if (wanted.isEmpty()) getString(R.string.add_item) else getString(R.string.add_named, typed)
        results.removeAllViews()
        fun put(view: View, top: Int = 0) =
            results.addView(view, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(top), 0, dp(8)) })
        val byCategory = book.items.entries.filter { Names.key(it.value.name).contains(wanted) }.groupBy { it.value.category }
        for (category in book.categories.values) {
            val found = byCategory[category.id].orEmpty()
            // One the user made is shown even empty: it was just created.
            if (found.isEmpty() && (wanted.isNotEmpty() || category.id in Book.BUILT_IN)) continue
            put(label(categoryName(category), muted = true, size = 13f).apply { setTypeface(typeface, Typeface.BOLD) }, top = 8)
            found.sortedBy { Names.key(it.value.name) }.forEach { put(itemRow(it.key, it.value)) }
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
        val section = sectionInput(item.category, item.section)
        val current = book.categoriesOf(item.name)
        val boxes = book.categories.values.map { category ->
            category.id to CheckBox(this).apply {
                text = categoryName(category)
                isChecked = category.id in current
            }
        }
        val fields = padded(name, section, label(getString(R.string.categories), muted = true), *boxes.map { it.second }.toTypedArray())
        MaterialAlertDialogBuilder(this)
            .setView(ScrollView(this).apply { addView(fields) })
            .setNegativeButton(PondR.string.pond_cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val chosen = boxes.filter { it.second.isChecked }.map { it.first }.toSet()
                val was = current.map { "$it\n${Names.key(item.name)}" }
                val wasSelected = was.any { it in selected }
                val keys = book.editItem(item, name.text.toString(), chosen, section.text.toString())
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
            val drafts = missing.map { Draft(it.name, section = if (it.category == list.category.value) it.section else "") }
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
        return card(item.name, item.section, box, delete) { box.performClick() }.also { onLongPress(it, box) { editItem(item) } }
    }

    /** Named after what is typed in the search; only its category and subcategory are asked. */
    private fun addItem() {
        val name = search.text.toString().trim()
        if (Names.key(name).isEmpty()) {
            search.requestFocus()
            ViewCompat.getWindowInsetsController(search)?.show(WindowInsetsCompat.Type.ime())
            return
        }
        val section = sectionInput("")
        val category = CategoryChoice(lastCategory) { section.proposeSections(it.orEmpty()) }
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.add_named, name))
            .setView(padded(*category.views.toTypedArray(), section))
            .setNegativeButton(PondR.string.pond_cancel, null)
            .setPositiveButton(R.string.add) { _, _ ->
                val id = category.chosen()
                lastCategory = id
                state.book.remember(name, id, section.text.toString())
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
