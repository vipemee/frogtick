package io.github.vipemee.frogtick

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.vipemee.frogtick.core.Doc
import io.github.vipemee.frogtick.core.Entry
import io.github.vipemee.frogtick.core.Kind
import io.github.vipemee.frogtick.core.Provided

/** One list or template; or a provided template, read-only. */
class DocActivity : AppCompatActivity() {
    private lateinit var page: Page
    private lateinit var content: LinearLayout
    private lateinit var suggestions: LinearLayout
    private var field: EditText? = null
    private var docId: String? = null
    private val redraw: () -> Unit = { render() }
    private val timer = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (state.book.groupOf.containsKey(docId)) state.sync()
            timer.postDelayed(this, Setting.SYNC_SCREEN_S.get(this@DocActivity) * 1000L)
        }
    }

    private val doc: Doc? get() = state.book.docs[docId]?.takeIf { !it.deleted.value }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        docId = intent.getStringExtra(EXTRA_DOC)
        val provided = intent.getIntExtra(EXTRA_PROVIDED, -1)
        if (provided >= 0) {
            showProvided(provided)
            return
        }
        page = Page(this, doc?.name?.value ?: "", back = true)
        // The input stays in place while the entries below are redrawn, so the keyboard stays open.
        val input = input(getString(R.string.add_item)).apply { imeOptions = EditorInfo.IME_ACTION_DONE }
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
        suggestions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.add(input)
        page.add(suggestions)
        page.add(content)
    }

    override fun onStart() {
        super.onStart()
        if (docId == null) return
        state.listen(redraw)
        render()
        timer.post(tick)
    }

    override fun onStop() {
        state.unlisten(redraw)
        timer.removeCallbacks(tick)
        super.onStop()
    }

    private fun showProvided(index: Int) {
        val t = Provided.templates[index]
        val page = Page(this, t.name(language), back = true)
        fun copy(kind: Kind) {
            val d = state.book.create(kind, t.name(language), t.category)
            t.entries(language).forEach { state.book.add(d.id, it) }
            state.save()
            open(this, d.id)
            finish()
        }
        page.button(getString(R.string.use_template)) { copy(Kind.LIST) }
        page.button(getString(R.string.copy_to_edit), outlined = true) { copy(Kind.TEMPLATE) }
        t.entries(language).forEach { page.add(card(it)) }
    }

    private fun add(name: String) {
        val d = doc ?: return
        if (name.isBlank()) return
        val known = state.book.suggestions(d.category.value, name, Setting.SUGGESTIONS.get(this).coerceAtLeast(1))
            .firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
        state.book.add(d.id, name, known?.quantity.orEmpty())
        field?.setText("")
        state.save()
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
                val list = state.book.create(Kind.LIST, d.name.value, d.category.value, d)
                state.save()
                open(this, list.id)
            })
            d.active().sortedBy { it.order }.forEach { put(row(d, it, tickable = false)) }
            return
        }
        d.toPick().forEach { put(row(d, it, tickable = true)) }
        val picked = d.picked()
        if (picked.isNotEmpty()) {
            put(label(getString(R.string.picked), muted = true, size = 13f))
            picked.forEach { put(row(d, it, tickable = true)) }
            put(button(getString(R.string.untick_all), outlined = true) {
                state.book.untickAll(d.id)
                state.save()
            })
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
        MaterialAlertDialogBuilder(this)
            .setView(padded(name, quantity))
            .setPositiveButton(R.string.save) { _, _ ->
                if (name.text.toString().trim() != e.name.value) state.book.setName(d.id, e.id, name.text.toString())
                if (quantity.text.toString().trim() != e.quantity.value) state.book.setQuantity(d.id, e.id, quantity.text.toString())
                state.save()
            }
            .setNeutralButton(R.string.remove) { _, _ ->
                state.book.remove(d.id, e.id)
                state.save()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val d = doc ?: return false
        menu.add(0, RENAME, 0, R.string.rename)
        if (d.kind == Kind.LIST) menu.add(0, TEMPLATE, 1, R.string.save_as_template)
        menu.add(0, SHARE, 2, if (state.book.groupOf.containsKey(d.id)) R.string.stop_sharing else R.string.share_with)
        menu.add(0, DELETE, 3, R.string.delete)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val d = doc ?: return super.onOptionsItemSelected(item)
        val book = state.book
        when (item.itemId) {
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
            DELETE -> {
                val shared = book.groupOf.containsKey(d.id)
                val message = getString(if (shared) R.string.delete_shared_text else R.string.delete_text, d.name.value)
                confirm(message, getString(R.string.delete)) {
                    book.delete(d.id)
                    state.save()
                    if (shared) state.sync()
                }
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun share(d: Doc) {
        if (state.book.groupOf.containsKey(d.id)) {
            confirm(getString(R.string.stop_sharing_text), getString(R.string.stop_sharing)) {
                state.book.withdraw(d.id)
                state.save()
                state.sync { invalidateOptionsMenu() }
            }
            return
        }
        val groups = state.views.filter { it.joined }
        if (groups.isEmpty()) {
            confirm(getString(R.string.no_group), getString(R.string.groups)) {
                startActivity(Intent(this, GroupsActivity::class.java))
            }
            return
        }
        choose(getString(R.string.share_with), groups.map { it.name }) { i ->
            state.book.share(d.id, groups[i].id)
            state.save()
            invalidateOptionsMenu()
            state.sync()
        }
    }

    companion object {
        private const val EXTRA_DOC = "doc"
        private const val EXTRA_PROVIDED = "provided"
        private const val RENAME = 1
        private const val TEMPLATE = 2
        private const val SHARE = 3
        private const val DELETE = 4

        fun open(context: Context, id: String) =
            context.startActivity(Intent(context, DocActivity::class.java).putExtra(EXTRA_DOC, id))

        fun openProvided(context: Context, index: Int) =
            context.startActivity(Intent(context, DocActivity::class.java).putExtra(EXTRA_PROVIDED, index))
    }
}
