package io.github.vipemee.frogtick

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.content.res.ColorStateList
import android.util.TypedValue
import android.widget.ImageButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import io.github.vipemee.frogtick.core.Category
import io.github.vipemee.frogtick.core.Sections
import io.github.vipemee.frogtick.core.Provided
import io.github.vipemee.frogtick.core.Names
import io.github.vipemee.frogtick.core.Draft

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.color(id: Int) = ContextCompat.getColor(this, id)

/** A screen: HopMap's dark top bar, a scrolling column that syncs when pulled down, and optionally something pinned below. */
class Page(val activity: AppCompatActivity, title: String, back: Boolean, private val bottom: View? = null) {
    val bar = Toolbar(activity)
    val column = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(activity.dp(12), activity.dp(12), activity.dp(12), activity.dp(24))
    }

    /** What pulling the page down does once signed in; calls back when all is done. */
    var onPull: (done: () -> Unit) -> Unit = ::sync
    private val puller = SwipeRefreshLayout(activity)
    private var pulls = 0

    private val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    init {
        bar.setBackgroundColor(activity.color(R.color.hm_topbar))
        bar.setTitleTextColor(activity.color(R.color.hm_on_topbar))
        activity.setSupportActionBar(bar)
        activity.supportActionBar?.title = title
        activity.supportActionBar?.setDisplayHomeAsUpEnabled(back)
        bar.navigationIcon?.setTint(activity.color(R.color.hm_on_topbar))
        bar.overflowIcon?.mutate()?.setTint(activity.color(R.color.hm_on_topbar)) // the menu dots
        bar.setNavigationOnClickListener { activity.finish() }
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        puller.setColorSchemeColors(activity.color(R.color.hm_primary))
        puller.setProgressBackgroundColorSchemeColor(activity.color(R.color.hm_surface))
        puller.addView(ScrollView(activity).apply { addView(column) }, ViewGroup.LayoutParams(-1, -1))
        puller.setOnRefreshListener { pulled() }
        activity.lifecycle.addObserver(LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) released() })
        root.addView(puller, LinearLayout.LayoutParams(-1, 0, 1f))
        bottom?.let { root.addView(it) }
        // Android 15 draws under the system bars: keep the content and the keyboard clear of them.
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val i = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(i.left, i.top, i.right, i.bottom)
            WindowInsetsCompat.CONSUMED
        }
        activity.setContentView(root)
    }

    fun clear() = column.removeAllViews()

    private fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()

    private fun released() {
        pulls++ // what still runs for an earlier pull no longer concerns this screen
        puller.isRefreshing = false
    }

    private fun pulled() {
        if (activity.state.account == null) {
            released()
            toast(activity.getString(R.string.pull_signed_out))
            return
        }
        val pull = ++pulls
        onPull { if (pull == pulls) released() }
    }

    private fun sync(done: () -> Unit) {
        if (activity.state.views.isEmpty()) {
            toast(activity.getString(R.string.pull_no_group))
            return done()
        }
        val pull = pulls
        activity.state.sync { error ->
            if (error != null && pull == pulls) toast(activity.getString(R.string.sync_failed, error.message ?: error.javaClass.simpleName))
            done()
        }
    }

    /** The "Undo" bar for the last removal, for the time it has left. */
    fun showUndo() {
        val state = activity.state
        val undo = state.undo ?: return
        val left = (undo.until - SystemClock.elapsedRealtime()).toInt()
        if (left <= 0) return
        val bar = Snackbar.make(root, undo.message, Snackbar.LENGTH_LONG).setDuration(left)
        bar.setAction(R.string.undo) {
            if (state.undo !== undo) return@setAction
            state.undo = null
            undo.action()
            state.save()
        }
        bottom?.let { bar.anchorView = it }
        bar.show()
    }

    fun add(view: View, top: Int = 0) {
        val p = LinearLayout.LayoutParams(-1, -2)
        p.setMargins(0, activity.dp(top), 0, activity.dp(8))
        column.addView(view, p)
    }

    fun heading(text: String) = add(activity.label(text, muted = true, size = 13f).apply { setTypeface(typeface, Typeface.BOLD) }, top = 8)

    fun note(text: String) = add(activity.label(text, muted = true))

    fun button(text: String, outlined: Boolean = false, onClick: () -> Unit) = add(activity.button(text, outlined, onClick))
}

fun Context.label(text: CharSequence, muted: Boolean = false, size: Float = 16f) = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(color(if (muted) R.color.hm_on_surface_variant else R.color.hm_on_surface))
}

fun Context.button(text: String, outlined: Boolean = false, onClick: () -> Unit): MaterialButton {
    val style = if (outlined) com.google.android.material.R.attr.materialButtonOutlinedStyle else com.google.android.material.R.attr.materialButtonStyle
    return MaterialButton(this, null, style).apply {
        this.text = text
        setOnClickListener { onClick() }
    }
}

/** A bordered row or card: [start] view, a title with an optional second line, [end] view. */
fun Context.card(title: CharSequence, subtitle: CharSequence? = null, start: View? = null, end: View? = null, onClick: (() -> Unit)? = null) =
    LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(52)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = GradientDrawable().apply {
            setColor(color(R.color.hm_surface))
            setStroke(dp(1), color(R.color.hm_outline))
            cornerRadius = dp(10).toFloat()
        }
        start?.let { addView(it, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(10) }) }
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label(title))
        if (!subtitle.isNullOrEmpty()) texts.addView(label(subtitle, muted = true, size = 13f))
        addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        end?.let { addView(it) }
        if (onClick != null) setOnClickListener { onClick() }
    }

