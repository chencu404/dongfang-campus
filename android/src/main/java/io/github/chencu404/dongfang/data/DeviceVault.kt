package io.github.chencu404.dongfang.data

import android.content.Context
import io.github.chencu404.dongfang.model.Power
import kotlinx.serialization.Serializable

/** A single atomic encrypted snapshot. No password, captcha, request or response body is serialized. */
internal class DeviceVault(context: Context, namespace: String = "campus") : Vault {
    private val store = SecureStore(context, namespace, Record.serializer())
    override fun read() = store.read()
    override fun write(record: Record) = store.write(record)
    override fun clear() = store.clear()
}

/** Exists only after the student asked to stay signed in. Kept apart from the snapshot, with a key of its own. */
@Serializable
internal class SavedLogin(val student: String, val password: String) {
    override fun toString() = "SavedLogin(<redacted>)"
}

internal fun deviceLogin(context: Context, namespace: String = "login"): Store<SavedLogin> =
    SecureStore(context, namespace, SavedLogin.serializer())

internal fun devicePower(context: Context, namespace: String = "power"): Store<Power> =
    SecureStore(context, namespace, Power.serializer())

internal object NoLogin : Store<SavedLogin> {
    override fun read(): SavedLogin? = null
    override fun write(value: SavedLogin) = error("no storage")
    override fun clear() {}
}
