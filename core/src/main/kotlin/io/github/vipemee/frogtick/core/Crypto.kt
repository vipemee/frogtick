package io.github.vipemee.frogtick.core

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object AesGcm {
    fun seal(key: ByteArray, plain: ByteArray, aad: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(aad)
        return iv + c.doFinal(plain)
    }

    fun open(key: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray {
        require(sealed.size >= 28) { "too short" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed, 0, 12))
        c.updateAAD(aad)
        return c.doFinal(sealed, 12, sealed.size - 12)
    }
}

/** Encrypted export file: "FROGTICK1" | iterations (4) | salt (16) | AES-256-GCM. */
object Backup {
    private val MAGIC = "FROGTICK1".toByteArray()

    private fun key(pass: CharArray, salt: ByteArray, iterations: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pass, salt, iterations, 256)).encoded

    fun export(book: Book, pass: CharArray, iterations: Int): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val head = MAGIC + ByteBuffer.allocate(4).putInt(iterations).array() + salt
        return head + AesGcm.seal(key(pass, salt, iterations), Codec.book(book).toByteArray(), head)
    }

    /** Throws on a wrong passphrase or a damaged file. */
    fun read(file: ByteArray, pass: CharArray): Book {
        val headSize = MAGIC.size + 4 + 16
        require(file.size > headSize && file.copyOf(MAGIC.size).contentEquals(MAGIC)) { "not a FrogTick export" }
        val iterations = ByteBuffer.wrap(file, MAGIC.size, 4).int
        require(iterations in 1..10_000_000) { "bad iteration count" }
        val salt = file.copyOfRange(MAGIC.size + 4, headSize)
        val plain = AesGcm.open(key(pass, salt, iterations), file.copyOfRange(headSize, file.size), file.copyOf(headSize))
        return Codec.book(String(plain))
    }

    /** Adds the lists, templates and items of [from]; what exists on both sides is merged. New lists are private. */
    fun restore(into: Book, from: Book) {
        from.categories.values.forEach { into.categories.putIfAbsent(it.id, it) }
        from.items.forEach { (k, v) ->
            into.itemTrash.remove(k)
            into.items.putIfAbsent(k, v)
        }
        from.itemTrash.forEach { (k, v) -> if (k !in into.items) into.itemTrash.putIfAbsent(k, v) }
        into.purged.addAll(from.purged)
        from.docs.values.forEach { d -> into.docs[d.id] = into.docs[d.id]?.merge(d) ?: d }
        into.clock = maxOf(into.clock, from.clock)
    }
}
