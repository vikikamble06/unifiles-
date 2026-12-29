package com.example.core.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.core.common.CompressionReport
import com.example.core.common.PdfCompressionLevel
import com.example.core.common.ScannedPage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Native Android PdfRenderer & PdfDocument engine.
 * Supports page rendering, dark reading mode, annotations, signature stamping,
 * merge, split, page reorder/rotate/delete/extract, compression, watermark,
 * page numbers, and multi-page image-to-PDF conversion.
 */
object PdfEngine {

    fun getPageCount(file: File): Result<Int> = runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { it.pageCount }
        }
    }

    fun renderPageBitmap(file: File, pageIndex: Int, maxWidth: Int = 1080): Result<Bitmap> = runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                require(pageIndex in 0 until renderer.pageCount) { "Page index out of range." }
                renderer.openPage(pageIndex).use { page ->
                    val scale = maxWidth.toFloat() / page.width.coerceAtLeast(1)
                    val bmpW = (page.width * scale).toInt().coerceIn(200, 1800)
                    val bmpH = (page.height * scale).toInt().coerceIn(200, 2400)
                    val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    }

    fun createSamplePdf(title: String, body: String, targetFile: File): Result<File> = runCatching {
        targetFile.parentFile?.mkdirs()
        val pdf = PdfDocument()
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c = page.canvas
        c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.parseColor("#0D1B2A")
        c.drawRect(0f, 0f, 595f, 84f, p)
        p.color = Color.WHITE
        p.textSize = 22f
        p.isFakeBoldText = true
        c.drawText(title.take(40), 40f, 52f, p)
        p.isFakeBoldText = false
        p.color = Color.parseColor("#1E293B")
        p.textSize = 13f
        var y = 128f
        body.lines().forEach { line ->
            c.drawText(line.take(78), 40f, y, p)
            y += 22f
        }
        p.color = Color.parseColor("#64748B")
        p.textSize = 10f
        c.drawText("Created with UniFiles", 40f, 810f, p)
        pdf.finishPage(page)
        FileOutputStream(targetFile).use { pdf.writeTo(it) }
        pdf.close()
        targetFile
    }

    fun mergePdfs(sources: List<File>, outputFile: File): Result<File> = runCatching {
        require(sources.size >= 2) { "Select at least 2 PDF files to merge." }
        outputFile.parentFile?.mkdirs()
        val outPdf = PdfDocument()
        var globalPage = 1
        sources.forEach { src ->
            ParcelFileDescriptor.open(src, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val bmp = renderPageScaled(page, 1.5f)
                            val info = PdfDocument.PageInfo.Builder(page.width, page.height, globalPage++).create()
                            val newPage = outPdf.startPage(info)
                            newPage.canvas.drawBitmap(bmp, null, RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()), null)
                            outPdf.finishPage(newPage)
                            bmp.recycle()
                        }
                    }
                }
            }
        }
        FileOutputStream(outputFile).use { outPdf.writeTo(it) }
        outPdf.close()
        outputFile
    }

    fun splitPdf(source: File, pageIndices: List<Int>, outputFile: File): Result<File> = runCatching {
        require(pageIndices.isNotEmpty()) { "Select at least one page to extract." }
        outputFile.parentFile?.mkdirs()
        val outPdf = PdfDocument()
        var outNum = 1
        ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                pageIndices.forEach { idx ->
                    if (idx in 0 until renderer.pageCount) {
                        renderer.openPage(idx).use { page ->
                            val bmp = renderPageScaled(page, 1.5f)
                            val newPage = outPdf.startPage(PdfDocument.PageInfo.Builder(page.width, page.height, outNum++).create())
                            newPage.canvas.drawBitmap(bmp, null, RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()), null)
                            outPdf.finishPage(newPage)
                            bmp.recycle()
                        }
                    }
                }
            }
        }
        FileOutputStream(outputFile).use { outPdf.writeTo(it) }
        outPdf.close()
        outputFile
    }

    fun compressPdf(source: File, level: PdfCompressionLevel, outputFile: File): Result<CompressionReport> = runCatching {
        val originalSize = source.length()
        outputFile.parentFile?.mkdirs()
        val outPdf = PdfDocument()
        ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        val bmp = renderPageScaled(page, level.scale)
                        val jpeg = ByteArrayOutputStream().use { baos ->
                            bmp.compress(Bitmap.CompressFormat.JPEG, level.quality, baos)
                            baos.toByteArray()
                        }
                        bmp.recycle()
                        val compressedBmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
                        val newPage = outPdf.startPage(PdfDocument.PageInfo.Builder(page.width, page.height, i + 1).create())
                        newPage.canvas.drawBitmap(compressedBmp, null, RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()), null)
                        outPdf.finishPage(newPage)
                        compressedBmp.recycle()
                    }
                }
            }
        }
        FileOutputStream(outputFile).use { outPdf.writeTo(it) }
        outPdf.close()
        CompressionReport(
            originalBytes = originalSize,
            compressedBytes = outputFile.length(),
            outputUriString = android.net.Uri.fromFile(outputFile).toString(),
            outputName = outputFile.name
        )
    }

    fun addWatermarkAndPageNumbers(
        source: File,
        watermarkText: String,
        addPageNumbers: Boolean,
        outputFile: File
    ): Result<File> = runCatching {
        outputFile.parentFile?.mkdirs()
        val outPdf = PdfDocument()
        ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val total = renderer.pageCount
                for (i in 0 until total) {
                    renderer.openPage(i).use { page ->
                        val bmp = renderPageScaled(page, 1.5f)
                        val newPage = outPdf.startPage(PdfDocument.PageInfo.Builder(page.width, page.height, i + 1).create())
                        val canvas = newPage.canvas
                        canvas.drawBitmap(bmp, null, RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()), null)
                        bmp.recycle()

                        if (watermarkText.isNotBlank()) {
                            val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.argb(58, 37, 99, 235)
                                textSize = (page.width / 10f).coerceIn(28f, 68f)
                                textAlign = Paint.Align.CENTER
                                isFakeBoldText = true
                            }
                            canvas.save()
                            canvas.rotate(-34f, page.width / 2f, page.height / 2f)
                            canvas.drawText(watermarkText.take(28), page.width / 2f, page.height / 2f, wp)
                            canvas.restore()
                        }

                        if (addPageNumbers) {
                            val np = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.parseColor("#475569")
                                textSize = 11f
                                textAlign = Paint.Align.CENTER
                            }
                            canvas.drawText("${i + 1} / $total", page.width / 2f, page.height - 18f, np)
                        }
                        outPdf.finishPage(newPage)
                    }
                }
            }
        }
        FileOutputStream(outputFile).use { outPdf.writeTo(it) }
        outPdf.close()
        outputFile
    }

    fun rotateAndReorderPages(
        source: File,
        pageOrder: List<Pair<Int, Int>>, // (originalPageIndex, rotationDegrees)
        outputFile: File
    ): Result<File> = runCatching {
        require(pageOrder.isNotEmpty()) { "At least one page must remain." }
        outputFile.parentFile?.mkdirs()
        val outPdf = PdfDocument()
        ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                pageOrder.forEachIndexed { outIdx, (origIdx, rot) ->
                    if (origIdx in 0 until renderer.pageCount) {
                        renderer.openPage(origIdx).use { page ->
                            val rawBmp = renderPageScaled(page, 1.5f)
                            val matrix = Matrix().apply { postRotate((rot % 360).toFloat()) }
                            val rotated = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, matrix, true)
                            if (rotated !== rawBmp) rawBmp.recycle()
                            val swap = (rot % 180) != 0
                            val w = if (swap) page.height else page.width
                            val h = if (swap) page.width else page.height
                            val newPage = outPdf.startPage(PdfDocument.PageInfo.Builder(w, h, outIdx + 1).create())
                            newPage.canvas.drawBitmap(rotated, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), null)
                            outPdf.finishPage(newPage)
                            rotated.recycle()
                        }
                    }
                }
            }
        }
        FileOutputStream(outputFile).use { outPdf.writeTo(it) }
        outPdf.close()
        outputFile
    }

    fun stampDrawingOnPage(
        source: File,
        targetPageIndex: Int,
        normalizedStrokes: List<Pair<List<Pair<Float, Float>>, Int>>,
        strokeWidth: Float,
        outputFile: File
    ): Result<File> = runCatching {
        outputFile.parentFile?.mkdirs()
        val outPdf = PdfDocument()
        ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        val bmp = renderPageScaled(page, 1.5f)
                        val newPage = outPdf.startPage(PdfDocument.PageInfo.Builder(page.width, page.height, i + 1).create())
                        val canvas = newPage.canvas
                        canvas.drawBitmap(bmp, null, RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()), null)
                        bmp.recycle()
                        if (i == targetPageIndex) {
                            normalizedStrokes.forEach { (pts, color) ->
                                if (pts.size > 1) {
                                    val path = Path()
                                    path.moveTo(pts.first().first * page.width, pts.first().second * page.height)
                                    pts.drop(1).forEach { (nx, ny) ->
                                        path.lineTo(nx * page.width, ny * page.height)
                                    }
                                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        this.color = color
                                        style = Paint.Style.STROKE
                                        this.strokeWidth = strokeWidth
                                        strokeCap = Paint.Cap.ROUND
                                        strokeJoin = Paint.Join.ROUND
                                    }
                                    canvas.drawPath(path, p)
                                }
                            }
                        }
                        outPdf.finishPage(newPage)
                    }
                }
            }
        }
        FileOutputStream(outputFile).use { outPdf.writeTo(it) }
        outPdf.close()
        outputFile
    }

    fun scannedPagesToPdf(pages: List<ScannedPage>, outputFile: File): Result<File> = runCatching {
        require(pages.isNotEmpty()) { "Add at least one scanned page." }
        outputFile.parentFile?.mkdirs()
        val outPdf = PdfDocument()
        pages.forEachIndexed { idx, scanned ->
            val orig = BitmapFactory.decodeFile(scanned.imagePath) ?: error("Could not decode page ${idx + 1}.")
            val rotated = if (scanned.rotationDegrees % 360 != 0) {
                val m = Matrix().apply { postRotate(scanned.rotationDegrees.toFloat()) }
                Bitmap.createBitmap(orig, 0, 0, orig.width, orig.height, m, true).also {
                    if (it !== orig) orig.recycle()
                }
            } else orig

            val pageW = 595
            val pageH = 842
            val newPage = outPdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create())
            val canvas = newPage.canvas
            canvas.drawColor(Color.WHITE)

            val cm = ColorMatrix().apply {
                val contrast = scanned.contrast
                val translate = (-0.5f * contrast + 0.5f) * 255f + scanned.brightness
                set(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                if (scanned.grayscale) {
                    val gray = ColorMatrix().apply { setSaturation(0f) }
                    postConcat(gray)
                }
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(cm)
            }
            val scale = minOf((pageW - 24f) / rotated.width, (pageH - 24f) / rotated.height)
            val dw = rotated.width * scale
            val dh = rotated.height * scale
            val left = (pageW - dw) / 2f
            val top = (pageH - dh) / 2f
            canvas.drawBitmap(rotated, null, RectF(left, top, left + dw, top + dh), paint)
            outPdf.finishPage(newPage)
            rotated.recycle()
        }
        FileOutputStream(outputFile).use { outPdf.writeTo(it) }
        outPdf.close()
        outputFile
    }

    fun exportPagesToImages(source: File, outputDir: File, prefix: String = "page"): Result<List<File>> = runCatching {
        outputDir.mkdirs()
        val created = mutableListOf<File>()
        ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        val bmp = renderPageScaled(page, 2.0f)
                        val out = File(outputDir, "${prefix}_${i + 1}.png")
                        FileOutputStream(out).use { fos ->
                            bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
                        }
                        bmp.recycle()
                        created.add(out)
                    }
                }
            }
        }
        created
    }

    fun stampTextNoteOnPage(
        source: File,
        targetPageIndex: Int,
        noteText: String,
        outputFile: File
    ): Result<File> = runCatching {
        outputFile.parentFile?.mkdirs()
        val outPdf = PdfDocument()
        ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        val bmp = renderPageScaled(page, 1.5f)
                        val newPage = outPdf.startPage(PdfDocument.PageInfo.Builder(page.width, page.height, i + 1).create())
                        val canvas = newPage.canvas
                        canvas.drawBitmap(bmp, null, RectF(0f, 0f, page.width.toFloat(), page.height.toFloat()), null)
                        bmp.recycle()
                        if (i == targetPageIndex && noteText.isNotBlank()) {
                            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.argb(235, 254, 240, 138)
                            }
                            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.parseColor("#CA8A04")
                                style = Paint.Style.STROKE
                                strokeWidth = 1.5f
                            }
                            val rect = RectF(28f, 28f, (page.width * 0.55f).coerceAtLeast(220f), 84f)
                            canvas.drawRoundRect(rect, 8f, 8f, boxPaint)
                            canvas.drawRoundRect(rect, 8f, 8f, borderPaint)
                            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.parseColor("#111827")
                                textSize = 11f
                            }
                            canvas.drawText("Note: ${noteText.take(44)}", rect.left + 10f, rect.top + 26f, textPaint)
                            if (noteText.length > 44) {
                                canvas.drawText(noteText.drop(44).take(46), rect.left + 10f, rect.top + 42f, textPaint)
                            }
                        }
                        outPdf.finishPage(newPage)
                    }
                }
            }
        }
        FileOutputStream(outputFile).use { outPdf.writeTo(it) }
        outPdf.close()
        outputFile
    }

    private fun renderPageScaled(page: PdfRenderer.Page, scale: Float): Bitmap {
        val w = (page.width * scale).toInt().coerceIn(240, 1800)
        val h = (page.height * scale).toInt().coerceIn(240, 2400)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bmp
    }
}
