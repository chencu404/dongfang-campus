package io.github.chencu404.dongfang.tools

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import io.github.chencu404.dongfang.data.SecureStore
import io.github.chencu404.dongfang.data.attachmentDir
import io.github.chencu404.dongfang.model.Attachment
import io.github.chencu404.dongfang.model.Personal
import io.github.chencu404.dongfang.model.newId
import java.io.ByteArrayOutputStream
import java.io.File

/** Only copies placed in cache/share are ever exposed to other apps, and only through one-time grants. */
internal object Files {
    private const val LIMIT = 20L * 1024 * 1024
    private fun shareDir(context: Context) = File(context.cacheDir, "share").apply { mkdirs() }
    private fun uri(context: Context, file: File) =
        FileProvider.getUriForFile(context, context.packageName + ".share", file)
    private fun safeName(name: String) = name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trim('.', ' ').take(80).ifBlank { "文件" }

    fun prepare(context: Context, name: String, write: (File) -> Unit): File {
        // A shared copy is not needed for long; keep the folder from growing.
        shareDir(context).listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
        return File(shareDir(context), safeName(name)).also(write)
    }

    private fun launch(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) { false }

    fun share(context: Context, file: File, type: String): Boolean {
        val uri = uri(context, file)
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        return launch(context, Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    fun shareText(context: Context, text: String) = launch(context, Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))

    fun png(context: Context, name: String, bitmap: Bitmap) = prepare(context, name) { file ->
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    fun readText(context: Context, uri: Uri, limit: Int = 4_194_304): String? = readBytes(context, uri, limit.toLong())?.toString(Charsets.UTF_8)

    fun readBytes(context: Context, uri: Uri, limit: Long): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16_384)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                require(out.size() <= limit)
            }
            out.toByteArray()
        }
    }.getOrNull()

    fun readBitmap(context: Context, uri: Uri, side: Int = 2000): Bitmap? {
        val bytes = readBytes(context, uri, LIMIT) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > side) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    fun attach(context: Context, uri: Uri): Attachment? {
        val resolver = context.contentResolver
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull()
        val bytes = readBytes(context, uri, LIMIT) ?: return null
        val item = Attachment(newId(), safeName(name ?: "附件"), resolver.getType(uri) ?: "application/octet-stream")
        val dir = attachmentDir(context).apply { mkdirs() }
        return runCatching { File(dir, item.id).writeBytes(bytes); item }.getOrNull()
    }

    fun open(context: Context, item: Attachment): Boolean {
        val source = File(attachmentDir(context), item.id)
        if (!source.exists()) return false
        val copy = prepare(context, item.name) { source.copyTo(it, overwrite = true) }
        return launch(context, Intent(Intent.ACTION_VIEW).setDataAndType(uri(context, copy), item.type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    fun remove(context: Context, item: Attachment) { File(attachmentDir(context), item.id).delete() }

    /** Files no task refers to. Attachments of another account on this device cannot be told apart, so they count as used. */
    fun orphans(context: Context, personal: Personal, owner: String?): List<File> {
        if (owner == null || SecureStore.namespaces(context, "personal-").any { it != "personal-$owner" }) return emptyList()
        val used = personal.tasks.flatMap { it.files }.map { it.id }.toSet()
        return attachmentDir(context).listFiles().orEmpty().filter { it.name !in used }
    }

    fun shared(context: Context) = shareDir(context).listFiles().orEmpty().toList()
    fun clearShared(context: Context) = shared(context).forEach { it.delete() }
    fun background(context: Context) = File(context.filesDir, "background.jpg")
}
