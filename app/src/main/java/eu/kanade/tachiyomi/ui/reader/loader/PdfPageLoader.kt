package eu.kanade.tachiyomi.ui.reader.loader

import android.content.Context
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import java.io.ByteArrayInputStream

/**
 * Lazy, on-demand [PageLoader] for local PDF documents backed by Android's [PdfDocumentSession].
 */
internal class PdfPageLoader(
    private val context: Context,
    private val file: UniFile,
) : PageLoader() {

    override var isLocal: Boolean = true
    private var session: PdfDocumentSession? = null

    override suspend fun getPages(): List<ReaderPage> {
        check(!isRecycled)
        val activeSession = session ?: PdfDocumentSession.open(context, file.uri).also {
            session = it
        }
        return List(activeSession.pageCount) { index ->
            ReaderPage(index).apply {
                stream = {
                    check(!isRecycled)
                    ByteArrayInputStream(activeSession.renderPngBytesBlocking(index))
                }
                status = Page.State.Ready
            }
        }
    }

    override suspend fun loadPage(page: ReaderPage) {
        check(!isRecycled)
    }

    override fun recycle() {
        super.recycle()
        session?.close()
        session = null
    }
}
