package io.github.vipemee.frogtick

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.vipemee.pond.Invitation
import io.github.vipemee.pond.UnknownAccount

/** Account, groups, invitations and members, with HopMap's steps and words. */
class GroupsActivity : AppCompatActivity() {
    private lateinit var page: Page
    private var invitations: List<Invitation> = emptyList()
    private var busy = false
    private var checked = false
    private val redraw: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = Page(this, getString(R.string.groups), back = true)
        page.onPull = ::refresh
    }

    override fun onStart() {
        super.onStart()
        state.listen(redraw)
        render()
        refresh()
    }

    override fun onStop() {
        state.unlisten(redraw)
        super.onStop()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun failed(e: Throwable) =
        toast(if (e is UnknownAccount) getString(R.string.unknown_account) else getString(R.string.error, e.message ?: e.javaClass.simpleName))

    /** Syncs, then looks for invitations; [done] once both ended. */
    private fun refresh(done: () -> Unit = {}) {
        if (state.account == null) return done()
        state.sync { error ->
            error?.let { toast(getString(R.string.sync_failed, it.message ?: it.javaClass.simpleName)) }
            if (state.account == null) return@sync done() // signed out meanwhile
            state.group({ service.invitations(known()) }) { r ->
                r.onSuccess {
                    invitations = it
                    checked = true
                }.onFailure { failed(it) }
                render()
                done()
            }
        }
    }

    /** One server operation with its result; buttons are ignored while it runs. */
    private fun <T> run(work: State.Session.() -> T, done: (T) -> Unit = {}) {
        if (busy) return
        busy = true
        toast(getString(R.string.working))
        state.group(work) { r ->
            busy = false
            r.onSuccess(done).onFailure { failed(it) }
            refresh()
        }
    }

    private fun render() {
        page.clear()
        val account = state.account
        if (account == null) {
            page.note(getString(R.string.sign_in_explain))
            page.button(getString(R.string.sign_in)) {
                ask(getString(R.string.sign_in), getString(R.string.server), "https://murena.io", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI) {
                    startActivity(Intent(this, LoginActivity::class.java).putExtra(LoginActivity.EXTRA_SERVER, it))
                }
            }
            return
        }
        page.note(getString(R.string.signed_in_as, account.login))
        if (invitations.isNotEmpty()) {
            page.heading(getString(R.string.invitations))
            for (i in invitations) {
                val join = button(getString(R.string.join)) {
                    run({ join(i) }) { invitations = invitations - i }
                }
                page.add(card(getString(R.string.invitation_from, i.inviter), end = join))
            }
        }
        if (checked && invitations.isEmpty()) page.note(getString(R.string.no_invitation))
        for (g in state.views) group(g)
        page.button(getString(R.string.create_group)) {
            ask(getString(R.string.create_group), getString(R.string.group_name)) { name ->
                if (name.isNotBlank()) run({ create(name) })
            }
        }
        page.button(getString(R.string.sync_now), outlined = true) { refresh() }
        page.button(getString(R.string.sign_out), outlined = true) {
            confirm(getString(R.string.sign_out_text), getString(R.string.sign_out)) {
                invitations = emptyList()
                state.signOut()
            }
        }
    }

    private fun group(g: State.GroupView) {
        page.heading(g.name.ifEmpty { getString(R.string.waiting_approval) })
        if (!g.joined) {
            page.note(getString(R.string.waiting_approval))
            page.button(getString(R.string.cancel), outlined = true) { run({ drop(g.id) }) }
            return
        }
        g.members.forEachIndexed { index, (id, login) ->
            val tags = listOfNotNull(
                getString(R.string.you).takeIf { id == g.memberId },
                getString(R.string.creator).takeIf { index == 0 },
            ).joinToString(", ")
            val exclude = if (!g.isCreator || id == g.memberId) null else button(getString(R.string.exclude), outlined = true) {
                confirm(getString(R.string.exclude_text, login), getString(R.string.exclude)) {
                    run({ service.remove(state(g.id), id) })
                }
            }
            page.add(card(login, tags, animal(index), exclude))
        }
        g.invited.forEach { page.note(getString(R.string.invited_waiting, it)) }
        if (g.isCreator) {
            page.button(getString(R.string.invite)) {
                ask(getString(R.string.invite), getString(R.string.invite_account), type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS) { who ->
                    if (who.isNotBlank()) run({ service.invite(state(g.id), who) }) { toast(getString(R.string.invited)) }
                }
            }
        }
        page.button(getString(R.string.verify), outlined = true) { verify(g) }
        if (g.isCreator) {
            page.button(getString(R.string.delete_group), outlined = true) {
                confirm(getString(R.string.leave_text), getString(R.string.delete_group)) {
                    run({
                        service.delete(state(g.id))
                        drop(g.id)
                    })
                }
            }
        } else {
            page.button(getString(R.string.leave_group), outlined = true) {
                confirm(getString(R.string.leave_text), getString(R.string.leave_group)) { run({ drop(g.id) }) }
            }
        }
    }

    private fun verify(g: State.GroupView) {
        run({ service.safetyNumbers(state(g.id)) to service.checkCode(state(g.id)) }) { (numbers, code) ->
            val lines = g.members.joinToString("\n\n") { (id, login) -> "$login\n${numbers[id] ?: "?"}" }
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.verify)
                .setMessage(getString(R.string.verify_explain) + "\n\n" + getString(R.string.check_code, code ?: "?") + "\n\n" + lines)
                .setPositiveButton(R.string.ok, null)
                .show()
        }
    }
}
