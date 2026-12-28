package io.github.vipemee.frogtick.core

import org.json.JSONObject
import java.nio.ByteBuffer
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The full export: lists, templates and items as plain JSON (docs/FORMAT.md). Encrypted exports, written
 * up to 0.1.0-beta6 as `.ftx`, are still read: "FROGTICK1" | iterations (4) | salt (16) | nonce (12) | AES-256-GCM.
 * The key is PBKDF2-HMAC-SHA256 of the passphrase, 256 bits; all that comes before the nonce is authenticated.
 * Inside is the whole book as [Codec.book] writes it.
 */
object Backup {
    private const val FORMAT = "FrogTick export"
    private val MAGIC = "FROGTICK1".toByteArray()
    private val ID = Regex("[0-9a-f]{32}")

    /** The year 9999: a later time would leave no room for the changes made after it. */
    private const val LAST_TIME = 253_402_300_799_999L

    fun export(book: Book): String = Codec.content(book).put("format", FORMAT).toString(1)

    /** Made by an earlier version: [read] needs its passphrase. */
    fun isEncrypted(file: ByteArray): Boolean = file.size >= MAGIC.size && file.copyOf(MAGIC.size).contentEquals(MAGIC)

    /** Throws when [file] is not an export, or is damaged. */
    fun read(file: ByteArray): Book {
        val o = JSONObject(text(file).removePrefix("\uFEFF"))
        require(o.optString("format") == FORMAT) { "not a FrogTick export" }
        return checked(Codec.content(o, Book()))
    }

    /** The same for an encrypted one. Throws [javax.crypto.AEADBadTagException] on a wrong passphrase. */
    fun read(file: ByteArray, pass: CharArray): Book {
        val headSize = MAGIC.size + 4 + 16
        require(file.size > headSize && isEncrypted(file)) { "not an encrypted FrogTick export" }
        val iterations = ByteBuffer.wrap(file, MAGIC.size, 4).int
        require(iterations in 1..10_000_000) { "bad iteration count" }
        val salt = file.copyOfRange(MAGIC.size + 4, headSize)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pass, salt, iterations, 256)).encoded
        return checked(Codec.book(text(AesGcm.open(key, file.copyOfRange(headSize, file.size), file.copyOf(headSize)))))
    }

    /** Throws when it is not UTF-8. */
    private fun text(data: ByteArray) = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString()

    private fun Doc.times(): List<Long> =
        (listOf(name, category, categoryName, deleted, unshared, kept) + entries.values.flatMap { it.regs() }).map { it.stamp.at }

    /** Anyone may have written the file: refuses what could harm the lists already here. */
    private fun checked(book: Book): Book {
        book.docs.values.forEach { checked(it) }
        return book
    }

    internal fun checked(d: Doc): Doc {
        checkedId(d.id)
        d.times().forEach { checkedTime(it) }
        return d
    }

    internal fun checkedId(id: String) = id.also { require(ID.matches(it)) { "bad id" } }

    internal fun checkedTime(at: Long) = at.also { require(it in 0..LAST_TIME) { "bad time" } }

    /**
     * Adds the lists, templates and items of [from]; what exists on both sides is merged. New lists are
     * private. A list shared with a group here is left alone: its group keeps it up to date, and must not
     * receive what a file says.
     */
    fun restore(into: Book, from: Book) {
        from.categories.values.forEach { into.categories.putIfAbsent(it.id, it) }
        from.items.forEach { (k, v) ->
            into.itemTrash.remove(k)
            if (k !in into.items) into.items[k] = v.copy(stamp = into.tick())
        }
        from.itemTrash.forEach { (k, v) -> if (k !in into.items && k !in into.itemTrash) into.itemTrash[k] = v.copy(stamp = into.tick()) }
        (from.items.keys + from.itemTrash.keys).forEach { into.itemsGone.remove(it) }
        for (d in from.docs.values.filter { it.id !in into.groupOf }) {
            val here = into.docs[d.id]
            if (here == null && ID.matches(d.id)) into.imported.add(d.id)
            into.docs[d.id] = here?.merge(d) ?: d
            if (d.id in into.copyOf) into.touched.add(d.id)
            into.categories.getOrPut(d.category.value) { Category(d.category.value, d.categoryName.value) }
            if (d.id in from.purged) into.purged.add(d.id)
            into.clock = maxOf(into.clock, d.times().max())
        }
    }
}
