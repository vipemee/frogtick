package io.github.vipemee.frogtick

import android.app.Activity
import android.app.Application
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import io.github.vipemee.frogtick.core.Book
import io.github.vipemee.frogtick.core.Codec
import io.github.vipemee.frogtick.core.GroupFiles
import io.github.vipemee.frogtick.core.GroupKeys
import io.github.vipemee.frogtick.core.Kind
import io.github.vipemee.frogtick.core.ListSync
import io.github.vipemee.frogtick.core.Names
import io.github.vipemee.frogtick.core.SyncMemory
import io.github.vipemee.pond.Cloud
import io.github.vipemee.pond.FileStorage
import io.github.vipemee.pond.GroupState
import io.github.vipemee.pond.GroupView
import io.github.vipemee.pond.Pond
import io.github.vipemee.pond.PondHost
import io.github.vipemee.pond.PondOwner
import io.github.vipemee.pond.PondStorage
import io.github.vipemee.pond.SecretFile
import io.github.vipemee.pond.SyncWork
import io.github.vipemee.pond.ui.card
import io.github.vipemee.pond.ui.label
import io.github.vipemee.pond.ui.sharedHeading
import org.json.JSONObject

const val KEY_ALIAS = "frogtick-files"

open class App : Application(), PondOwner {
    lateinit var state: State
        private set

    override val pond: Pond get() = state.pond

    protected open fun makeState() = State(this)

    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        state = makeState()
        if (pond.account != null) state.schedule()
    }
}

val Context.state: State get() = (applicationContext as App).state

/**
 * The lists, and how they plug into the account and groups of [pond]. [book] is only touched on the main
 * thread; each sync works in the background on a copy of it, and the result is merged back (merging is
 * safe whatever changed meanwhile).
 */
open class State(final override val context: Context) : PondHost() {
    private val bookFile = SecretFile(context, "book.bin", KEY_ALIAS)

    val book: Book = bookFile.read()?.let { Codec.book(it) } ?: Book()

    override val rootFolder get() = "FrogTick"
    override val linkScheme get() = "frogtick"
    override val userAgent get() = "FrogTick/0.1 (Android)"
    override val storage: PondStorage = FileStorage(context, KEY_ALIAS)
    override val httpTimeoutMs get() = Setting.HTTP_TIMEOUT_S.get(context) * 1000L
    override val loginPollMs get() = Setting.LOGIN_POLL_S.get(context) * 1000L
    override val loginAttempts get() = Setting.LOGIN_ATTEMPTS.get(context)
    override val joinCheckScreenMs get() = Setting.JOIN_SCREEN_S.get(context) * 1000L
    override val joinCheckClosedMs get() = Setting.JOIN_CLOSED_S.get(context) * 1000L

    override val syncsWithoutGroup get() = true
    override fun explain(e: Throwable) = MurenaBackup.explain(context, e)

    val backup = MurenaBackup(context)

    val pond = Pond(this)

    /** Per group, phone id (as in an entry's actor) to that person's member id. */
    private var people: Map<String, Map<String, String>> = pond.views.associate { it.id to memory(it.id).people }

    /** Messages for the user (a group that disappeared...). */
    val notices = ArrayList<String>()

    /** The last removal, offered for cancelling on whichever screen shows until [Undo.until]. */
    class Undo(val message: String, val until: Long, val action: () -> Unit)

    var undo: Undo? = null

    fun offerUndo(message: String, action: () -> Unit) {
        undo = Undo(message, SystemClock.elapsedRealtime() + Setting.UNDO_S.get(context) * 1000L, action)
    }

    init {
        // A group this phone no longer has anything of: its lists would wait for it for ever.
        val lost = book.groupOf.values.toSet().filterNot { pond.keeps(it) }.onEach { book.leaveGroup(it) }
        if (book.seedProvided(context.language) || lost.isNotEmpty()) persist()
    }

    /** Writes the lists without redrawing the screens. */
    fun persist() = bookFile.write(Codec.book(book))

    /** Saves after a change made on the main thread, refreshes the screens, and syncs once the user pauses. */
    fun save() {
        persist()
        pond.changed()
        main.removeCallbacks(syncSoon)
        if (pond.account != null) main.postDelayed(syncSoon, Setting.SYNC_CHANGE_S.get(context) * 1000L)
    }

    private val main = Handler(Looper.getMainLooper())
    private val syncSoon = Runnable { pond.sync() }

    /** The list is in a group on another phone of this account, not on this one. */
    fun isCopy(docId: String): Boolean = docId in book.copyOf

    fun group(id: String?): GroupView? = pond.views.firstOrNull { it.id == id }

    fun groupName(id: String?): String? = group(id)?.name

    /** Its list goes on here like without a network, until this phone signs in again to the account that is in the group. */
    fun isPaused(docId: String): Boolean = book.groupOf[docId]?.let { groupName(it) == null } == true

    /** The animal of whoever last touched an entry: the same one as next to their name in the group. */
    fun animalOf(docId: String, actor: String): Int? {
        val group = pond.views.firstOrNull { it.id == book.groupOf[docId] } ?: return null
        val member = if (actor == book.memberId) group.memberId else people[group.id]?.get(actor)
        return group.members.indexOfFirst { it.id == member }.takeIf { it >= 0 }
    }

