package io.github.chencu404.dongfang.data

import android.content.Context
import io.github.chencu404.dongfang.model.Personal
import io.github.chencu404.dongfang.model.Problem
import io.github.chencu404.dongfang.model.reject
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** File names and state use this digest, never the student number itself. */
internal fun ownerKey(student: String) = MessageDigest.getInstance("SHA-256")
    .digest("dongfang:${student.lowercase()}".toByteArray()).take(8).joinToString("") { "%02x".format(it) }

internal interface PersonalStores {
    fun open(owner: String): Store<Personal>
    fun clearAll()
}

internal class DevicePersonalStores(private val context: Context) : PersonalStores {
    override fun open(owner: String) = SecureStore(context, "$PREFIX$owner", Personal.serializer())
    override fun clearAll() {
        for (name in SecureStore.namespaces(context, PREFIX)) SecureStore(context, name, Personal.serializer()).clear()
        attachmentDir(context).deleteRecursively()
    }
    private companion object { const val PREFIX = "personal-" }
}

internal fun attachmentDir(context: Context) = File(context.noBackupFilesDir, "attachments")

/** Personal edits live apart from school data, so a sync can neither overwrite nor delay them. */
internal class PersonalRepository(
    private val stores: PersonalStores, private val io: CoroutineDispatcher = Dispatchers.IO
) {
    private val lock = Mutex()
    private var owner: String? = null
    private var store: Store<Personal>? = null
    private val mutable = MutableStateFlow(Personal())
    val state = mutable.asStateFlow()

    /** Null closes the current file. Data of the previous owner is dropped from memory first. */
    suspend fun open(next: String?) = withContext(io) {
        lock.withLock {
            if (next == owner && (next == null || store != null)) return@withLock
            owner = next
            store = null
            mutable.value = Personal()
            if (next == null) return@withLock
            val opened = stores.open(next)
            mutable.value = try { opened.read() ?: Personal() } catch (_: Exception) { reject(Problem.LOCAL) }
            store = opened
        }
    }

    suspend fun edit(change: (Personal) -> Personal) = withContext(io) {
        lock.withLock {
            // Without a readable file there is nothing safe to overwrite.
            val target = store ?: reject(Problem.LOCAL)
            val next = change(mutable.value)
            if (next == mutable.value) return@withLock
            try { target.write(next) } catch (_: Exception) { reject(Problem.LOCAL) }
            mutable.value = next
        }
    }

    suspend fun clearAll() = withContext(io) {
        lock.withLock {
            try { stores.clearAll() } catch (_: Exception) { reject(Problem.LOCAL) }
            owner = null
            store = null
            mutable.value = Personal()
        }
    }
}
