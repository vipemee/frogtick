package io.github.vipemee.frogtick

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.vipemee.frogtick.core.Draft
import io.github.vipemee.frogtick.core.Kind
import io.github.vipemee.frogtick.core.Received
import io.github.vipemee.pond.R as PondR
import io.github.vipemee.pond.ui.input
import io.github.vipemee.pond.ui.padded

/**
 * Text shared by another app, such as a recipe's ingredients: one line, one entry. The user chooses the list,
 * or a new one; nothing changes before that.
 */
class ReceiveActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.takeIf { it.action == Intent.ACTION_SEND }?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        // Another app writes what it likes: only so much of it is read.
        val drafts = Received.read(text.take(MOST_CHARS))
        if (drafts.isEmpty()) {
            Toast.makeText(this, R.string.receive_nothing, Toast.LENGTH_LONG).show()
            return finish()
        }
        chooseList(drafts)
    }

    private fun chooseList(drafts: List<Draft>) {
        val book = state.book
        val lists = book.visible(Kind.LIST).sortedByDescending { it.name.stamp.at }
        val choices = listOf(getString(R.string.receive_new_list)) + lists.map { "${it.name.value} (${categoryName(it.category.value)})" }
        MaterialAlertDialogBuilder(this)
            .setTitle(resources.getQuantityString(R.plurals.receive_title, drafts.size, drafts.size))
            .setItems(choices.toTypedArray()) { _, i -> if (i == 0) newList(drafts) else put(lists[i - 1].id, drafts) }
            .setNegativeButton(PondR.string.pond_cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun newList(drafts: List<Draft>) {
        val name = input(getString(R.string.name))
        name.setText(intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty().take(80))
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.new_list)
            .setView(padded(name))
            .setPositiveButton(R.string.create) { _, _ ->
                val title = name.text.toString().ifBlank { categoryName("shopping") }
                put(state.book.create(Kind.LIST, title, "shopping").id, drafts)
            }
            .setNegativeButton(PondR.string.pond_cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun put(listId: String, drafts: List<Draft>) {
        val added = Received.add(state.book, listId, drafts)
        state.save()
        Toast.makeText(this, getString(R.string.added_counts, added.new, added.merged), Toast.LENGTH_LONG).show()
        DocActivity.open(this, state.book.here(listId))
        finish()
    }

    private companion object {
        const val MOST_CHARS = 20_000
    }
}