    /** Puts the journal in this account's own FrogTick/logs folder, which no group can see. */
    fun sendLog(cloud: Cloud): String {
        cloud.mkdir(rootFolder)
        cloud.mkdir("$rootFolder/logs")
        val path = "$rootFolder/logs/${AppLog.fileName()}"
        cloud.put(path, AppLog.text().toByteArray())
        return path
    }

    override fun log(tag: String, message: String) = if (tag == "state") AppLog.state(message) else AppLog.write(tag, message)

    override fun failed(where: String, e: Throwable) = AppLog.error(where, e)

    override fun signedIn() {
        backup.signedIn()
        schedule(replace = true)
    }

    /** The lists still belong to their groups, which are only paused. */
    override fun signedOut(groups: List<GroupView>) {
        backup.signedOut()
        main.removeCallbacks(syncSoon)
        context.getSystemService(JobScheduler::class.java).cancel(JOB)
    }

    override val groupColors get() = true

    /** What the group shares, by name; a tap opens it. */
    override fun groupRows(activity: Activity, group: GroupView): List<View> {
        if (!group.joined) return emptyList()
        fun rows(kind: Kind, what: Int) = book.visible(kind).filter { book.groupOf[it.id] == group.id && !it.unshared.value }
            .sortedBy { Names.key(it.name.value) }
            .map { d -> activity.card(d.name.value, activity.getString(what)) { DocActivity.open(activity, d.id) } }
        val shared = rows(Kind.LIST, R.string.shared_list) + rows(Kind.TEMPLATE, R.string.shared_template)
        return listOf(activity.sharedHeading()) + shared.ifEmpty { listOf(activity.label(activity.getString(R.string.shared_nothing), muted = true)) }
    }

    override fun groupGone(group: GroupView, left: Boolean) {
        // Another account of this phone may still be in it.
        if (!pond.keeps(group.id)) book.leaveGroup(group.id)
        if (!left) notices.add(context.getString(R.string.group_gone, group.name))
        persist()
    }

    /** What was already read from a group and written to it. */
    private fun memory(groupId: String) = SyncMemory().also { memory ->
        val o = pond.data(groupId) ?: return@also
        fun fill(name: String, into: MutableMap<String, String>) =
            o.optJSONObject(name)?.let { m -> m.keys().forEach { into[it] = m.getString(it) } }
        fill("seen", memory.seen)
        fill("written", memory.written)
        fill("people", memory.people)
    }

    override fun syncWork() = object : SyncWork {
        private val text = Codec.book(book)
        private val copy by lazy { Codec.book(text) }
        private var before: Map<String, String>? = null
        private val fresh = HashMap<String, SyncMemory>()
        private val saving = backup.Round(pond.views.mapTo(HashSet()) { it.id }, rootFolder)

        override fun exchange(session: Pond.Session, group: GroupState) {
            if (before == null) before = HashMap(copy.groupOf)
            val memory = memory(group.groupId)
            ListSync(copy, group.groupId, Files(session.cloud, group.folder), Keys(group), memory, group.memberId).run()
            fresh[group.groupId] = memory
        }

        /** After the groups, with what they brought. */
        override fun own(session: Pond.Session) = saving.run(session, copy)

        override fun merge() {
            before?.let { mergeGroups(it) }
            saving.merge(book, ::persist)
        }

        /** What this round received, and what it finished withdrawing. */
        private fun mergeGroups(before: Map<String, String>) {
            copy.docs.values.forEach { d ->
                val g = copy.groupOf[d.id] ?: before[d.id]
                if (g != null && g in fresh) book.receive(d, g)
                val withdrawn = d.id in before && d.id !in copy.groupOf && d.unshared.value
                if (withdrawn && book.docs[d.id]?.unshared?.value == true) book.makePrivate(d.id)
            }
            people = people + fresh.mapValues { it.value.people }
            persist()
        }

        /** Only once the lists are saved is it remembered that these files were read. */
        override fun remember(session: Pond.Session) = fresh.forEach { (id, memory) ->
            pond.setData(
                id,
                JSONObject().put("seen", JSONObject(memory.seen as Map<*, *>)).put("written", JSONObject(memory.written as Map<*, *>))
                    .put("people", JSONObject(memory.people as Map<*, *>)),
            )
        }
    }

    /** Replacing a job that is running cancels it, so an existing one is kept unless asked. */
    fun schedule(replace: Boolean = false) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (!replace && scheduler.getPendingJob(JOB) != null) return
        val job = JobInfo.Builder(JOB, ComponentName(context, SyncJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(Setting.SYNC_BACKGROUND_MIN.get(context) * 60_000L)
            .setPersisted(true)
            .build()
        scheduler.schedule(job)
    }

    private class Files(private val cloud: Cloud, private val base: String) : GroupFiles {
        override fun list(folder: String) = cloud.list("$base/$folder").map { it.name to it.tag }
        override fun get(path: String) = cloud.get("$base/$path")
        override fun put(path: String, data: ByteArray) = cloud.put("$base/$path", data)
        override fun mkdir(folder: String) = cloud.mkdir("$base/$folder")
    }

    private class Keys(private val s: GroupState) : GroupKeys {
        override val epoch get() = s.epoch
        override fun key(epoch: Long) = s.keys[epoch]
    }

    private companion object {
        const val JOB = 1
    }
}
