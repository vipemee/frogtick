package io.github.vipemee.frogtick.core

import org.json.JSONObject
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest

/** The group folder, seen as relative paths. */
interface GroupFiles {
    /** Names directly under [folder] with a version tag; empty when the folder does not exist. */
    fun list(folder: String): List<Pair<String, String>>
    fun get(path: String): ByteArray
    fun put(path: String, data: ByteArray)
    /** No error when it already exists. */
    fun mkdir(folder: String)
}

/** Keys derived from the group (MLS exporter secret), one per epoch; old ones are kept to read old files. */
interface GroupKeys {
    val epoch: Long
    fun key(epoch: Long): ByteArray?
}

/** What this phone already read and wrote, so unchanged files are skipped. */
class SyncMemory(
    val seen: MutableMap<String, String> = HashMap(),
    val written: MutableMap<String, String> = HashMap(),
    /** Phone id (as in [Entry.actor]) to that person's member id in the group. */
    val people: MutableMap<String, String> = HashMap(),
)

class SyncReport(var received: Int = 0, var sent: Int = 0, var unreadable: Int = 0)

/**
 * Layout `objects/<docId>/<memberId>.bin`: each phone writes only its own copy of each shared document,
 * so uploads never conflict; reading merges all copies. File = epoch (8 bytes) | nonce (12) | AES-256-GCM, bound
 * to its group, path and epoch so that one file cannot be moved over another.
 *
 * pond-kit's files are next to it in `FrogTick/<groupId>/`: `config.bin` (group name and members, encrypted),
 * `keypackages/` (join requests) and `mls/` (key agreement messages).
 */
class ListSync(
    private val book: Book,
    private val groupId: String,
    private val files: GroupFiles,
    private val keys: GroupKeys,
    private val memory: SyncMemory,
    /** This phone's member id in the group, so others can show who did what. */
    private val member: String = "",
) {
    private val id = Regex("[0-9a-f]{32}")

    fun run(): SyncReport {
        val report = SyncReport()
        pull(report)
        push(report)
        return report
    }

    private fun aad(path: String, epoch: Long) = "$groupId/$path@$epoch".toByteArray()

    private fun pull(report: SyncReport) {
        for ((docId, _) in files.list("objects")) {
            if (!id.matches(docId)) continue
            for ((file, tag) in files.list("objects/$docId")) {
                val author = file.removeSuffix(".bin")
                if (author == book.memberId || !id.matches(author)) continue
                val path = "objects/$docId/$file"
                if (memory.seen[path] == tag) continue
                try {
                    val data = files.get(path)
                    val epoch = ByteBuffer.wrap(data, 0, 8).long
                    val key = keys.key(epoch)
                    if (key == null) {
                        report.unreadable++ // not marked seen: its author rewrites it for the new epoch
                        continue
                    }
                    val plain = AesGcm.open(key, data.copyOfRange(8, data.size), aad(path, epoch))
                    val json = JSONObject(String(plain))
                    val doc = Codec.doc(json)
                    require(doc.id == docId) { "document id does not match its folder" }
                    if (book.receive(doc, groupId)) report.received++
                    json.optString("member").takeIf { it.isNotEmpty() }?.let { memory.people[author] = it }
                    memory.seen[path] = tag
                } catch (e: IOException) {
                    throw e
                } catch (e: Exception) {
                    report.unreadable++ // damaged or forged: the other copies still count
                }
            }
        }
    }

    private fun push(report: SyncReport) {
        val mine = book.docs.values.filter { book.groupOf[it.id] == groupId }
        if (mine.isEmpty()) return
        val epoch = keys.epoch
        val key = keys.key(epoch) ?: return
        files.mkdir("objects")
        for (doc in mine) {
            val json = Codec.doc(doc).put("member", member).toString().toByteArray()
            // Rewritten after a change, and after a new epoch so that newcomers can read it.
            val mark = "$epoch:" + MessageDigest.getInstance("SHA-256").digest(json).joinToString("") { "%02x".format(it) }
            if (memory.written[doc.id] != mark) {
                val path = "objects/${doc.id}/${book.memberId}.bin"
                files.mkdir("objects/${doc.id}")
                val head = ByteBuffer.allocate(8).putLong(epoch).array()
                files.put(path, head + AesGcm.seal(key, json, aad(path, epoch)))
                memory.written[doc.id] = mark
                report.sent++
            }
            if (doc.unshared.value) book.makePrivate(doc.id)
        }
    }
}
