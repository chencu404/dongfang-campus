package io.github.chencu404.dongfang.data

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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A single atomic encrypted snapshot. No password, captcha, request or response body is serialized. */
internal class DeviceVault(context: Context, namespace: String = "campus") : Vault {
    init { require(namespace.matches(Regex("[a-z0-9-]{1,32}"))) }
    private val alias = "dongfang.$namespace.snapshot.v1"
    private val file = AtomicFile(File(context.noBackupFilesDir, "$namespace-v1.bin"))
    private val keys get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(create: Boolean): SecretKey {
        (keys.getKey(alias, null) as? SecretKey)?.let { return it }
        check(create)
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(
            alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return generator.generateKey()
    }

    override fun read(): Record? {
        val data = try {
            file.openRead().use { input ->
                check(input.channel.size() in 29L..4_194_304L)
                input.readBytes()
            }
        } catch (error: java.io.FileNotFoundException) {
            if (file.baseFile.exists()) throw error
            return null
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, data, 0, IV_SIZE))
        cipher.updateAAD(alias.toByteArray())
        val raw = cipher.doFinal(data, IV_SIZE, data.size - IV_SIZE)
        return try {
            Json.decodeFromString<Record>(raw.toString(Charsets.UTF_8))
        } finally {
            raw.fill(0)
        }
    }

    override fun write(record: Record) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        check(cipher.iv.size == IV_SIZE)
        cipher.updateAAD(alias.toByteArray())
        val raw = Json.encodeToString(record).toByteArray()
        val encrypted = try { cipher.doFinal(raw) } finally { raw.fill(0) }
        check(encrypted.size <= 4_194_304 - IV_SIZE)
        val out = file.startWrite()
        try {
            out.write(cipher.iv)
            out.write(encrypted)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    override fun clear() {
        file.delete()
        check(!file.baseFile.exists())
        val store = keys
        if (store.containsAlias(alias)) store.deleteEntry(alias)
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
