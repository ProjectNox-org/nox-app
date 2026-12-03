package tachiyomi.source.local.io

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

object PdfCoverHelper {
    private val PDF_MAGIC = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D) // %PDF-

    fun isValidPdfHeader(header: ByteArray): Boolean {
        if (header.size < PDF_MAGIC.size) return false
        for (i in PDF_MAGIC.indices) {
            if (header[i] != PDF_MAGIC[i]) return false
        }
        return true
    }

    fun getPageCount(context: Context, uri: Uri): Int? {
        return openRenderer(context, uri)?.use { session -> session.renderer.pageCount }
    }

    fun renderCoverStream(context: Context, uri: Uri, maxSidePx: Int = 720): InputStream? {
        return try {
            openRenderer(context, uri)?.use { session ->
                if (session.renderer.pageCount <= 0) return null
                session.renderer.openPage(0).use { page ->
                    val srcW = page.width.coerceAtLeast(1)
                    val srcH = page.height.coerceAtLeast(1)
                    val scale = minOf(maxSidePx.toFloat() / maxOf(srcW, srcH), 2.5f).coerceAtLeast(0.1f)
                    val dstW = (srcW * scale).toInt().coerceAtLeast(1)
                    val dstH = (srcH * scale).toInt().coerceAtLeast(1)
                    val bitmap = createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
                    try {
                        Canvas(bitmap).drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val out = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                        ByteArrayInputStream(out.toByteArray())
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        } catch (e: SecurityException) {
            logcat(LogPriority.WARN, e) { "Password-protected PDF cannot render cover: $uri" }
            null
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e) { "Failed rendering PDF cover for $uri" }
            null
        }
    }

    internal class Session(
        val pfd: ParcelFileDescriptor,
        val renderer: PdfRenderer,
        private val tempFile: File?,
    ) : java.io.Closeable {
        override fun close() {
            runCatching { renderer.close() }
            runCatching { pfd.close() }
            tempFile?.delete()
        }
    }

    internal fun openRenderer(context: Context, uri: Uri): Session? {
        var directPfd: ParcelFileDescriptor? = null
        var tempFile: File? = null
        try {
            // Validate PDF magic header first
            val headerOk = context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(PDF_MAGIC.size)
                val read = input.read(buf)
                read == PDF_MAGIC.size && isValidPdfHeader(buf)
            } ?: false
            if (!headerOk) return null

            directPfd = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
            if (directPfd != null) {
                val renderer = runCatching { PdfRenderer(directPfd) }.getOrNull()
                if (renderer != null) {
                    return Session(directPfd, renderer, null)
                }
                runCatching { directPfd.close() }
                directPfd = null
            }

            // Pipe/stream URI fallback: copy bounded file to private cache so PdfRenderer can seek
            val cacheDir = File(context.cacheDir, "pdf_cover_cache").apply { mkdirs() }
            tempFile = File(cacheDir, "${UUID.randomUUID()}.pdf")
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { out -> input.copyTo(out) }
            } ?: throw IOException("Cannot open PDF stream: $uri")

            val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = try {
                PdfRenderer(pfd)
            } catch (t: Throwable) {
                runCatching { pfd.close() }
                throw t
            }
            return Session(pfd, renderer, tempFile)
        } catch (e: Throwable) {
            runCatching { directPfd?.close() }
            tempFile?.delete()
            if (e is SecurityException) throw e
            return null
        }
    }
}
