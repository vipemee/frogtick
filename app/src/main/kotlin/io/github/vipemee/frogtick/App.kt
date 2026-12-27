package io.github.vipemee.frogtick

import android.app.Application
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.vipemee.frogtick.core.Book
import io.github.vipemee.frogtick.core.Codec
import io.github.vipemee.frogtick.core.GroupFiles
import io.github.vipemee.frogtick.core.GroupKeys
import io.github.vipemee.frogtick.core.ListSync
import io.github.vipemee.frogtick.core.SyncMemory
import io.github.vipemee.pond.Cloud
import io.github.vipemee.pond.Confinement
import io.github.vipemee.pond.GroupGone
import io.github.vipemee.pond.GroupState
import io.github.vipemee.pond.Groups
import io.github.vipemee.pond.Invitation
import io.github.vipemee.pond.LoginFlow
import io.github.vipemee.pond.MurenaCloud
import io.github.vipemee.pond.PondLog
import org.json.JSONObject
import java.util.concurrent.Executors

const val ROOT_FOLDER = "FrogTick"
const val USER_AGENT = "FrogTick/0.1 (Android)"

open class App : Application() {
    lateinit var state: State
        private set

    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        PondLog.sink = { tag, message -> if (tag == "state") AppLog.state(message) else AppLog.write(tag, message) }
        state = State(this)
        if (state.account != null) state.schedule()
    }
}

val Context.state: State get() = (applicationContext as App).state

/**
 * Everything the screens share. [book] is only touched on the main thread; the network runs on one
 * background thread on a copy of it, and the result is merged back (merging is safe whatever
 * changed meanwhile).
 */
class State(private val context: Context) {
    private val bookFile = SecretFile(context, "book.bin")
    private val accountFile = SecretFile(context, "account.bin")
    private val groupsFile = SecretFile(context, "groups.bin")
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    val book: Book = bookFile.read()?.let { Codec.book(it) } ?: Book()

    @Volatile var account: LoginFlow.Account? = accountFile.read()?.let {
        val o = JSONObject(it)
        LoginFlow.Account(o.getString("server"), o.getString("login"), o.getString("password"))
    }
        private set

    /** Group states and what was already synced; only touched on the [io] thread once loaded. */
    private val groups = LinkedHashMap<String, GroupState>()
    private val memories = HashMap<String, SyncMemory>()
    private var joining: String? = null
    private var service: Groups? = null

    /** Copy for the screens, refreshed after each change. */
    class GroupView(val id: String, val name: String, val joined: Boolean, val isCreator: Boolean, val memberId: String, val members: List<Pair<String, String>>, val people: Map<String, String>, val invited: List<String>)

    @Volatile var views: List<GroupView> = emptyList()
        private set

    /** Messages for the user (a group that disappeared...). */
    val notices = ArrayList<String>()

    private val listeners = LinkedHashSet<() -> Unit>()

    /** The last removal, offered for cancelling on whichever screen shows until [Undo.until]. */
    class Undo(val message: String, val until: Long, val action: () -> Unit)

    var undo: Undo? = null

    fun offerUndo(message: String, action: () -> Unit) {
        undo = Undo(message, SystemClock.elapsedRealtime() + Setting.UNDO_S.get(context) * 1000L, action)
    }

    init {
        groupsFile.read()?.let { text ->
            val o = JSONObject(text)
            o.keys().forEach { id ->
                val g = o.getJSONObject(id)
                groups[id] = GroupState.fromJson(g.getJSONObject("state"))
                val memory = SyncMemory()
                fun fill(name: String, into: MutableMap<String, String>) {
                    val m = g.getJSONObject(name)
                    m.keys().forEach { into[it] = m.getString(it) }
                }
                fill("seen", memory.seen)
                fill("written", memory.written)
                fill("people", memory.people)
                memories[id] = memory
            }
        }
        publish()
        if (book.seedProvided(context.language)) persist()
    }