/** A small square button showing only an icon; [description] is what it does. */
fun Context.iconButton(icon: Int, description: String, onClick: () -> Unit) = ImageButton(this).apply {
    setImageResource(icon)
    imageTintList = ColorStateList.valueOf(color(R.color.hm_primary))
    val background = TypedValue()
    context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, background, true)
    setBackgroundResource(background.resourceId)
    contentDescription = description
    setOnClickListener { onClick() }
}

fun Context.animal(index: Int) = ImageView(this).apply {
    setImageBitmap(AnimalStyles.bitmap(index, resources.displayMetrics.density * 0.9f))
    contentDescription = AnimalStyles.style(index).name
}

fun Context.input(hint: String, value: String = "", type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) =
    EditText(this).apply {
        this.hint = hint
        inputType = type
        setText(value)
        setSingleLine()
        if (type and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_PASSWORD) inputType = type
    }

fun Context.padded(vararg views: View) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(24), dp(8), dp(24), 0)
    views.forEach { addView(it, ViewGroup.LayoutParams(-1, -2)) }
}

fun Context.confirm(message: String, action: String, onConfirm: () -> Unit) {
    MaterialAlertDialogBuilder(this).setMessage(message)
        .setPositiveButton(action) { _, _ -> onConfirm() }
        .setNegativeButton(R.string.cancel, null).show()
}

fun Context.ask(
    title: String,
    hint: String,
    value: String = "",
    type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
    onText: (String) -> Unit,
) {
    val field = input(hint, value, type)
    MaterialAlertDialogBuilder(this).setTitle(title).setView(padded(field))
        .setPositiveButton(R.string.ok) { _, _ -> onText(field.text.toString()) }
        .setNegativeButton(R.string.cancel, null).show()
}

/**
 * Before a list is made from known entries (name to quantity): each quantity can be given or changed,
 * none has to be. Nothing is asked when there are no entries.
 */
fun Context.askQuantities(entries: List<Draft>, confirm: Int = R.string.create, onDone: (List<Draft>) -> Unit) {
    if (entries.isEmpty()) return onDone(entries)
    val column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(8), dp(24), 0)
    }
    val fields = entries.map { (name, quantity, _) ->
        val field = input(getString(R.string.quantity_short), quantity, InputType.TYPE_CLASS_TEXT)
        field.contentDescription = getString(R.string.quantity_of, name)
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(label(name), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(field, LinearLayout.LayoutParams(dp(96), -2))
        column.addView(row)
        field
    }
    MaterialAlertDialogBuilder(this).setTitle(R.string.quantities_title)
        .setView(ScrollView(this).apply { addView(column) })
        .setPositiveButton(confirm) { _, _ ->
            onDone(entries.mapIndexed { i, e -> e.copy(quantity = fields[i].text.toString().trim()) })
        }
        .setNegativeButton(R.string.cancel, null).show()
}

/** The subcategories already used in this category, and the usual ones. */
fun Context.sectionChoices(category: String): List<String> {
    val book = state.book
    val used = book.docs.values.filter { !it.deleted.value && it.category.value == category }
        .flatMap { d -> d.active().map { it.section.value } } + book.items.values.filter { it.category == category }.map { it.section }
    val usual = Provided.templates.filter { it.category == category }.flatMap { t -> t.sections.map { it.label(language) } }
    return (used + usual).filter { it.isNotBlank() }.distinctBy { Names.key(it) }.sortedBy { Sections.rank(Names.key(it)) }
}

/** A section field that proposes the sections already used in this category, and the usual ones. */
fun Context.sectionInput(category: String, value: String = ""): AutoCompleteTextView {
    val choices = sectionChoices(category)
    return AutoCompleteTextView(this).apply {
        hint = getString(R.string.section)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setSingleLine()
        setText(value)
        threshold = 0
        // The whole list opens on a tap, not only words that start like what is there.
        setAdapter(ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, choices))
        setOnClickListener { showDropDown() }
        setOnFocusChangeListener { _, focused -> if (focused && text.isEmpty() && isAttachedToWindow) showDropDown() }
    }
}

fun Context.choose(title: String, choices: List<String>, onChoice: (Int) -> Unit) {
    MaterialAlertDialogBuilder(this).setTitle(title)
        .setItems(choices.toTypedArray()) { _, i -> onChoice(i) }.show()
}

fun Context.categoryName(c: Category): String = when (c.id) {
    "shopping" -> getString(R.string.cat_shopping)
    "travel" -> getString(R.string.cat_travel)
    "sport" -> getString(R.string.cat_sport)
    "other" -> getString(R.string.cat_other)
    else -> c.name
}

fun Context.categoryName(id: String) = categoryName(state.book.categories[id] ?: Category(id, id))

val Context.language: String get() = resources.configuration.locales[0].language

fun View.gone(hidden: Boolean) {
    visibility = if (hidden) View.GONE else View.VISIBLE
}
