package com.mangaflow.app.data.image

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import coil.size.pxOrElse
import com.mangaflow.app.data.importer.PdfDocumentHelper
import com.mangaflow.app.domain.model.ReaderPageSource

/**
 * Cache keyer for [ReaderPageSource.PdfPage] incorporating PDF URI, page index, and bounded size.
 */
class PdfPageKeyer : Keyer<ReaderPageSource.PdfPage> {
    override fun key(data: ReaderPageSource.PdfPage, options: Options): String {
        val reqW = options.size.width.pxOrElse { PdfDocumentHelper.MAX_PDF_RENDER_WIDTH_PX }
            .coerceAtMost(PdfDocumentHelper.MAX_PDF_RENDER_WIDTH_PX)
        val reqH = options.size.height.pxOrElse { PdfDocumentHelper.MAX_PDF_RENDER_HEIGHT_PX }
            .coerceAtMost(PdfDocumentHelper.MAX_PDF_RENDER_HEIGHT_PX)
        return "pdf:${data.pdfUri}#${data.pageIndex}@${reqW}x${reqH}"
    }
}

/**
 * Coil [Fetcher] rendering a single page of a local `.pdf` via [PdfDocumentHelper] within
 * mid-range memory ceilings (`<= 1440 px` wide, `<= 4096 px` tall, `<= 4.5 MP`).
 */
class PdfPageFetcher(
    private val context: Context,
    private val data: ReaderPageSource.PdfPage,
    private val options: Options
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val reqW = options.size.width.pxOrElse { PdfDocumentHelper.MAX_PDF_RENDER_WIDTH_PX }
            .coerceAtMost(PdfDocumentHelper.MAX_PDF_RENDER_WIDTH_PX)
        val reqH = options.size.height.pxOrElse { PdfDocumentHelper.MAX_PDF_RENDER_HEIGHT_PX }
            .coerceAtMost(PdfDocumentHelper.MAX_PDF_RENDER_HEIGHT_PX)

        val bitmap = PdfDocumentHelper.renderPage(
            context = context,
            pdfUri = Uri.parse(data.pdfUri),
            pageIndex = data.pageIndex,
            requestedWidthPx = reqW,
            requestedHeightPx = reqH
        )

        return DrawableResult(
            drawable = BitmapDrawable(context.resources, bitmap),
            isSampled = true,
            dataSource = DataSource.DISK
        )
    }

    class Factory(
        private val context: Context
    ) : Fetcher.Factory<ReaderPageSource.PdfPage> {
        override fun create(
            data: ReaderPageSource.PdfPage,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = PdfPageFetcher(
            context = context.applicationContext,
            data = data,
            options = options
        )
    }
}