    fun listen(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun unlisten(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun changed() = listeners.toList().forEach { it() }

    /** Writes the lists without redrawing the screens. */
    fun persist() = bookFile.write(Codec.book(book))

    /** Saves after a change made on the main thread and refreshes the screens. */
    fun save() {
        persist()
        changed()
    }

    fun groupName(id: String?): String? = views.firstOrNull { it.id == id }?.name

    /** The animal of whoever last touched an entry: the same one as next to their name in the group. */
    fun animalOf(docId: String, actor: String): Int? {
        val group = views.firstOrNull { it.id == book.groupOf[docId] } ?: return null
        val member = if (actor == book.memberId) group.memberId else group.people[actor]
        return group.members.indexOfFirst { it.first == member }.takeIf { it >= 0 }
    }

    private fun persistGroups() {
        val o = JSONObject()
        groups.forEach { (id, s) ->
            val memory = memories.getOrPut(id) { SyncMemory() }
            o.put(
                id,
                JSONObject().put("state", s.toJson()).put("seen", JSONObject(memory.seen as Map<*, *>))
                    .put("written", JSONObject(memory.written as Map<*, *>)).put("people", JSONObject(memory.people as Map<*, *>)),
            )
        }
        groupsFile.write(o.toString())
    }

    private fun publish() {
        views = groups.values.map { s ->
            GroupView(
                s.groupId, s.name, s.joined, s.isCreator, s.memberId, s.members.map { it.id to it.account },
                HashMap(memories[s.groupId]?.people.orEmpty()),
                s.invites.filter { it.value.memberId == null }.keys.toList(),
            )
        }
    }

    /** Replaced in tests. */
    internal var connect: (LoginFlow.Account, Confinement) -> Cloud = { a, guard ->
        MurenaCloud(a.server, a.login, a.appPassword, guard, Setting.HTTP_TIMEOUT_S.get(context) * 1000L, USER_AGENT)
    }

    private fun cloud(a: LoginFlow.Account): Cloud {
        // Only the folders of groups this phone joined (or is asking to join) are reachable outside FrogTick/.
        val guard = Confinement(ROOT_FOLDER) { groups.values.filter { !it.isCreator }.map { it.folder } + listOfNotNull(joining) }
        return connect(a, guard)
    }

    private fun service(): Groups {
        service?.let { return it }
        val a = account ?: throw IllegalStateException("not signed in")
        return Groups(cloud(a), ROOT_FOLDER, "frogtick", { s ->
            groups[s.groupId] = s
            persistGroups()
        }).also { service = it }
    }

    /**
     * Runs a group operation in the background; [done] gets the result on the main thread.
     * One operation at a time.
     */
    fun <T> group(work: Session.() -> T, done: (Result<T>) -> Unit) {
        io.execute {
            val result = runCatching { Session(service()).work() }
            result.onFailure { AppLog.error("group", it) }
            publish()
            main.post {
                done(result)
                changed()
            }
        }
    }

    inner class Session(val service: Groups) {
        val account get() = this@State.account!!
        fun state(id: String) = groups.getValue(id)
        fun known(): Set<String> = groups.keys.toSet()

        fun create(name: String) {
            service.create(name, account.login)
        }

        fun join(invitation: Invitation) {
            joining = invitation.folder
            try {
                service.requestJoin(invitation)
            } finally {
                joining = null
            }
        }

        /** Puts the journal in this account's own FrogTick/logs folder, which no group can see. */
        fun sendLog(): String {
            val cloud = cloud(account)
            cloud.mkdir(ROOT_FOLDER)
            cloud.mkdir("$ROOT_FOLDER/logs")
            val path = "$ROOT_FOLDER/logs/${AppLog.fileName()}"
            cloud.put(path, AppLog.text().toByteArray())
            return path
        }

        fun drop(id: String) {
            groups.remove(id)?.let { service.forget(it) }
            memories.remove(id)
            persistGroups()
            main.post {
                book.leaveGroup(id)
                save()
            }
        }
    }

    /**
     * One round for every group: admit (creator), follow key changes, exchange lists.
     * [done] gets null on success. Only one round runs at a time: calls made meanwhile ask for a single
     * other one, so that slow networks do not pile rounds up, and are answered at its end. Main thread only.
     */
    fun sync(done: (Throwable?) -> Unit = {}) {
        if (account == null || views.isEmpty()) return done(null)
        waiting.add(done)
        if (syncing) {
            again = true
            return
        }
        syncing = true
        round()
    }

    private var syncing = false
    private var again = false
    private val waiting = ArrayList<(Throwable?) -> Unit>()

    private fun finished(served: List<(Throwable?) -> Unit>, failure: Throwable?) {
        syncing = again && account != null
        again = false
        // Signed out: nobody else will answer those who asked for another round.
        val callbacks = if (syncing) served else served + takeWaiting()
        if (syncing) round()
        callbacks.forEach { it(failure) }
    }

    private fun takeWaiting() = waiting.toList().also { waiting.clear() }

    private fun round() {
        val served = takeWaiting()
        val copy = Codec.book(book)
        io.execute {
            val before = Codec.book(copy).groupOf
            val snapshot = Codec.book(copy)
            var failure: Throwable? = null
            val gone = ArrayList<Pair<String, String>>()
            val fresh = HashMap<String, SyncMemory>()
            for (s in groups.values.toList()) {
                try {
                    val a = account ?: break
                    val service = service()
                    if (s.isCreator) service.approve(s)
                    service.refresh(s)
                    if (!s.joined) continue
                    val old = memories.getOrPut(s.groupId) { SyncMemory() }
                    val memory = SyncMemory(HashMap(old.seen), HashMap(old.written), HashMap(old.people))
                    ListSync(snapshot, s.groupId, Files(cloud(a), s.folder), Keys(s), memory, s.memberId).run()
                    fresh[s.groupId] = memory
                } catch (e: GroupGone) {
                    gone.add(s.groupId to s.name)
                } catch (e: Exception) {
                    AppLog.error("sync", e)
                    failure = e
                }
            }
            gone.forEach { (id, _) ->
                groups.remove(id)?.let { service?.forget(it) }
                memories.remove(id)
            }
            val result = Codec.book(snapshot)
            main.post {
                if (account == null) return@post finished(served, null) // signed out meanwhile
                // What this round received, and what it finished withdrawing.
                val received = Codec.book(result)
                received.docs.values.forEach { d ->
                    val g = received.groupOf[d.id] ?: before[d.id]
                    if (g != null && g in fresh) book.receive(d, g)
                    val withdrawn = d.id in before && d.id !in received.groupOf && d.unshared.value
                    if (withdrawn && book.docs[d.id]?.unshared?.value == true) book.makePrivate(d.id)
                }
                gone.forEach { (id, name) ->
                    book.leaveGroup(id)
                    notices.add(context.getString(R.string.group_gone, name))
                }
                bookFile.write(Codec.book(book))
                // Only once the lists are saved is it remembered that these files were read.
                io.execute {
                    fresh.forEach { (id, memory) -> if (id in groups) memories[id] = memory }
                    if (account != null) persistGroups()
                    publish()
                    main.post {
                        changed()
                        finished(served, failure)
                    }
                }
            }
        }
    }

    fun signedIn(a: LoginFlow.Account) {
        accountFile.write(JSONObject().put("server", a.server).put("login", a.login).put("password", a.appPassword).toString())
        account = a
        io.execute { service = null }
        schedule(replace = true)
        changed()
    }

    fun signOut() {
        val a = account ?: return
        account = null
        accountFile.delete()
        context.getSystemService(JobScheduler::class.java).cancel(JOB)
        views.forEach { book.leaveGroup(it.id) }
        io.execute {
            LoginFlow(Setting.HTTP_TIMEOUT_S.get(context) * 1000L, USER_AGENT).revoke(a)
            groups.clear()
            memories.clear()
            groupsFile.delete()
            service = null
            publish()
            main.post { changed() }
        }
        save()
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
