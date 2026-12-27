package io.github.vipemee.frogtick

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A small file encrypted with a key that never leaves the Android Keystore; written atomically. */
class SecretFile(context: Context, private val name: String) {
    private val file = AtomicFile(File(context.filesDir, name))

    private fun key(): SecretKey = synchronized(SecretFile::class.java) { loadOrCreate() }

    private fun loadOrCreate(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as SecretKey?)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    /** Null when there is nothing yet. Throws when the file cannot be decrypted: it is never overwritten blindly. */
    fun read(): String? {
        if (!file.baseFile.exists()) return null
        val data = file.readFully()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        cipher.updateAAD(name.toByteArray())
        return String(cipher.doFinal(data, 12, data.size - 12))
    }

    fun write(text: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(name.toByteArray())
        val data = cipher.iv + cipher.doFinal(text.toByteArray())
        val out = file.startWrite()
        try {
            out.write(data)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    fun delete() = file.delete()

    private companion object {
        const val ALIAS = "frogtick-files"
    }
}

/** Every tunable value (same rule as HopMap: a setting, not a constant). */
enum class Setting(val label: Int, val def: Int, val min: Int, val max: Int) {
    SYNC_SCREEN_S(R.string.set_sync_screen, 15, 3, 3600),
    SYNC_BACKGROUND_MIN(R.string.set_sync_background, 30, 15, 1440),
    HTTP_TIMEOUT_S(R.string.set_timeout, 20, 5, 300),
    SUGGESTIONS(R.string.set_suggestions, 5, 0, 30),
    EXPORT_ITERATIONS(R.string.set_iterations, 600_000, 100_000, 10_000_000),
    PASSPHRASE_MIN(R.string.set_passphrase_min, 8, 4, 64),
    LOGIN_POLL_S(R.string.set_login_poll, 2, 1, 60),
    LOGIN_ATTEMPTS(R.string.set_login_attempts, 90, 5, 1000),
    IMPORT_MAX_KB(R.string.set_import_max, 512, 16, 8192),
    UNDO_S(R.string.set_undo, 6, 2, 60),
    LOG_MAX_KB(R.string.set_log_max, 512, 32, 4096);

    fun get(context: Context): Int = prefs(context).getInt(name, def).coerceIn(min, max)

    fun set(context: Context, value: Int) = prefs(context).edit().putInt(name, value.coerceIn(min, max)).apply()

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
}
