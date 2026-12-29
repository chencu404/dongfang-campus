package io.github.chencu404.dongfang.data

import android.content.Context

/** A single atomic encrypted snapshot. No password, captcha, request or response body is serialized. */
internal class DeviceVault(context: Context, namespace: String = "campus") : Vault {
    private val store = SecureStore(context, namespace, Record.serializer())
    override fun read() = store.read()
    override fun write(record: Record) = store.write(record)
    override fun clear() = store.clear()
}
