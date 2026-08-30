package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

object PdfEngine {

    const val PAGE_WIDTH_A4 = 595
    const val PAGE_HEIGHT_A4 = 842
    const val PAGE_WIDTH_LETTER = 612
    const val PAGE_HEIGHT_LETTER = 792

    enum class PageSizeOption { A4, LETTER, AUTO }
    enum class PageOrientation { PORTRAIT, LANDSCAPE }
    enum class ImageColorFilter { ORIGINAL, GRAYSCALE, HIGH_CONTRAST }
    enum class DocumentTemplate { CLEAN_NOTE, BUSINESS_INVOICE, FORMAL_LETTER, EXECUTIVE_REPORT }

    data class ImageSourceItem(
        val uri: Uri,
        val rotation: Float = 0f
    )

    data class PageTransform(
        val originalIndex: Int,
        val rotationDegrees: Int = 0 // 0, 90, 180, 270
    )

    data class WatermarkConfig(
        val text: String = "CONFIDENTIAL",
        val opacity: Float = 0.35f,
        val colorHex: Int = 0xEF4444, // Red
        val fontSizeSp: Float = 48f,
        val angleDegrees: Float = 45f
    )

    data class TextDocumentConfig(
        val title: String,
        val subtitle: String = "",
        val bodyContent: String,
        val authorName: String = "PDF Studio",
        val dateString: String = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date()),
        val template: DocumentTemplate = DocumentTemplate.CLEAN_NOTE,
        val accentColor: Int = 0xFF4F46E5.toInt(),
        val includePageNumbers: Boolean = true,
        val footerText: String = "Generated with PDF Studio"
    )

    data class PdfGenerationResult(
        val file: File,
        val pageCount: Int,
        val thumbnailPath: String?
    )

    private fun getAppPdfDir(context: Context): File {
        val dir = File(context.filesDir, "documents")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun getThumbnailDir(context: Context): File {
        val dir = File(context.cacheDir, "thumbnails")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun sanitizeFileName(name: String): String {
        val clean = name.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return if (clean.isEmpty()) "Document_${System.currentTimeMillis()}" else clean
    }

    // ==========================================
    // 1. IMAGE TO PDF
    // ==========================================
    suspend fun createPdfFromImages(
        context: Context,
        images: List<ImageSourceItem>,
        documentName: String,
        pageSize: PageSizeOption = PageSizeOption.A4,
        orientation: PageOrientation = PageOrientation.PORTRAIT,
        colorFilter: ImageColorFilter = ImageColorFilter.ORIGINAL,
        marginDp: Int = 20
    ): PdfGenerationResult = withContext(Dispatchers.IO) {
        val baseName = sanitizeFileName(documentName)
        val outFile = File(getAppPdfDir(context), "${baseName}_${System.currentTimeMillis()}.pdf")
        val pdfDoc = PdfDocument()

        var pageNumber = 1
        for (item in images) {
            val bitmap = loadBitmapFromUri(context, item.uri, item.rotation, colorFilter) ?: continue

            val (pageWidth, pageHeight) = when (pageSize) {
                PageSizeOption.A4 -> if (orientation == PageOrientation.PORTRAIT) PAGE_WIDTH_A4 to PAGE_HEIGHT_A4 else PAGE_HEIGHT_A4 to PAGE_WIDTH_A4
                PageSizeOption.LETTER -> if (orientation == PageOrientation.PORTRAIT) PAGE_WIDTH_LETTER to PAGE_HEIGHT_LETTER else PAGE_HEIGHT_LETTER to PAGE_WIDTH_LETTER
                PageSizeOption.AUTO -> {
                    // Auto match image aspect ratio
                    val baseW = if (orientation == PageOrientation.PORTRAIT) PAGE_WIDTH_A4 else PAGE_HEIGHT_A4
                    val targetH = (baseW * (bitmap.height.toFloat() / bitmap.width.toFloat())).toInt().coerceIn(400, 1200)
                    baseW to targetH
                }
            }

            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            val page = pdfDoc.startPage(pageInfo)
            val canvas = page.canvas

            // Fill background white
            canvas.drawColor(Color.WHITE)

            val margin = marginDp.toFloat()
            val availableW = pageWidth - (margin * 2)
            val availableH = pageHeight - (margin * 2)

            val scale = minOf(availableW / bitmap.width.toFloat(), availableH / bitmap.height.toFloat())
            val drawW = bitmap.width * scale
            val drawH = bitmap.height * scale
            val left = margin + (availableW - drawW) / 2f
            val top = margin + (availableH - drawH) / 2f

            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val destRect = RectF(left, top, left + drawW, top + drawH)
            canvas.drawBitmap(bitmap, null, destRect, paint)

            pdfDoc.finishPage(page)
            pageNumber++
            bitmap.recycle()
        }

        val totalPages = pageNumber - 1
        if (totalPages <= 0) {
            // Create at least one blank page
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH_A4, PAGE_HEIGHT_A4, 1).create()
            val page = pdfDoc.startPage(pageInfo)
            page.canvas.drawColor(Color.WHITE)
            pdfDoc.finishPage(page)
        }

        FileOutputStream(outFile).use { fos ->
            pdfDoc.writeTo(fos)
        }
        pdfDoc.close()

        val thumb = generateThumbnail(context, outFile)
        PdfGenerationResult(outFile, maxOf(1, totalPages), thumb)
    }

    // ==========================================
    // 2. TEXT & TEMPLATE DOCUMENT TO PDF
    // ==========================================
    suspend fun createPdfFromTextDocument(
        context: Context,
        config: TextDocumentConfig
    ): PdfGenerationResult = withContext(Dispatchers.IO) {
        val baseName = sanitizeFileName(config.title)
        val outFile = File(getAppPdfDir(context), "${baseName}_${System.currentTimeMillis()}.pdf")
        val pdfDoc = PdfDocument()

        val pageWidth = PAGE_WIDTH_A4
        val pageHeight = PAGE_HEIGHT_A4
        val marginX = 45f
        val marginY = 50f
        val contentWidth = (pageWidth - (marginX * 2)).toInt()

        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        // Split text content into paragraphs
        val paragraphs = config.bodyContent.split("\n")
        val linesLayouts = mutableListOf<StaticLayout>()
        for (p in paragraphs) {
            val textToLayout = if (p.trim().startsWith("- ") || p.trim().startsWith("* ")) {
                "  •  " + p.trim().substring(2)
            } else if (p.isEmpty()) {
                " "
            } else {
                p
            }
            val layout = StaticLayout.Builder.obtain(textToLayout, 0, textToLayout.length, bodyPaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(3f, 1.2f)
                .setIncludePad(true)
                .build()
            linesLayouts.add(layout)
        }

        var currentPage = 1
        var layoutIdx = 0
        val totalLayoutCount = linesLayouts.size

        while (layoutIdx < totalLayoutCount || currentPage == 1) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, currentPage).create()
            val page = pdfDoc.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            var currentY = marginY

            // Draw Header on Page 1 or running header on next pages
            if (currentPage == 1) {
                currentY = drawDocumentHeader(canvas, config, marginX, marginY, contentWidth)
            } else {
                // Running top header
                val runningHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(100, 116, 139)
                    textSize = 9.5f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
                }
                canvas.drawText(config.title, marginX, marginY - 15f, runningHeaderPaint)
                canvas.drawLine(marginX, marginY - 8f, marginX + contentWidth, marginY - 8f, Paint().apply {
                    color = Color.rgb(226, 232, 240)
                    strokeWidth = 1f
                })
                currentY = marginY + 15f
            }

            // Draw Content Lines until bottom margin
            val maxY = pageHeight - marginY - 30f
            while (layoutIdx < totalLayoutCount) {
                val layout = linesLayouts[layoutIdx]
                if (currentY + layout.height > maxY && currentY > marginY + 60f) {
                    // Page full, break to next page
                    break
                }
                canvas.save()
                canvas.translate(marginX, currentY)
                layout.draw(canvas)
                canvas.restore()

                currentY += layout.height + 8f
                layoutIdx++
            }

            // Footer & Page Numbers
            if (config.includePageNumbers) {
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(148, 163, 184)
                    textSize = 9f
                    textAlign = Paint.Align.RIGHT
                }
                canvas.drawText("Page $currentPage", marginX + contentWidth, pageHeight - marginY + 15f, footerPaint)

                footerPaint.textAlign = Paint.Align.LEFT
                canvas.drawText(config.footerText, marginX, pageHeight - marginY + 15f, footerPaint)

                canvas.drawLine(marginX, pageHeight - marginY + 2f, marginX + contentWidth, pageHeight - marginY + 2f, Paint().apply {
                    color = Color.rgb(241, 245, 249)
                    strokeWidth = 1f
                })
            }

            pdfDoc.finishPage(page)
            currentPage++
        }

        FileOutputStream(outFile).use { fos ->
            pdfDoc.writeTo(fos)
        }
        pdfDoc.close()

        val totalPages = currentPage - 1
        val thumb = generateThumbnail(context, outFile)
        PdfGenerationResult(outFile, maxOf(1, totalPages), thumb)
    }

    private fun drawDocumentHeader(
        canvas: Canvas,
        config: TextDocumentConfig,
        startX: Float,
        startY: Float,
        contentWidth: Int
    ): Float {
        var y = startY

        when (config.template) {
            DocumentTemplate.CLEAN_NOTE -> {
                // Accent Bar
                val barPaint = Paint().apply {
                    color = config.accentColor
                    style = Paint.Style.FILL
                }
                canvas.drawRoundRect(startX, y, startX + 45f, y + 6f, 3f, 3f, barPaint)
                y += 24f

                // Title
                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(15, 23, 42)
                    textSize = 24f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText(config.title, startX, y, titlePaint)
                y += 20f

                // Subtitle / Date row
                if (config.subtitle.isNotBlank()) {
                    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(71, 85, 105)
                        textSize = 12f
                    }
                    canvas.drawText(config.subtitle, startX, y, subPaint)
                    y += 16f
                }

                val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(148, 163, 184)
                    textSize = 10f
                }
                canvas.drawText("Author: ${config.authorName}  •  Date: ${config.dateString}", startX, y, metaPaint)
                y += 15f

                // Separator
                canvas.drawLine(startX, y, startX + contentWidth, y, Paint().apply {
                    color = Color.rgb(226, 232, 240)
                    strokeWidth = 1.2f
                })
                y += 25f
            }

            DocumentTemplate.BUSINESS_INVOICE -> {
                // Top Header Banner
                val bannerPaint = Paint().apply {
                    color = config.accentColor
                }
                canvas.drawRoundRect(startX, y, startX + contentWidth, y + 40f, 8f, 8f, bannerPaint)

                val bannerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 18f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText("INVOICE / BILLING", startX + 16f, y + 26f, bannerTextPaint)

                val docNoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(224, 231, 255)
                    textSize = 11f
                    textAlign = Paint.Align.RIGHT
                }
                canvas.drawText("DATE: ${config.dateString}", startX + contentWidth - 16f, y + 26f, docNoPaint)
                y += 56f

                // Title & Author Box
                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(15, 23, 42)
                    textSize = 18f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText(config.title, startX, y, titlePaint)
                y += 18f

                val companyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(71, 85, 105)
                    textSize = 11f
                }
                canvas.drawText("Issued by: ${config.authorName}", startX, y, companyPaint)
                y += 24f
            }

            DocumentTemplate.FORMAL_LETTER -> {
                val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(71, 85, 105)
                    textSize = 11f
                    textAlign = Paint.Align.RIGHT
                }
                canvas.drawText(config.dateString, startX + contentWidth, y, datePaint)
                y += 16f

                val fromPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(30, 41, 59)
                    textSize = 12f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText("From: ${config.authorName}", startX, y, fromPaint)
                y += 22f

                val subjectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = config.accentColor
                    textSize = 16f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText("Subject: ${config.title}", startX, y, subjectPaint)
                y += 20f

                canvas.drawLine(startX, y, startX + contentWidth, y, Paint().apply {
                    color = Color.rgb(203, 213, 225)
                    strokeWidth = 1f
                })
                y += 24f
            }

            DocumentTemplate.EXECUTIVE_REPORT -> {
                val badgePaint = Paint().apply {
                    color = Color.rgb(241, 245, 249)
                }
                canvas.drawRoundRect(startX, y, startX + 110f, y + 20f, 4f, 4f, badgePaint)
                val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = config.accentColor
                    textSize = 9f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText("OFFICIAL REPORT", startX + 10f, y + 14f, badgeTextPaint)
                y += 32f

                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(15, 23, 42)
                    textSize = 22f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText(config.title, startX, y, titlePaint)
                y += 18f

                if (config.subtitle.isNotBlank()) {
                    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(71, 85, 105)
                        textSize = 12f
                    }
                    canvas.drawText(config.subtitle, startX, y, subPaint)
                    y += 16f
                }

                val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(100, 116, 139)
                    textSize = 10f
                }
                canvas.drawText("Prepared by: ${config.authorName}  |  ${config.dateString}", startX, y, metaPaint)
                y += 16f

                // Dual line accent
                val linePaint = Paint().apply {
                    color = config.accentColor
                    strokeWidth = 2.5f
                }
                canvas.drawLine(startX, y, startX + 60f, y, linePaint)
                y += 24f
            }
        }
        return y
    }

    // ==========================================
    // 3. MERGE MULTIPLE PDFS
    // ==========================================
    suspend fun mergePdfFiles(
        context: Context,
        sourcePdfFiles: List<File>,
        outputTitle: String
    ): PdfGenerationResult = withContext(Dispatchers.IO) {
        val baseName = sanitizeFileName(outputTitle)
        val outFile = File(getAppPdfDir(context), "${baseName}_merged_${System.currentTimeMillis()}.pdf")
        val targetDoc = PdfDocument()

        var totalPageCounter = 1

        for (sourceFile in sourcePdfFiles) {
            if (!sourceFile.exists()) continue
            val pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)

            val pageCount = renderer.pageCount
            for (i in 0 until pageCount) {
                val rendererPage = renderer.openPage(i)
                val pageW = rendererPage.width
                val pageH = rendererPage.height

                // Render at high crisp resolution
                val scale = 2.0f
                val bmpW = (pageW * scale).toInt().coerceAtLeast(1)
                val bmpH = (pageH * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                val canvasBmp = Canvas(bitmap)
                canvasBmp.drawColor(Color.WHITE)
                rendererPage.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                rendererPage.close()

                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, totalPageCounter).create()
                val page = targetDoc.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(bitmap, null, RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                targetDoc.finishPage(page)

                bitmap.recycle()
                totalPageCounter++
            }
            renderer.close()
            pfd.close()
        }

        val totalPages = totalPageCounter - 1
        FileOutputStream(outFile).use { fos ->
            targetDoc.writeTo(fos)
        }
        targetDoc.close()

        val thumb = generateThumbnail(context, outFile)
        PdfGenerationResult(outFile, maxOf(1, totalPages), thumb)
    }

    // ==========================================
    // 4. SPLIT / EXTRACT PDF PAGES
    // ==========================================
    suspend fun splitPdfFile(
        context: Context,
        sourceFile: File,
        pagesToExtract: List<Int>, // 0-based indices
        outputTitle: String
    ): PdfGenerationResult = withContext(Dispatchers.IO) {
        val baseName = sanitizeFileName(outputTitle)
        val outFile = File(getAppPdfDir(context), "${baseName}_split_${System.currentTimeMillis()}.pdf")
        val targetDoc = PdfDocument()

        val pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)
        val maxPage = renderer.pageCount

        var targetPageNum = 1
        for (pageIdx in pagesToExtract) {
            if (pageIdx in 0 until maxPage) {
                val page = renderer.openPage(pageIdx)
                val pageW = page.width
                val pageH = page.height

                val bitmap = Bitmap.createBitmap((pageW * 2f).toInt(), (pageH * 2f).toInt(), Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                page.close()

                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, targetPageNum).create()
                val docPage = targetDoc.startPage(pageInfo)
                docPage.canvas.drawColor(Color.WHITE)
                docPage.canvas.drawBitmap(bitmap, null, RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                targetDoc.finishPage(docPage)

                bitmap.recycle()
                targetPageNum++
            }
        }
        renderer.close()
        pfd.close()

        FileOutputStream(outFile).use { fos ->
            targetDoc.writeTo(fos)
        }
        targetDoc.close()

        val totalPages = targetPageNum - 1
        val thumb = generateThumbnail(context, outFile)
        PdfGenerationResult(outFile, maxOf(1, totalPages), thumb)
    }

    // ==========================================
    // 5. REORDER & ROTATE PAGES
    // ==========================================
    suspend fun reorderAndRotatePdf(
        context: Context,
        sourceFile: File,
        transforms: List<PageTransform>,
        outputTitle: String
    ): PdfGenerationResult = withContext(Dispatchers.IO) {
        val baseName = sanitizeFileName(outputTitle)
        val outFile = File(getAppPdfDir(context), "${baseName}_reordered_${System.currentTimeMillis()}.pdf")
        val targetDoc = PdfDocument()

        val pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)
        val maxPage = renderer.pageCount

        var targetPageNum = 1
        for (t in transforms) {
            if (t.originalIndex in 0 until maxPage) {
                val page = renderer.openPage(t.originalIndex)
                val origW = page.width
                val origH = page.height

                val isSwapped = (t.rotationDegrees == 90 || t.rotationDegrees == 270)
                val targetW = if (isSwapped) origH else origW
                val targetH = if (isSwapped) origW else origH

                val bitmap = Bitmap.createBitmap((origW * 2f).toInt(), (origH * 2f).toInt(), Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                page.close()

                val pageInfo = PdfDocument.PageInfo.Builder(targetW, targetH, targetPageNum).create()
                val docPage = targetDoc.startPage(pageInfo)
                val canvas = docPage.canvas
                canvas.drawColor(Color.WHITE)

                canvas.save()
                when (t.rotationDegrees) {
                    90 -> {
                        canvas.translate(targetW.toFloat(), 0f)
                        canvas.rotate(90f)
                    }
                    180 -> {
                        canvas.translate(targetW.toFloat(), targetH.toFloat())
                        canvas.rotate(180f)
                    }
                    270 -> {
                        canvas.translate(0f, targetH.toFloat())
                        canvas.rotate(270f)
                    }
                }
                canvas.drawBitmap(bitmap, null, RectF(0f, 0f, origW.toFloat(), origH.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                canvas.restore()

                targetDoc.finishPage(docPage)
                bitmap.recycle()
                targetPageNum++
            }
        }
        renderer.close()
        pfd.close()

        FileOutputStream(outFile).use { fos ->
            targetDoc.writeTo(fos)
        }
        targetDoc.close()

        val totalPages = targetPageNum - 1
        val thumb = generateThumbnail(context, outFile)
        PdfGenerationResult(outFile, maxOf(1, totalPages), thumb)
    }

    // ==========================================
    // 6. WATERMARK PDF
    // ==========================================
    suspend fun addWatermarkToPdf(
        context: Context,
        sourceFile: File,
        config: WatermarkConfig,
        outputTitle: String
    ): PdfGenerationResult = withContext(Dispatchers.IO) {
        val baseName = sanitizeFileName(outputTitle)
        val outFile = File(getAppPdfDir(context), "${baseName}_watermarked_${System.currentTimeMillis()}.pdf")
        val targetDoc = PdfDocument()

        val pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)
        val count = renderer.pageCount

        for (i in 0 until count) {
            val page = renderer.openPage(i)
            val pageW = page.width
            val pageH = page.height

            val bitmap = Bitmap.createBitmap((pageW * 2f).toInt(), (pageH * 2f).toInt(), Bitmap.Config.ARGB_8888)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            page.close()

            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create()
            val docPage = targetDoc.startPage(pageInfo)
            val canvas = docPage.canvas
            canvas.drawColor(Color.WHITE)

            // Draw original page
            canvas.drawBitmap(bitmap, null, RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))

            // Draw Diagonal Watermark
            val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (config.colorHex and 0x00FFFFFF) or ((config.opacity * 255).toInt() shl 24)
                textSize = config.fontSizeSp
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }

            canvas.save()
            canvas.translate(pageW / 2f, pageH / 2f)
            canvas.rotate(-config.angleDegrees)
            canvas.drawText(config.text, 0f, wmPaint.textSize / 3f, wmPaint)

            // Optional secondary repeated watermarks if needed
            val repeatPaint = Paint(wmPaint).apply {
                alpha = ((config.opacity * 0.5f) * 255).toInt()
                textSize = config.fontSizeSp * 0.6f
            }
            canvas.drawText(config.text, 0f, -pageH * 0.25f, repeatPaint)
            canvas.drawText(config.text, 0f, pageH * 0.25f, repeatPaint)

            canvas.restore()

            targetDoc.finishPage(docPage)
            bitmap.recycle()
        }

        renderer.close()
        pfd.close()

        FileOutputStream(outFile).use { fos ->
            targetDoc.writeTo(fos)
        }
        targetDoc.close()

        val thumb = generateThumbnail(context, outFile)
        PdfGenerationResult(outFile, count, thumb)
    }

    // ==========================================
    // 7. PDF TO IMAGES EXTRACTION
    // ==========================================
    suspend fun extractPdfPagesToImages(
        context: Context,
        sourceFile: File
    ): List<File> = withContext(Dispatchers.IO) {
        val extractedImages = mutableListOf<File>()
        val outputDir = File(context.cacheDir, "extracted_images_${System.currentTimeMillis()}")
        if (!outputDir.exists()) outputDir.mkdirs()

        val pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(pfd)
        val count = renderer.pageCount

        for (i in 0 until count) {
            val page = renderer.openPage(i)
            val scale = 2.0f
            val bmp = Bitmap.createBitmap((page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            page.close()

            val imgFile = File(outputDir, "${sourceFile.nameWithoutExtension}_page_${i + 1}.jpg")
            FileOutputStream(imgFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            bmp.recycle()
            extractedImages.add(imgFile)
        }

        renderer.close()
        pfd.close()
        extractedImages
    }

    // ==========================================
    // 8. RENDER SINGLE PAGE TO BITMAP (FOR COMPOSE VIEWER)
    // ==========================================
    suspend fun renderPageToBitmap(
        file: File,
        pageIndex: Int,
        targetWidth: Int = 1080
    ): Bitmap? = withContext(Dispatchers.IO) {
        try {
            if (!file.exists()) return@withContext null
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            if (pageIndex !in 0 until renderer.pageCount) {
                renderer.close()
                pfd.close()
                return@withContext null
            }
            val page = renderer.openPage(pageIndex)
            val aspect = page.height.toFloat() / page.width.toFloat()
            val targetHeight = (targetWidth * aspect).toInt()

            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
            renderer.close()
            pfd.close()
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    fun getPageCount(file: File): Int {
        return try {
            if (!file.exists()) return 0
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            val count = renderer.pageCount
            renderer.close()
            pfd.close()
            count
        } catch (_: Exception) {
            0
        }
    }

    // Helper: Copy URI to cache file for operations
    fun copyUriToTempFile(context: Context, uri: Uri, prefix: String = "imported"): File? {
        return try {
            val outFile = File(context.cacheDir, "${prefix}_${System.currentTimeMillis()}.pdf")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
            if (outFile.exists() && outFile.length() > 0) outFile else null
        } catch (_: Exception) {
            null
        }
    }

    private fun generateThumbnail(context: Context, pdfFile: File): String? {
        return try {
            val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            if (renderer.pageCount > 0) {
                val page = renderer.openPage(0)
                val thumbW = 280
                val aspect = page.height.toFloat() / page.width.toFloat()
                val thumbH = (thumbW * aspect).toInt().coerceIn(100, 500)

                val bitmap = Bitmap.createBitmap(thumbW, thumbH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()
                renderer.close()
                pfd.close()

                val thumbFile = File(getThumbnailDir(context), "thumb_${pdfFile.nameWithoutExtension}.png")
                FileOutputStream(thumbFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 90, fos)
                }
                bitmap.recycle()
                thumbFile.absolutePath
            } else {
                renderer.close()
                pfd.close()
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun loadBitmapFromUri(
        context: Context,
        uri: Uri,
        rotation: Float,
        colorFilter: ImageColorFilter
    ): Bitmap? {
        return try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            var srcBmp = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()

            if (srcBmp == null) return null

            // Apply rotation if needed
            if (rotation != 0f) {
                val matrix = android.graphics.Matrix()
                matrix.postRotate(rotation)
                val rotated = Bitmap.createBitmap(srcBmp, 0, 0, srcBmp.width, srcBmp.height, matrix, true)
                if (rotated != srcBmp) {
                    srcBmp.recycle()
                    srcBmp = rotated
                }
            }

            // Apply Color Filter if needed
            when (colorFilter) {
                ImageColorFilter.ORIGINAL -> srcBmp
                ImageColorFilter.GRAYSCALE -> {
                    val grayBmp = Bitmap.createBitmap(srcBmp.width, srcBmp.height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(grayBmp)
                    val paint = Paint()
                    val cm = ColorMatrix().apply { setSaturation(0f) }
                    paint.colorFilter = ColorMatrixColorFilter(cm)
                    canvas.drawBitmap(srcBmp, 0f, 0f, paint)
                    srcBmp.recycle()
                    grayBmp
                }
                ImageColorFilter.HIGH_CONTRAST -> {
                    val contrastBmp = Bitmap.createBitmap(srcBmp.width, srcBmp.height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(contrastBmp)
                    val paint = Paint()
                    val cm = ColorMatrix(
                        floatArrayOf(
                            1.5f, 0f, 0f, 0f, -40f,
                            0f, 1.5f, 0f, 0f, -40f,
                            0f, 0f, 1.5f, 0f, -40f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                    paint.colorFilter = ColorMatrixColorFilter(cm)
                    canvas.drawBitmap(srcBmp, 0f, 0f, paint)
                    srcBmp.recycle()
                    contrastBmp
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
