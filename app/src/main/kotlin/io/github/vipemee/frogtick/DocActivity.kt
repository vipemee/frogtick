package io.github.vipemee.frogtick

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.vipemee.frogtick.core.Doc
import io.github.vipemee.frogtick.core.Draft
import io.github.vipemee.frogtick.core.Entry
import io.github.vipemee.frogtick.core.Kind
import io.github.vipemee.frogtick.core.Names
import io.github.vipemee.frogtick.core.Sort
import io.github.vipemee.pond.R as PondR
import io.github.vipemee.pond.pond
import io.github.vipemee.pond.ui.GroupsActivity
import io.github.vipemee.pond.ui.Page
import io.github.vipemee.pond.ui.animal
import io.github.vipemee.pond.ui.ask
import io.github.vipemee.pond.ui.button
import io.github.vipemee.pond.ui.card
import io.github.vipemee.pond.ui.confirm
import io.github.vipemee.pond.ui.dp
import io.github.vipemee.pond.ui.input
import io.github.vipemee.pond.ui.label
import io.github.vipemee.pond.ui.padded

/** One list or template. */
class DocActivity : AppCompatActivity() {
    private lateinit var page: Page
    private lateinit var content: LinearLayout
    private lateinit var suggestions: LinearLayout
    private var field: EditText? = null
    private var quantityField: EditText? = null
    /** The subcategory chosen for the next item, shown under the entry row. */
    private var section = ""
    private lateinit var sectionShown: TextView
    private lateinit var sectionButton: ImageButton
    private var docId: String? = null
    private val redraw: () -> Unit = { render() }
    private val timer = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (state.book.groupOf.containsKey(docId)) pond.sync()
            timer.postDelayed(this, Setting.SYNC_SCREEN_S.get(this@DocActivity) * 1000L)
        }
    }

    private val doc: Doc?
        get() {
            docId = docId?.let { state.book.here(it) } // a list that another phone shared is shown as a copy
            return state.book.docs[docId]?.takeIf { !it.deleted.value }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        docId = intent.getStringExtra(EXTRA_DOC)
        page = Page(this, doc?.name?.value ?: "", back = true)
        // The input stays in place while the entries below are redrawn, so the keyboard stays open.
        val input = input(getString(R.string.item_hint)).apply {
            imeOptions = EditorInfo.IME_ACTION_DONE
            contentDescription = getString(R.string.add_item)
        }
        input.setOnEditorActionListener { _, _, _ ->
            add(input.text.toString())
            true
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = suggest(s?.toString().orEmpty())
            override fun afterTextChanged(s: Editable?) {}
        })
        field = input
        // Optional: left empty, a known item brings its usual quantity.
        val quantity = input(getString(R.string.quantity_short), type = InputType.TYPE_CLASS_TEXT).apply { imeOptions = EditorInfo.IME_ACTION_DONE }
        quantity.setOnEditorActionListener { _, _, _ ->
            add(input.text.toString())
            input.requestFocus()
            true
        }
        quantityField = quantity
        // Both optional: left empty, a known item brings its usual subcategory and quantity.
        sectionButton = iconButton(R.drawable.ic_subcategory, getString(R.string.choose_section)) { pickSection() }
        val entryRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        entryRow.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        entryRow.addView(sectionButton, LinearLayout.LayoutParams(dp(48), dp(48)))
        entryRow.addView(quantity, LinearLayout.LayoutParams(dp(64), -2))
        entryRow.addView(iconButton(R.drawable.ic_add, getString(R.string.add_item)) { add(input.text.toString()) }, LinearLayout.LayoutParams(dp(48), dp(48)))
        sectionShown = label("", muted = true, size = 13f)
        showSection("")
        suggestions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.add(entryRow)
        page.add(sectionShown)
        page.add(suggestions)
        page.add(content)
    }

    override fun onStart() {
        super.onStart()
        pond.listen(redraw)
        render()
        timer.post(tick)
    }

    override fun onResume() {
        super.onResume()
        page.showUndo()
    }

    override fun onStop() {
        pond.unlisten(redraw)
        timer.removeCallbacks(tick)
        super.onStop()
    }

    private fun add(name: String) {
        val d = doc ?: return
        if (name.isBlank()) return
        val known = state.book.suggestions(d.category.value, name, Setting.SUGGESTIONS.get(this).coerceAtLeast(1))
            .firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
        val typed = quantityField?.text?.toString().orEmpty().trim()
        state.book.add(d.id, name, typed.ifEmpty { known?.quantity.orEmpty() }, section)
        field?.setText("")
        quantityField?.setText("")
        showSection("")
        state.save()
    }

    private fun showSection(value: String) {
        section = value
        sectionShown.text = getString(R.string.section_chosen, value)
        sectionShown.gone(value.isEmpty())
    }

    private fun pickSection() {
        val d = doc ?: return
        val known = sectionChoices(d.category.value)
        choose(getString(R.string.choose_section), listOf(getString(R.string.no_section)) + known + getString(R.string.other_section)) { i ->
            when {
                i == 0 -> showSection("")
                i <= known.size -> showSection(known[i - 1])
                else -> ask(getString(R.string.choose_section), getString(R.string.section)) { showSection(it.trim()) }
            }
        }
    }

    private fun suggest(typed: String) {
        suggestions.removeAllViews()
        val d = doc ?: return
        val present = d.active().map { it.name.value.lowercase() }.toSet()
        state.book.suggestions(d.category.value, typed, Setting.SUGGESTIONS.get(this))
            .filter { it.name.lowercase() !in present }
            .forEach { item -> suggestions.addView(button(item.name, outlined = true) { add(item.name) }) }
    }

    private fun render() {
        val d = doc
        if (d == null) {
            finish()
            return
        }
        supportActionBar?.title = d.name.value
        content.removeAllViews()
        fun put(v: View) = content.addView(v, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        if (d.kind == Kind.TEMPLATE) {
            put(button(getString(R.string.use_template)) {
                val entries = d.active().sortedBy { it.order }.map { Draft(it.name.value, it.quantity.value, it.section.value) }
                askQuantities(entries) { chosen ->
                    val list = state.book.create(Kind.LIST, d.name.value, d.category.value)
                    chosen.forEach { state.book.add(list.id, it.name, it.quantity, it.section) }
                    state.book.sortOf[d.id]?.let { state.book.sortOf[list.id] = it }
                    state.save()
                    open(this, list.id)
                }
            })
            arranged(d, d.active().sortedWith(compareBy({ it.order }, { it.id })), tickable = false, ::put)
            return
        }
        arranged(d, d.toPick(), tickable = true, ::put)
        val picked = d.picked()
        if (picked.isNotEmpty()) {
            put(label(getString(R.string.picked), muted = true, size = 13f))
            // Ticked entries: no headers; alphabetical if that is the chosen order, else latest first.
            val sort = sortOf(d)
            val shown = if (sort == Sort.AZ || sort == Sort.SECTION_AZ) picked.sortedBy { Names.key(it.name.value) } else picked
            shown.forEach { put(row(d, it, tickable = true)) }
            put(button(getString(R.string.untick_all), outlined = true) {
                state.book.untickAll(d.id)
                state.save()
            })
        }
    }

    private fun sortOf(d: Doc) = state.book.sortOf[d.id] ?: Sort.SECTION

    private fun arranged(d: Doc, entries: List<Entry>, tickable: Boolean, put: (View) -> Unit) {
        for ((header, list) in d.arrange(entries, sortOf(d))) {
            if (header.isNotEmpty()) put(label(header, size = 14f).apply { setTypeface(typeface, Typeface.BOLD) })
            list.forEach { put(row(d, it, tickable)) }
        }
    }

    private fun row(d: Doc, e: Entry, tickable: Boolean): View {
        val box = if (!tickable) null else CheckBox(this).apply {
            isChecked = e.checked.value
            contentDescription = e.name.value
            setOnClickListener {
                state.book.setChecked(d.id, e.id, isChecked)
                state.persist() // saved at once, redrawn after the hop
                // A small frog hop before the row moves; the system skips it when animations are off.
                (parent as View).animate().translationY(-dp(6).toFloat()).setDuration(90).withEndAction { state.save() }.start()
            }
        }
        val end = state.animalOf(d.id, e.actor.value)?.let { animal(it) }
        val subtitle = e.quantity.value.takeIf { it.isNotEmpty() }?.let { "× $it" }
        val card = card(e.name.value, subtitle, box, end) { edit(d, e) }
        if (tickable && e.checked.value) {
            card.alpha = 0.55f
            strike(card)
        }
        return card
    }

    private fun strike(view: View) {
        if (view is TextView && view !is CheckBox) view.paintFlags = view.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        if (view is ViewGroup) for (i in 0 until view.childCount) strike(view.getChildAt(i))
    }

    private fun edit(d: Doc, e: Entry) {
        val name = input(getString(R.string.name), e.name.value)
        val quantity = input(getString(R.string.quantity), e.quantity.value)
        val section = sectionInput(d.category.value, e.section.value)
        fun apply() {
            if (name.text.toString().trim() != e.name.value) state.book.setName(d.id, e.id, name.text.toString())
            if (quantity.text.toString().trim() != e.quantity.value) state.book.setQuantity(d.id, e.id, quantity.text.toString())
            if (section.text.toString().trim() != e.section.value) state.book.setSection(d.id, e.id, section.text.toString())
        }
        val fields = padded(name, quantity, section)
        val dialog = MaterialAlertDialogBuilder(this)
            .setView(fields)
            .setPositiveButton(R.string.save) { _, _ ->
                apply()
                state.save()
            }
            .setNeutralButton(R.string.remove) { _, _ ->
                state.book.remove(d.id, e.id)
                state.offerUndo(getString(R.string.removed, e.name.value)) { state.book.restoreEntry(d.id, e.id) }
                state.save()
                page.showUndo()
            }
            .setNegativeButton(PondR.string.pond_cancel, null)
            .create()
        // A dialog has three buttons: the fourth choice sits under the fields.
        if (d.kind == Kind.LIST) fields.addView(button(getString(R.string.transfer), outlined = true) {
            dialog.dismiss()
            apply()
            state.save()
            chooseDestination(d.id, e.id)
        })
        dialog.show()
    }

    /** Another list, or a new one, for what was not found here. */
    private fun chooseDestination(fromId: String, entryId: String) {
        val book = state.book
        val from = book.docs[fromId] ?: return
        val lists = book.visible(Kind.LIST).filter { it.id != fromId }.sortedByDescending { it.name.stamp.at }
        val labels = listOf(getString(R.string.new_list)) + lists.map { it.name.value }
        choose(getString(R.string.transfer_to), labels) { index ->
            if (index > 0) {
                move(fromId, entryId, lists[index - 1].id, created = false)
            } else {
                ask(getString(R.string.new_list), getString(R.string.name)) { title ->
                    val list = book.create(Kind.LIST, title.ifBlank { categoryName(from.category.value) }, from.category.value)
                    // Shared like the list it comes from, so that the group still sees these items.
                    book.groupOf[fromId]?.let { book.share(list.id, it) }
                    move(fromId, entryId, list.id, created = true)
                }
            }
        }
    }

    private fun move(fromId: String, entryId: String, toId: String, created: Boolean) {
        val book = state.book
        val name = book.docs[fromId]?.entries?.get(entryId)?.name?.value ?: return
        val to = book.docs[toId] ?: return
        val shared = book.groupOf.containsKey(fromId) || book.groupOf.containsKey(toId)
        val back = book.transfer(fromId, entryId, toId)
        state.offerUndo(getString(R.string.moved, name, to.name.value)) {
            back()
            if (created) book.delete(toId)
            if (shared) pond.sync()
        }
        state.save()
        page.showUndo()
        if (shared) pond.sync()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val d = doc ?: return false
        menu.add(0, SORT, 0, R.string.sort)
        menu.add(0, RENAME, 0, R.string.rename)
        if (d.kind == Kind.LIST) menu.add(0, TEMPLATE, 1, R.string.save_as_template)
        menu.add(0, SHARE, 2, if (state.book.groupOf.containsKey(d.id)) R.string.stop_sharing else R.string.share_with)
        if (d.kind == Kind.LIST) {
            if (!state.isCopy(d.id)) menu.add(0, KEEP, 3, R.string.keep_list).isCheckable = true
            menu.add(0, REMOVE_ALL, 4, R.string.remove_all)
        }
        menu.add(0, DELETE, 5, R.string.delete)
        return true
    }

    /** Each time the menu opens: someone else in the group may have changed the list. */
    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        val d = doc ?: return super.onPrepareOptionsMenu(menu)
        menu.findItem(KEEP)?.isChecked = state.book.isKept(d.id)
        menu.findItem(REMOVE_ALL)?.isEnabled = d.active().isNotEmpty()
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val d = doc ?: return super.onOptionsItemSelected(item)
        val book = state.book
        when (item.itemId) {
            SORT -> {
                val labels = listOf(R.string.sort_section, R.string.sort_section_az, R.string.sort_added, R.string.sort_az).map { getString(it) }
                choose(getString(R.string.sort), labels) {
                    book.sortOf[d.id] = Sort.entries[it]
                    state.save()
                }
            }
            RENAME -> ask(getString(R.string.rename), getString(R.string.name), d.name.value) {
                book.rename(d.id, it)
                state.save()
            }
            TEMPLATE -> ask(getString(R.string.save_as_template), getString(R.string.name), d.name.value) {
                if (it.isNotBlank()) {
                    book.saveAsTemplate(d.id, it)
                    state.save()
                }
            }
            SHARE -> share(d)
            KEEP -> {
                book.setKept(d.id, !book.isKept(d.id))
                state.save()
                if (book.groupOf.containsKey(d.id)) pond.sync()
            }
            REMOVE_ALL -> removeAll(d)
            DELETE -> if (book.isKept(d.id)) {
                Toast.makeText(this, getString(R.string.kept_text, d.name.value), Toast.LENGTH_LONG).show()
            } else {
                val shared = book.groupOf.containsKey(d.id)
                fun delete() {
                    book.delete(d.id)
                    // Offered on the screen we return to.
                    state.offerUndo(getString(R.string.deleted, d.name.value)) {
                        state.book.restore(d.id)
                        if (shared) pond.sync()
                    }
                    state.save()
                    if (shared) pond.sync()
                }
                // A private template goes to the trash: nothing to confirm.
                when {
                    state.isCopy(d.id) -> confirm(getString(R.string.delete_copy_text, d.name.value), getString(R.string.delete)) { delete() }
                    shared -> confirm(getString(R.string.delete_shared_text, d.name.value), getString(R.string.delete)) { delete() }
                    d.kind == Kind.LIST -> confirm(getString(R.string.delete_text, d.name.value), getString(R.string.delete)) { delete() }
                    else -> delete()
                }
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun removeAll(d: Doc) {
        val shared = state.book.groupOf.containsKey(d.id)
        val question = if (shared) R.string.remove_all_shared_text else R.string.remove_all_text
        confirm(getString(question, d.name.value), getString(R.string.remove_all)) {
            val back = state.book.removeAll(d.id)
            state.offerUndo(getString(R.string.removed_all, d.name.value)) {
                back()
                if (shared) pond.sync()
            }
            state.save()
            page.showUndo()
            if (shared) pond.sync()
        }
    }

    private fun share(d: Doc) {
        if (state.book.groupOf.containsKey(d.id)) {
            confirm(getString(R.string.stop_sharing_text), getString(R.string.stop_sharing)) {
                state.book.withdraw(d.id)
                state.save()
                pond.sync { invalidateOptionsMenu() }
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
            docId = state.book.share(d.id, groups[i].id)
            intent.putExtra(EXTRA_DOC, docId) // kept if the screen is recreated
            state.save()
            invalidateOptionsMenu()
            pond.sync()
        }
    }

    companion object {
        private const val EXTRA_DOC = "doc"
        private const val RENAME = 1
        private const val TEMPLATE = 2
        private const val SHARE = 3
        private const val DELETE = 4
        private const val SORT = 5
        private const val KEEP = 6
        private const val REMOVE_ALL = 7

        fun open(context: Context, id: String) =
            context.startActivity(Intent(context, DocActivity::class.java).putExtra(EXTRA_DOC, id))
    }
}
