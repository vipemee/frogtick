package io.github.vipemee.frogtick

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import io.github.vipemee.frogtick.core.Category
import io.github.vipemee.frogtick.core.Draft
import io.github.vipemee.frogtick.core.Names
import io.github.vipemee.frogtick.core.Provided
import io.github.vipemee.frogtick.core.Sections
import io.github.vipemee.pond.GroupView
import io.github.vipemee.pond.R as PondR
import io.github.vipemee.pond.ui.Page
import io.github.vipemee.pond.ui.color
import io.github.vipemee.pond.ui.dp
import io.github.vipemee.pond.ui.groupMark
import io.github.vipemee.pond.ui.input
import io.github.vipemee.pond.ui.label

/** The "Undo" bar for the last removal, for the time it has left. */
fun Page.showUndo() {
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

/** A small square button showing only an icon; [description] is what it does. */
fun Context.iconButton(icon: Int, description: String, onClick: () -> Unit) = ImageButton(this).apply {
    setImageResource(icon)
    imageTintList = ColorStateList.valueOf(color(PondR.color.hm_primary))
    val background = TypedValue()
    context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, background, true)
    setBackgroundResource(background.resourceId)
    contentDescription = description
    setOnClickListener { onClick() }
}

/** The sign of what is shared with a group, in its colour, as on LilyPad Notes' folders; read aloud, it names the group. */
fun Context.sharedMark(group: GroupView) = groupMark(group.color, getString(R.string.shared_with, group.name))

/** How many entries are still to tick. */
fun Context.leftBadge(count: Int) = label(count.toString(), size = 13f).apply {
    gravity = Gravity.CENTER
    minWidth = dp(26)
    setPadding(dp(8), dp(3), dp(8), dp(3))
    setTextColor(color(PondR.color.hm_on_primary))
    background = GradientDrawable().apply {
        setColor(color(PondR.color.hm_primary))
        cornerRadius = dp(13).toFloat()
    }
    contentDescription = resources.getQuantityString(R.plurals.left_count, count, count)
}

/**
 * Before a list or a template is made from known entries: each quantity can be given or changed,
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
        .setNegativeButton(PondR.string.pond_cancel, null).show()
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
    return AutoCompleteTextView(this).apply {
        hint = getString(R.string.section)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setSingleLine()
        setText(value)
        threshold = 0
        // The whole list opens on a tap, not only words that start like what is there.
        proposeSections(category)
        setOnClickListener { showDropDown() }
        setOnFocusChangeListener { _, focused -> if (focused && text.isEmpty() && isAttachedToWindow) showDropDown() }
    }
}

fun AutoCompleteTextView.proposeSections(category: String) =
    setAdapter(ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, context.sectionChoices(category)))

fun onLongPress(card: View, box: View?, action: () -> Unit) = listOfNotNull(card, box).forEach { // the box would keep the press for itself
    it.setOnLongClickListener {
        action()
        true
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
