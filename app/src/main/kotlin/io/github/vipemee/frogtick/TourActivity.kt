package io.github.vipemee.frogtick

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import io.github.vipemee.pond.R as PondR
import io.github.vipemee.pond.pond
import io.github.vipemee.pond.ui.GroupsActivity
import io.github.vipemee.pond.ui.LoginActivity
import io.github.vipemee.pond.ui.button
import io.github.vipemee.pond.ui.card
import io.github.vipemee.pond.ui.color
import io.github.vipemee.pond.ui.dp
import io.github.vipemee.pond.ui.label

/**
 * The guided tour, at the first start and from the menu, built like HopMap's: one subject a page,
 * Skip or Back and Next, questions that open on their answer, one card per permission.
 */
class TourActivity : AppCompatActivity() {
    private val pages = listOf(::welcome, ::account, ::privacy, ::share, ::permissions, ::ready)
    private var page = 0

    private lateinit var progress: ProgressBar
    private lateinit var body: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var back: MaterialButton
    private lateinit var next: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.tour_name)
        page = (savedInstanceState?.getInt("page") ?: 0).coerceIn(pages.indices)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = pages.size }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(20))
        }
        scroll = ScrollView(this).apply { addView(body) }
        back = MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle)
        next = MaterialButton(this)
        val bar = LinearLayout(this).apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        bar.addView(back, LinearLayout.LayoutParams(0, dp(52), 1f))
        bar.addView(next, LinearLayout.LayoutParams(0, dp(52), 1f))
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(progress, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(20), dp(12), dp(20), 0) })
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bar)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val i = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(i.left, i.top, i.right, i.bottom)
            WindowInsetsCompat.CONSUMED
        }
        setContentView(root)
        onBackPressedDispatcher.addCallback(this) { goBack() }
        back.setOnClickListener { goBack() }
        next.setOnClickListener { if (page == pages.lastIndex) end() else show(page + 1) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("page", page)
        super.onSaveInstanceState(outState)
    }

    /** Back from the sign-in: the account page may have changed. */
    override fun onResume() {
        super.onResume()
        render()
    }

    private fun goBack() = if (page == 0) end() else show(page - 1)

    private fun end() {
        prefs(this).edit().putBoolean(SHOWN, true).apply()
        finish()
    }

    private fun show(index: Int) {
        page = index
        render()
        scroll.scrollTo(0, 0)
    }

    private fun render() {
        body.removeAllViews()
        progress.progress = page + 1
        progress.contentDescription = getString(R.string.tour_progress, page + 1, pages.size)
        back.setText(if (page == 0) R.string.tour_skip else R.string.tour_back)
        next.setText(if (page == pages.lastIndex) R.string.tour_start else R.string.tour_next)
        pages[page]()
    }

    // ── pages ──────────────────────────────────────────────────────────────

    private fun welcome() {
        heading(R.string.tour_welcome_title)
        text(R.string.tour_welcome_text)
        info(R.string.tour_lists, R.string.tour_lists_text)
        info(R.string.tour_shops, R.string.tour_shops_text)
    }

    private fun account() {
        heading(R.string.tour_account_title)
        text(R.string.tour_account_text)
        info(R.string.tour_account_without, R.string.tour_account_without_text)
        info(R.string.tour_account_with, R.string.tour_account_with_text)
        text(R.string.tour_account_readable)
        val account = pond.account
        if (account != null) {
            add(label("✓  " + getString(PondR.string.pond_signed_in_as, account.login)).apply { setTypeface(typeface, Typeface.BOLD) })
            add(label((application as App).state.backup.words()))
            add(button(getString(PondR.string.pond_groups)) { startActivity(Intent(this, GroupsActivity::class.java)) })
        } else {
            add(button(getString(PondR.string.pond_sign_in)) { LoginActivity.ask(this) })
        }
    }

    private fun privacy() {
        heading(R.string.tour_privacy_title)
        text(R.string.tour_privacy_intro)
        reveal(R.string.tour_who_murena, R.string.tour_who_murena_text)
        reveal(R.string.tour_who_group, R.string.tour_who_group_text)
        reveal(R.string.tour_who_account, R.string.tour_who_account_text)
        reveal(R.string.tour_who_authors, R.string.tour_who_authors_text)
    }

    private fun share() {
        heading(R.string.tour_share_title)
        info(R.string.tour_share_group, R.string.tour_share_group_text)
        info(R.string.tour_share_files, R.string.tour_share_files_text)
        info(R.string.tour_share_backup, R.string.tour_share_backup_text)
    }

    private fun permissions() {
        heading(R.string.tour_perm_title)
        text(R.string.tour_perm_intro)
        info(R.string.tour_perm_network, R.string.tour_perm_network_why)
        info(R.string.tour_perm_state, R.string.tour_perm_state_why)
        info(R.string.tour_perm_boot, R.string.tour_perm_boot_why)
        info(R.string.tour_crypt, R.string.tour_crypt_text)
    }

    private fun ready() {
        heading(R.string.tour_ready_title)
        text(R.string.tour_ready_text)
    }

    // ── building blocks ────────────────────────────────────────────────────

    private fun add(view: View) = body.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

    private fun heading(res: Int) = add(label(getString(res), size = 24f).apply {
        setTypeface(typeface, Typeface.BOLD)
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    })

    private fun text(res: Int) = add(label(getString(res)))

    private fun card(): LinearLayout {
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        add(MaterialCardView(this).apply {
            radius = dp(12).toFloat()
            strokeWidth = dp(1)
            strokeColor = color(PondR.color.hm_outline)
            addView(inner)
        })
        return inner
    }

    private fun bold(text: String) = label(text).apply { setTypeface(typeface, Typeface.BOLD) }

    private fun info(title: Int, text: Int) {
        val card = card()
        card.addView(bold(getString(title)))
        card.addView(label(getString(text), size = 14f).apply { setPadding(0, dp(4), 0, 0) })
    }

    /** A question that opens on its answer. */
    private fun reveal(question: Int, answer: Int) {
        val inner = card()
        val shown: TextView = label(getString(answer), size = 14f).apply {
            setPadding(0, dp(6), 0, 0)
            visibility = View.GONE
        }
        val asked = bold("+  " + getString(question))
        inner.addView(asked)
        inner.addView(shown)
        val card = inner.parent as MaterialCardView
        card.isClickable = true
        card.isFocusable = true
        card.setOnClickListener {
            val open = shown.visibility != View.VISIBLE
            shown.visibility = if (open) View.VISIBLE else View.GONE
            asked.text = (if (open) "–  " else "+  ") + getString(question)
        }
    }

    companion object {
        private const val SHOWN = "tourShown"

        private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

        fun shown(context: Context) = prefs(context).getBoolean(SHOWN, false)
    }
}
