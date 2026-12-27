package io.github.vipemee.frogtick

import android.content.Context
import io.github.vipemee.frogtick.core.Book
import io.github.vipemee.frogtick.core.Saved
import io.github.vipemee.frogtick.core.SavedFile
import io.github.vipemee.frogtick.core.SavedSync
import io.github.vipemee.frogtick.core.SavedTooLarge
import io.github.vipemee.frogtick.core.SavedUnreadable
import io.github.vipemee.frogtick.core.absorb
import io.github.vipemee.pond.Cloud
import io.github.vipemee.pond.Pond
import io.github.vipemee.pond.SecretFile
import org.json.JSONObject
import java.io.IOException

/**
 * The backup in the user's own Murena space, not end-to-end encrypted ([Saved]). Nothing is read there or sent
 * before the user was told so: by the sign-in text, or by a question ([question]) when they had signed in before
 * the app did this, or when their lists were last saved in another account. Main thread only, but for [Round].
 */
class MurenaBackup(private val context: Context) {
    private val file = SecretFile(context, "backup.bin", KEY_ALIAS)

    /** The account that holds the lists of this phone, as [Pond.Session.accountKey]. */
    private var account: String? = null
    /** The user signed in after reading what is saved there. */
    private var told = false
    /** The user does not want it in this account. */
    private var refused: String? = null
    /** Of the last round, see [SavedSync]. */
    private var tag: String? = null
    private var mark: String? = null

    /** Found by the last round: this account waits for the user's answer. */
    private var asking: String? = null
    /** Why the last round could not save. */
    private var problem: String? = null

    init {
        // Unreadable: as if nothing had been said, so the user is asked again.
        runCatching { file.read() }.getOrNull()?.let { JSONObject(it) }?.let { o ->
            fun text(name: String) = o.optString(name).ifEmpty { null }
            account = text("account")
            told = o.optBoolean("told")
            refused = text("refused")
            tag = text("tag")
            mark = text("mark")
        }
    }

    private fun save() = file.write(
        JSONObject().put("account", account).put("told", told).put("refused", refused).put("tag", tag).put("mark", mark).toString(),
    )

    enum class Question { FIRST_TIME, OTHER_ACCOUNT }

    /** What to ask, once per sign-in unless the user comes back to it ([again]). */
    fun question(again: Boolean = false): Question? {
        val key = asking ?: return null
        if (key == refused && !again) return null
        return if (account == null) Question.FIRST_TIME else Question.OTHER_ACCOUNT
    }

    fun answer(yes: Boolean) {
        val key = asking ?: return
        if (yes) allow(key) else refused = key
        save()
    }

    private fun allow(key: String) {
        account = key
        refused = null
        asking = null
        tag = null
        mark = null
    }

    fun signedIn() {
        told = true
        forget()
    }

    fun signedOut() {
        told = false
        forget()
    }

    private fun forget() {
        asking = null
        problem = null
        save()
    }

    /** For whoever taps the account icon. */
    fun words(): String = when {
        asking != null -> context.getString(R.string.backup_off)
        problem != null -> context.getString(R.string.backup_failed, problem)
        mark != null -> context.getString(R.string.backup_on)
        else -> context.getString(R.string.backup_soon)
    }

    /** The part of one round of [Pond.sync]. */
    inner class Round(private val groups: Set<String>, private val root: String) {
        private val known = account
        private val maySave = told
        private val before = tag to mark
        private val limit = Setting.BACKUP_MAX_MB.get(context) * 1024 * 1024
        private var key: String? = null
        private var ask = false
        private var after = before
        private var failure: Throwable? = null
        private var saved: Saved? = null

        /** In the background, with a [book] nobody else uses. */
        fun run(session: Pond.Session, book: Book) {
            try {
                val key = session.accountKey.also { key = it }
                ask = !(known == key || known == null && maySave)
                if (ask) return
                val sync = SavedSync(book, groups, RemoteFile(session.cloud, root, limit), before.first.takeIf { known == key }, before.second, limit)
                saved = sync.run()
                after = sync.tag to sync.mark
            } catch (e: Exception) {
                failure = e
                throw e
            }
        }

        /** On the main thread. [keep] writes the lists: only then is it remembered that the backup was read. */
        fun merge(book: Book, keep: () -> Unit) {
            val key = key
            val failure = failure
            if (key != null && failure == null) {
                if (ask) {
                    if (account != key) asking = key // else answered meanwhile
                    return
                }
                saved?.let {
                    book.absorb(it)
                    keep()
                }
                if (account != key) allow(key)
                val changed = tag to mark != after || known != key
                tag = after.first
                mark = after.second
                problem = null
                if (changed) save()
            } else if (failure != null) {
                problem = explain(context, failure) ?: failure.message ?: failure.javaClass.simpleName
            }
        }
    }

    /** Its name says what it is to whoever finds it in their files. No group folder can have the name of its folder. */
    private class RemoteFile(private val cloud: Cloud, private val root: String, private val maxBytes: Int) : SavedFile {
        private val folder = "$root/backup"
        private val path = "$folder/$NAME"

        override fun tag(): String? {
            val found = cloud.list(folder).firstOrNull { it.name == NAME }
            if (found == null) {
                cloud.checkAccount() // an account the server does not show is not one without a backup
                return null
            }
            return found.tag.ifEmpty { throw IOException("the server tells no version of the backup") }
        }

        /** The folder may be one that somebody else shared under this name, or that the user shared. */
        override fun read(): ByteArray {
            cloud.checkOwn(path)
            return cloud.get(path, maxBytes)
        }

        override fun write(data: ByteArray, tag: String?): String? {
            if (tag == null) {
                cloud.mkdir(root)
                cloud.mkdir(folder)
            }
            cloud.checkOwn(path)
            return try {
                cloud.putIf(path, data, tag)
            } catch (e: Cloud.Changed) {
                throw SavedFile.Changed()
            }
        }
    }

    companion object {
        const val NAME = "frogtick-backup.json"

        fun explain(context: Context, e: Throwable): String? = when (e) {
            is SavedUnreadable -> context.getString(if (e.newer) R.string.backup_newer else R.string.backup_damaged)
            is SavedTooLarge, is Cloud.TooLarge -> context.getString(R.string.backup_too_large)
            is Cloud.NotOwn -> context.getString(R.string.backup_not_own)
            is SavedFile.Changed -> context.getString(R.string.backup_changed)
            else -> null
        }
    }
}
