package io.github.vipemee.frogtick

import android.content.DialogInterface
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import io.github.vipemee.frogtick.core.Kind
import io.github.vipemee.pond.Confinement
import io.github.vipemee.pond.LoginFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.time.Duration

/** The backup in the user's own Murena space, and the signs that tell about it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class MurenaBackupTest : PhoneTest() {
    private val server = MemoryServer()
    private fun saved(user: String) = server.files["$user:FrogTick/backup/${MurenaBackup.NAME}"]?.let { String(it) }

    private fun State.list(name: String, vararg items: String) =
        book.create(Kind.LIST, name, "shopping").id.also { l -> items.forEach { book.add(l, it) } }
    private fun State.lists() = book.visible(Kind.LIST).map { it.name.value }.sorted()

    /** Signed in by a version that did not save anything there. */
    private fun signedInBefore(folder: String, login: String) =
        started(folder, server, Kept().apply { account = LoginFlow.Account("https://127.0.0.1:1", login, "secret") })

    private fun State.failsToSync(): String? {
        var said: String? = null
        var ended = false
        pond.sync {
            said = it?.let { e -> explain(e) ?: e.message }
            ended = true
        }
        waitFor { ended }
        return said
    }

    @Test fun aNewPhoneGetsTheListsBackWithoutAnyGroup() {
        val old = started("old", server, Kept())
        old.list("Week", "Milk")
        old.save()
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMinutes(1))
        assertTrue("signed out, nothing leaves the phone", server.files.isEmpty())
        old.signIn("alice")
        old.syncNow()
        assertTrue("Milk" in saved("alice")!!)
        val new = started("new", server, Kept()).signIn("alice")
        assertTrue(new.lists().isEmpty())
        new.syncNow()
        assertEquals(listOf("Week"), new.lists())
        assertEquals(3, new.book.visible(Kind.TEMPLATE).size)
        assertEquals("Your lists, templates and items are saved in Murena (FrogTick/backup).", new.backup.words())
        // A change is sent by itself a few seconds later, and once only.
        new.list("Later")
        repeat(3) { new.save() }
        val before = saved("alice")
        idle()
        assertEquals(before, saved("alice"))
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))
        waitFor { "Later" in saved("alice")!! }
        old.syncNow()
        assertEquals(listOf("Later", "Week"), old.lists())
        old.signOut()
        assertEquals("they stay on the phone", listOf("Later", "Week"), old.lists())
    }

    @Test fun nothingIsSentBeforeTheNoticeIsAnswered() {
        val phone = signedInBefore("alice", "alice")
        val group = phone.now { create("Family") }
        phone.book.share(phone.list("Shared", "Milk"), group)
        phone.list("Week", "Bread")
        phone.save()
        assertNull(phone.backup.question())
        phone.syncNow()
        assertNull(saved("alice"))
        assertEquals(MurenaBackup.Question.FIRST_TIME, phone.backup.question())
        phone.backup.answer(yes = false)
        phone.syncNow()
        assertNull(saved("alice"))
        assertNull("not asked again by itself", phone.backup.question())
        assertEquals("Your lists are not saved in Murena.", phone.backup.words())
        assertEquals(MurenaBackup.Question.FIRST_TIME, phone.backup.question(again = true))
        phone.backup.answer(yes = true)
        phone.syncNow()
        assertTrue("Bread" in saved("alice")!!)
        assertTrue("a copy of the shared list too", "Milk" in saved("alice")!!)
        assertNull(phone.backup.question(again = true))
    }

    @Test fun theNoticeIsShownOnTheMainScreen() {
        app.cloud = server.cloud("alice", Confinement("FrogTick") { emptyList() })
        app.state.pond.signedIn(LoginFlow.Account("https://127.0.0.1:1", "alice", "secret"))
        app.state.backup.signedOut() // as if signed in before this version
        app.state.list("Week")
        app.state.syncNow()
        val screen = open<MainActivity>()
        fun button(which: Int) = latestDialog().getButton(which)
        val said = texts(latestDialog().window!!.decorView).joinToString("\n")
        assertTrue(said, "Murena could technically read them" in said && "shared with a group" in said)
        button(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()
        assertFalse(latestDialog().isShowing)
        app.state.syncNow()
        assertNull(saved("alice"))
        assertFalse(latestDialog().isShowing)
        // The account sign brings it back.
        sign(screen.window.decorView, "Murena account connected").performClick()
        assertTrue(latestDialog().isShowing)
        button(DialogInterface.BUTTON_POSITIVE).performClick()
        waitFor { saved("alice") != null }
    }

    @Test fun anotherAccountOnlyGetsTheListsWhenTheUserSaysSo() {
        val phone = started("phone", server, Kept()).signIn("alice")
        phone.list("Mine")
        val group = phone.now { create("Family") }
        val shared = phone.book.share(phone.list("Of the family"), group)
        phone.syncNow()
        val other = started("other", server, Kept()).signIn("eve")
        other.list("Of eve")
        other.syncNow()
        phone.signOut()
        phone.signIn("eve")
        phone.syncNow()
        assertFalse("Mine" in saved("eve")!!)
        assertEquals(listOf("Mine", "Of the family"), phone.lists())
        assertEquals(MurenaBackup.Question.OTHER_ACCOUNT, phone.backup.question())
        phone.backup.answer(yes = true)
        phone.syncNow()
        assertTrue("Mine" in saved("eve")!!)
        assertFalse("Of the family" in saved("eve")!!)
        assertFalse(shared in saved("eve")!!)
        assertEquals(listOf("Mine", "Of eve", "Of the family"), phone.lists())
        assertFalse("Of eve" in saved("alice")!!)
        // Back in the first one: asked again, as the lists of the second are here now.
        phone.signOut()
        phone.signIn("alice")
        phone.syncNow()
        assertEquals(MurenaBackup.Question.OTHER_ACCOUNT, phone.backup.question())
        assertFalse("Of eve" in saved("alice")!!)
    }

    @Test fun theSameAccountGoesOnWithoutAQuestion() {
        val phone = started("phone", server, Kept()).signIn("alice")
        phone.list("Mine")
        phone.syncNow()
        phone.signOut()
        phone.list("Meanwhile")
        phone.signIn("alice")
        phone.syncNow()
        assertNull(phone.backup.question(again = true))
        assertTrue("Meanwhile" in saved("alice")!!)
    }

    @Test fun aBackupThatCannotBeUsedIsLeftAloneAndTheUserIsTold() {
        val key = "alice:FrogTick/backup/${MurenaBackup.NAME}"
        val phone = started("phone", server, Kept()).signIn("alice")
        phone.list("Secret")
        AppLog.clear()
        for ((file, words) in listOf("{\"half" to "cannot be read", """{"format":"FrogTick backup","v":9,"private":["Secret"]}""" to "newer version")) {
            server.files[key] = file.toByteArray()
            val said = phone.failsToSync()!!
            assertTrue(said, words in said)
            assertTrue(phone.backup.words().startsWith("The last backup did not work: ") && words in phone.backup.words())
            assertEquals(file, saved("alice"))
        }
        server.files.remove(key)
        server.lent.add("alice")
        assertTrue("shared with someone" in phone.failsToSync()!!)
        assertNull(saved("alice"))
        server.lent.clear()
        phone.syncNow()
        assertTrue("Secret" in saved("alice")!!)
        assertFalse("no content in the journal", "Secret" in AppLog.text())
    }

    @Test fun theCopyOfASharedListTellsNothingOfTheGroupAndDoesNotReachIt() {
        val alice = started("alice", server, Kept()).signIn("alice")
        val bob = started("bob", server, Kept()).signIn("bob")
        val id = alice.now { create("The Smiths") }
        alice.now { invite(id, "bob") }
        bob.now { join(invitations().single()) }
        alice.syncNow()
        bob.syncNow()
        val doc = alice.book.share(alice.list("Week", "Milk"), id)
        alice.syncNow()
        bob.syncNow()
        bob.syncNow()
        for (user in listOf("alice", "bob")) {
            assertTrue("Milk" in saved(user)!!)
            for (word in listOf(id, "Smiths", "alice", "bob", "secret") + alice.pond.views.single().members.map { it.id }) assertFalse(word, word in saved(user)!!)
        }
        // Bob's new phone is not in the group: a private copy, which goes its own way.
        val new = started("bob2", server, Kept()).signIn("bob")
        new.syncNow()
        val copy = new.book.visible(Kind.LIST).single().id
        assertTrue(new.isCopy(copy) && new.book.groupOf.isEmpty())
        new.book.add(copy, "Surprise")
        new.syncNow()
        bob.syncNow()
        alice.syncNow()
        for (s in listOf(alice, bob)) assertEquals(listOf("Milk"), s.book.docs.getValue(doc).active().map { it.name.value })
    }

    private fun sign(root: View, description: String) = all(root, ImageView::class.java).single { it.contentDescription == description }

    @Test fun theSignsTellWhetherOneIsSignedInAndInAGroup() {
        app.cloud = server.cloud("alice", Confinement("FrogTick") { emptyList() })
        val screen = open<MainActivity>()
        val root = screen.window.decorView
        fun says(description: String): String {
            ShadowToast.reset()
            val view = sign(root, description)
            assertTrue(view.isClickable && view.isFocusable)
            view.performClick()
            return ShadowToast.getTextOfLatestToast()
        }
        assertTrue("on this phone only" in says("Not connected to Murena"))
        assertTrue("You are in no group." in says("In no group"))
        app.state.pond.signedIn(LoginFlow.Account("https://127.0.0.1:1", "alice", "secret"))
        idle()
        assertTrue("connected (alice). Your lists are not saved in Murena yet." in says("Murena account connected"))
        app.state.syncNow()
        assertTrue("are saved in Murena" in says("Murena account connected"))
        assertTrue("You are in no group." in says("In no group"))
        app.state.now { create("Family") }
        assertTrue(says("In a group").startsWith("Group: Family."))
        app.state.signOut()
        idle()
        sign(root, "Not connected to Murena")
        sign(root, "In no group")
    }

    @Test fun joiningIsNotBeingInTheGroup() {
        val alice = started("alice", server, Kept()).signIn("alice")
        val id = alice.now { create("Family") }
        alice.now { invite(id, "bob") }
        app.cloud = null
        val pond = app.state.pond
        app.cloud = server.cloud("bob", Confinement("FrogTick") { pond.views.map { it.folder } + id })
        pond.signedIn(LoginFlow.Account("https://127.0.0.1:1", "bob", "secret"))
        app.state.now { join(invitations().single()) }
        val root = open<MainActivity>().window.decorView
        sign(root, "In no group").performClick()
        assertEquals("Joining the group: the content comes by itself as soon as the phone of its creator is on and connected.", ShadowToast.getTextOfLatestToast())
    }

    @Test fun theMenuOpensTheTourAndAbout() {
        val screen = open<MainActivity>()
        shadowOf(screen).nextStartedActivity // the tour of the first start
        val menu = android.widget.PopupMenu(screen, screen.window.decorView).menu
        screen.onCreateOptionsMenu(menu)
        val items = (0 until menu.size()).map { menu.getItem(it) }
        assertEquals(listOf("Account and groups", "Settings", "Guided tour", "About"), items.map { it.title.toString() })
        screen.onOptionsItemSelected(items[2])
        assertEquals(TourActivity::class.java.name, shadowOf(screen).nextStartedActivity.component!!.className)
        screen.onOptionsItemSelected(items[3])
        val said = texts(latestDialog().window!!.decorView).joinToString("\n")
        assertTrue(said, "Version: ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})" in said && "AGPLv3" in said)
    }

    @Config(qualifiers = "fr-night")
    @Test fun allOfItInFrench() {
        app.cloud = server.cloud("alice", Confinement("FrogTick") { emptyList() })
        app.state.pond.signedIn(LoginFlow.Account("https://127.0.0.1:1", "alice", "secret"))
        app.state.backup.signedOut()
        app.state.syncNow()
        val root = open<MainActivity>().window.decorView
        assertTrue(texts(latestDialog().window!!.decorView).any { "Murena pourrait techniquement les lire" in it && "listes partagées" in it })
        sign(root, "Compte Murena connecté")
        sign(root, "Dans aucun groupe")
        val settings = open<SettingsActivity>().window.decorView
        assertTrue(listOf("Exporter les modèles", "Rétablir les modèles", "Afficher les réglages avancés").all { it in texts(settings) })
    }

    @Config(qualifiers = "fr")
    @Test fun theTourSaysWhatIsSavedAndWhoCouldReadIt() {
        val tour = Robolectric.buildActivity(TourActivity::class.java).setup().get()
        val root = tour.window.decorView
        val said = StringBuilder()
        repeat(5) {
            said.append(texts(root).joinToString("\n"))
            all(root, TextView::class.java).firstOrNull { it.text.toString() == "Suivant" }?.performClick()
        }
        val all = said.toString()
        for (words in listOf(
            "Des listes par magasin", "peuvent être perdus", "que vous soyez dans un groupe ou non", "Murena pourrait techniquement la lire",
            "Oui, techniquement, pour ce qui y est sauvegardé", "comparer les numéros de sécurité",
        )) assertTrue(words, words in all)
        for (words in listOf("Une erreur se rattrape", "Jamais demandés", "Android", "à partir de la version beta10", "uniquement sur le téléphone")) assertFalse(words, words in all)
        assertEquals(0, ShadowDialog.getShownDialogs().size)
    }
}
