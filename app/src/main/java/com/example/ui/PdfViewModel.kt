package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.AppDatabase
import com.example.data.model.PdfDocumentEntity
import com.example.data.repository.PdfRepository
import com.example.pdf.CloudSyncManager
import com.example.pdf.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PdfViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: PdfRepository
    private val context: Context get() = getApplication<Application>().applicationContext

    init {
        val db = AppDatabase.getDatabase(application)
        repository = PdfRepository(db.pdfDocumentDao())
        initSampleDocumentsIfEmpty()
    }

    // UI Tab Selection
    val currentTab = MutableStateFlow(0) // 0: Home, 1: Tools Studio, 2: Cloud Hub, 3: Vault / Docs

    // Search and Filters
    val searchQuery = MutableStateFlow("")
    val selectedCategoryFilter = MutableStateFlow("ALL") // ALL, CREATED, CONVERTED, MERGED, SPLIT, SCANNED, FAVORITES
    val sortOrder = MutableStateFlow("DATE_DESC") // DATE_DESC, DATE_ASC, NAME_ASC, SIZE_DESC

    // All documents flow
    private val rawDocuments = repository.allDocuments

    val filteredDocuments: StateFlow<List<PdfDocumentEntity>> = combine(
        rawDocuments,
        searchQuery,
        selectedCategoryFilter,
        sortOrder
    ) { docs, query, category, sort ->
        var list = docs
        if (category == "FAVORITES") {
            list = list.filter { it.isFavorite }
        } else if (category != "ALL") {
            list = list.filter { it.category.equals(category, ignoreCase = true) }
        }

        if (query.isNotBlank()) {
            list = list.filter {
                it.title.contains(query, ignoreCase = true) ||
                        (it.notes ?: "").contains(query, ignoreCase = true) ||
                        it.category.contains(query, ignoreCase = true)
            }
        }

        when (sort) {
            "DATE_DESC" -> list.sortedByDescending { it.updatedAt }
            "DATE_ASC" -> list.sortedBy { it.updatedAt }
            "NAME_ASC" -> list.sortedBy { it.title.lowercase() }
            "SIZE_DESC" -> list.sortedByDescending { it.fileSizeBytes }
            else -> list
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentDocuments: StateFlow<List<PdfDocumentEntity>> = rawDocuments.combine(searchQuery) { docs, query ->
        if (query.isBlank()) docs.take(6) else docs.filter { it.title.contains(query, ignoreCase = true) }.take(6)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Cloud Providers State
    val cloudProviders = MutableStateFlow(CloudSyncManager.getInitialProviders())
    val cloudSyncLogs = MutableStateFlow(CloudSyncManager.getSyncLogs())
    val isAutoBackupEnabled = MutableStateFlow(true)

    // Operation Progress State
    val isProcessing = MutableStateFlow(false)
    val processingMessage = MutableStateFlow("")
    val snackbarMessage = MutableStateFlow<String?>(null)

    // Active Selection for Modals / Viewer
    val viewingDocument = MutableStateFlow<PdfDocumentEntity?>(null)
    val activeDetailDocument = MutableStateFlow<PdfDocumentEntity?>(null)
    val documentToRename = MutableStateFlow<PdfDocumentEntity?>(null)
    val documentToDelete = MutableStateFlow<PdfDocumentEntity?>(null)

    // Active Tool Dialogs
    val showImageToPdfDialog = MutableStateFlow(false)
    val showTextToPdfDialog = MutableStateFlow(false)
    val showMergePdfDialog = MutableStateFlow(false)
    val showSplitPdfDialog = MutableStateFlow(false)
    val showWatermarkDialog = MutableStateFlow(false)
    val showReorderRotateDialog = MutableStateFlow(false)
    val showPdfToImagesDialog = MutableStateFlow(false)

    // =========================================================================
    // INITIAL SAMPLES
    // =========================================================================
    private fun initSampleDocumentsIfEmpty() {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = repository.allDocuments
            // Check if any exists
            val firstList = existing.firstOrNull()
            if (firstList.isNullOrEmpty()) {
                // Generate a welcome document
                try {
                    val welcomeResult = PdfEngine.createPdfFromTextDocument(
                        context = context,
                        config = PdfEngine.TextDocumentConfig(
                            title = "Welcome to PDF Studio",
                            subtitle = "Your All-in-One Modern PDF Companion",
                            bodyContent = "Welcome to PDF Studio! This application provides powerful tools for creating, converting, merging, splitting, watermarking, and syncing PDF documents.\n\n" +
                                    "Key Features Available:\n" +
                                    "- Convert Multiple Images to crisp PDF with customizable page sizes, orientation & image filters.\n" +
                                    "- Create Rich Text Documents, Invoices, Letters & Executive Reports.\n" +
                                    "- Merge multiple PDF files into one clean document with page reordering.\n" +
                                    "- Split & Extract specific pages or page ranges.\n" +
                                    "- Add customizable Text Watermarks with opacity, angle and color controls.\n" +
                                    "- Reorder, Rotate (90°, 180°, 270°) and delete unwanted pages.\n" +
                                    "- Extract PDF pages as high-resolution JPG images.\n" +
                                    "- Cloud Storage Integration with Google Drive, OneDrive, Dropbox & Storage Access Framework.\n\n" +
                                    "Tap any tool to get started!",
                            authorName = "PDF Studio Team",
                            template = PdfEngine.DocumentTemplate.EXECUTIVE_REPORT,
                            accentColor = 0xFF4F46E5.toInt()
                        )
                    )

                    val welcomeEntity = PdfDocumentEntity(
                        title = "Welcome to PDF Studio",
                        filePath = welcomeResult.file.absolutePath,
                        fileSizeBytes = welcomeResult.file.length(),
                        pageCount = welcomeResult.pageCount,
                        category = "CREATED",
                        isFavorite = true,
                        cloudSyncStatus = "SYNCED",
                        cloudProvider = "Google Drive",
                        cloudSyncedAt = System.currentTimeMillis(),
                        thumbnailPath = welcomeResult.thumbnailPath,
                        notes = "Getting started guide & feature overview"
                    )
                    repository.insert(welcomeEntity)

                    // Also create a sample Business Invoice
                    val invoiceResult = PdfEngine.createPdfFromTextDocument(
                        context = context,
                        config = PdfEngine.TextDocumentConfig(
                            title = "Consulting Invoice #INV-2026",
                            subtitle = "Mobile Architecture & PDF Design Services",
                            bodyContent = "Client: Apex Digital Solutions Inc.\nProject: Cross-Platform Document Pipeline Integration\n\n" +
                                    "Services Rendered:\n" +
                                    "- System Architecture & Compose UI Design: $1,450.00\n" +
                                    "- Native Android PDF Rendering Engine: $1,800.00\n" +
                                    "- Cloud Storage & Sync Infrastructure: $950.00\n" +
                                    "- Performance Optimization & Verification: $600.00\n\n" +
                                    "Total Balance Due: $4,800.00\nPayment Terms: Net 30 Days\n\nThank you for your business!",
                            authorName = "Apex Mobile Studio",
                            template = PdfEngine.DocumentTemplate.BUSINESS_INVOICE,
                            accentColor = 0xFF0284C7.toInt()
                        )
                    )

                    val invoiceEntity = PdfDocumentEntity(
                        title = "Consulting Invoice #INV-2026",
                        filePath = invoiceResult.file.absolutePath,
                        fileSizeBytes = invoiceResult.file.length(),
                        pageCount = invoiceResult.pageCount,
                        category = "CREATED",
                        isFavorite = false,
                        cloudSyncStatus = "LOCAL_ONLY",
                        thumbnailPath = invoiceResult.thumbnailPath,
                        notes = "Sample business billing invoice"
                    )
                    repository.insert(invoiceEntity)
                } catch (_: Exception) {}
            }
        }
    }

    // =========================================================================
    // CREATION ACTIONS
    // =========================================================================
    fun createImagePdf(
        images: List<PdfEngine.ImageSourceItem>,
        documentName: String,
        pageSize: PdfEngine.PageSizeOption,
        orientation: PdfEngine.PageOrientation,
        colorFilter: PdfEngine.ImageColorFilter,
        marginDp: Int
    ) {
        if (images.isEmpty()) {
            showToast("Please select at least one image")
            return
        }
        viewModelScope.launch {
            isProcessing.value = true
            processingMessage.value = "Converting ${images.size} image(s) to PDF..."
            try {
                val result = PdfEngine.createPdfFromImages(
                    context = context,
                    images = images,
                    documentName = documentName.ifBlank { "Images_Document" },
                    pageSize = pageSize,
                    orientation = orientation,
                    colorFilter = colorFilter,
                    marginDp = marginDp
                )
                val entity = PdfDocumentEntity(
                    title = documentName.ifBlank { "Images_Document" },
                    filePath = result.file.absolutePath,
                    fileSizeBytes = result.file.length(),
                    pageCount = result.pageCount,
                    category = "CONVERTED",
                    thumbnailPath = result.thumbnailPath,
                    notes = "${images.size} image(s) converted"
                )
                val id = repository.insert(entity)
                showToast("PDF created successfully! (${result.pageCount} pages)")
                showImageToPdfDialog.value = false
                val insertedDoc = repository.getById(id)
                if (insertedDoc != null) {
                    viewingDocument.value = insertedDoc
                }
            } catch (e: Exception) {
                showToast("Failed to create PDF: ${e.message}")
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun createTextDocumentPdf(
        config: PdfEngine.TextDocumentConfig
    ) {
        if (config.title.isBlank() || config.bodyContent.isBlank()) {
            showToast("Please provide document title and content")
            return
        }
        viewModelScope.launch {
            isProcessing.value = true
            processingMessage.value = "Compiling document layout..."
            try {
                val result = PdfEngine.createPdfFromTextDocument(
                    context = context,
                    config = config
                )
                val entity = PdfDocumentEntity(
                    title = config.title,
                    filePath = result.file.absolutePath,
                    fileSizeBytes = result.file.length(),
                    pageCount = result.pageCount,
                    category = "CREATED",
                    thumbnailPath = result.thumbnailPath,
                    notes = "${config.template.name} • ${config.authorName}"
                )
                val id = repository.insert(entity)
                showToast("Document PDF created! (${result.pageCount} pages)")
                showTextToPdfDialog.value = false
                val insertedDoc = repository.getById(id)
                if (insertedDoc != null) {
                    viewingDocument.value = insertedDoc
                }
            } catch (e: Exception) {
                showToast("Failed to create document: ${e.message}")
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun mergePdfs(
        sourceFiles: List<File>,
        outputTitle: String
    ) {
        if (sourceFiles.size < 2) {
            showToast("Please select at least 2 PDF files to merge")
            return
        }
        viewModelScope.launch {
            isProcessing.value = true
            processingMessage.value = "Merging ${sourceFiles.size} PDF documents..."
            try {
                val result = PdfEngine.mergePdfFiles(
                    context = context,
                    sourcePdfFiles = sourceFiles,
                    outputTitle = outputTitle.ifBlank { "Merged_Document" }
                )
                val entity = PdfDocumentEntity(
                    title = outputTitle.ifBlank { "Merged_Document" },
                    filePath = result.file.absolutePath,
                    fileSizeBytes = result.file.length(),
                    pageCount = result.pageCount,
                    category = "MERGED",
                    thumbnailPath = result.thumbnailPath,
                    notes = "Merged from ${sourceFiles.size} PDF files"
                )
                val id = repository.insert(entity)
                showToast("Merged into new PDF (${result.pageCount} total pages)")
                showMergePdfDialog.value = false
                val insertedDoc = repository.getById(id)
                if (insertedDoc != null) {
                    viewingDocument.value = insertedDoc
                }
            } catch (e: Exception) {
                showToast("Merge failed: ${e.message}")
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun splitPdf(
        sourceFile: File,
        pagesToExtract: List<Int>,
        outputTitle: String
    ) {
        if (pagesToExtract.isEmpty()) {
            showToast("Please select at least one page to extract")
            return
        }
        viewModelScope.launch {
            isProcessing.value = true
            processingMessage.value = "Extracting ${pagesToExtract.size} page(s)..."
            try {
                val result = PdfEngine.splitPdfFile(
                    context = context,
                    sourceFile = sourceFile,
                    pagesToExtract = pagesToExtract,
                    outputTitle = outputTitle.ifBlank { "${sourceFile.nameWithoutExtension}_Extract" }
                )
                val entity = PdfDocumentEntity(
                    title = outputTitle.ifBlank { "${sourceFile.nameWithoutExtension}_Extract" },
                    filePath = result.file.absolutePath,
                    fileSizeBytes = result.file.length(),
                    pageCount = result.pageCount,
                    category = "SPLIT",
                    thumbnailPath = result.thumbnailPath,
                    notes = "Extracted ${pagesToExtract.size} pages from ${sourceFile.name}"
                )
                val id = repository.insert(entity)
                showToast("Extracted ${result.pageCount} page(s) successfully!")
                showSplitPdfDialog.value = false
                val insertedDoc = repository.getById(id)
                if (insertedDoc != null) {
                    viewingDocument.value = insertedDoc
                }
            } catch (e: Exception) {
                showToast("Split failed: ${e.message}")
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun addWatermark(
        sourceFile: File,
        config: PdfEngine.WatermarkConfig,
        outputTitle: String
    ) {
        if (config.text.isBlank()) {
            showToast("Please enter watermark text")
            return
        }
        viewModelScope.launch {
            isProcessing.value = true
            processingMessage.value = "Applying watermark '${config.text}'..."
            try {
                val result = PdfEngine.addWatermarkToPdf(
                    context = context,
                    sourceFile = sourceFile,
                    config = config,
                    outputTitle = outputTitle.ifBlank { "${sourceFile.nameWithoutExtension}_Watermarked" }
                )
                val entity = PdfDocumentEntity(
                    title = outputTitle.ifBlank { "${sourceFile.nameWithoutExtension}_Watermarked" },
                    filePath = result.file.absolutePath,
                    fileSizeBytes = result.file.length(),
                    pageCount = result.pageCount,
                    category = "WATERMARKED",
                    thumbnailPath = result.thumbnailPath,
                    notes = "Watermark: '${config.text}'"
                )
                val id = repository.insert(entity)
                showToast("Watermark added to ${result.pageCount} pages!")
                showWatermarkDialog.value = false
                val insertedDoc = repository.getById(id)
                if (insertedDoc != null) {
                    viewingDocument.value = insertedDoc
                }
            } catch (e: Exception) {
                showToast("Watermark failed: ${e.message}")
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun reorderAndRotate(
        sourceFile: File,
        transforms: List<PdfEngine.PageTransform>,
        outputTitle: String
    ) {
        if (transforms.isEmpty()) {
            showToast("No pages selected")
            return
        }
        viewModelScope.launch {
            isProcessing.value = true
            processingMessage.value = "Reordering and rotating pages..."
            try {
                val result = PdfEngine.reorderAndRotatePdf(
                    context = context,
                    sourceFile = sourceFile,
                    transforms = transforms,
                    outputTitle = outputTitle.ifBlank { "${sourceFile.nameWithoutExtension}_Modified" }
                )
                val entity = PdfDocumentEntity(
                    title = outputTitle.ifBlank { "${sourceFile.nameWithoutExtension}_Modified" },
                    filePath = result.file.absolutePath,
                    fileSizeBytes = result.file.length(),
                    pageCount = result.pageCount,
                    category = "EDITED",
                    thumbnailPath = result.thumbnailPath,
                    notes = "Reordered & Rotated (${result.pageCount} pages)"
                )
                val id = repository.insert(entity)
                showToast("Pages reordered and saved successfully!")
                showReorderRotateDialog.value = false
                val insertedDoc = repository.getById(id)
                if (insertedDoc != null) {
                    viewingDocument.value = insertedDoc
                }
            } catch (e: Exception) {
                showToast("Page edit failed: ${e.message}")
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun extractPdfToImages(sourceFile: File) {
        viewModelScope.launch {
            isProcessing.value = true
            processingMessage.value = "Extracting all pages to images..."
            try {
                val images = PdfEngine.extractPdfPagesToImages(context, sourceFile)
                showToast("Extracted ${images.size} high-res images to gallery/cache!")
                showPdfToImagesDialog.value = false
            } catch (e: Exception) {
                showToast("Image extraction failed: ${e.message}")
            } finally {
                isProcessing.value = false
            }
        }
    }

    // =========================================================================
    // CLOUD INTEGRATION & BACKUP
    // =========================================================================
    fun syncDocumentToCloud(document: PdfDocumentEntity, providerName: String = "Google Drive") {
        viewModelScope.launch {
            isProcessing.value = true
            processingMessage.value = "Backing up '${document.title}' to $providerName..."
            try {
                val file = File(document.filePath)
                val targetProvider = cloudProviders.value.find { it.name == providerName } ?: cloudProviders.value.first()
                val success = CloudSyncManager.simulateUploadToCloud(document.title, file, targetProvider)
                if (success) {
                    repository.updateCloudStatus(
                        id = document.id,
                        status = "SYNCED",
                        provider = providerName,
                        syncedAt = System.currentTimeMillis()
                    )
                    cloudSyncLogs.value = CloudSyncManager.getSyncLogs()
                    showToast("Synced '${document.title}' to $providerName!")
                }
            } catch (e: Exception) {
                showToast("Cloud sync error: ${e.message}")
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun backupAllToCloud(providerName: String = "Google Drive") {
        viewModelScope.launch {
            val docs = rawDocuments.stateIn(viewModelScope).value
            if (docs.isEmpty()) {
                showToast("No documents to backup")
                return@launch
            }
            isProcessing.value = true
            processingMessage.value = "Backing up ${docs.size} document(s) to $providerName..."
            try {
                for (doc in docs) {
                    val file = File(doc.filePath)
                    if (file.exists()) {
                        val targetProvider = cloudProviders.value.find { it.name == providerName } ?: cloudProviders.value.first()
                        CloudSyncManager.simulateUploadToCloud(doc.title, file, targetProvider)
                        repository.updateCloudStatus(doc.id, "SYNCED", providerName, System.currentTimeMillis())
                    }
                }
                cloudSyncLogs.value = CloudSyncManager.getSyncLogs()
                showToast("All ${docs.size} documents backed up to $providerName!")
            } catch (e: Exception) {
                showToast("Backup error: ${e.message}")
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun toggleCloudProvider(providerId: String) {
        val list = cloudProviders.value.map { provider ->
            if (provider.id == providerId) {
                val newStatus = !provider.isConnected
                if (newStatus) {
                    CloudSyncManager.addCustomLog("Connected ${provider.name}", provider.name, "AUTH", "Connected successfully")
                } else {
                    CloudSyncManager.addCustomLog("Disconnected ${provider.name}", provider.name, "AUTH", "Disconnected account")
                }
                provider.copy(
                    isConnected = newStatus,
                    accountName = if (newStatus) "user@cloud.net" else null,
                    lastSyncTimestamp = if (newStatus) System.currentTimeMillis() else null
                )
            } else provider
        }
        cloudProviders.value = list
        cloudSyncLogs.value = CloudSyncManager.getSyncLogs()
    }

    fun saveToStorageAccessUri(document: PdfDocumentEntity, destinationUri: Uri) {
        viewModelScope.launch {
            isProcessing.value = true
            processingMessage.value = "Exporting to storage..."
            try {
                val file = File(document.filePath)
                val success = CloudSyncManager.savePdfToStorageAccessUri(context, file, destinationUri)
                if (success) {
                    showToast("Exported '${document.title}.pdf' successfully!")
                    cloudSyncLogs.value = CloudSyncManager.getSyncLogs()
                } else {
                    showToast("Failed to save to selected location")
                }
            } catch (e: Exception) {
                showToast("Export error: ${e.message}")
            } finally {
                isProcessing.value = false
            }
        }
    }

    fun importExternalPdf(uri: Uri) {
        viewModelScope.launch {
            isProcessing.value = true
            processingMessage.value = "Importing PDF document..."
            try {
                val tempFile = PdfEngine.copyUriToTempFile(context, uri, "imported")
                if (tempFile != null) {
                    val pageCount = PdfEngine.getPageCount(tempFile)
                    val title = tempFile.nameWithoutExtension.replace("imported_", "Imported_Doc_")
                    val entity = PdfDocumentEntity(
                        title = title,
                        filePath = tempFile.absolutePath,
                        fileSizeBytes = tempFile.length(),
                        pageCount = maxOf(1, pageCount),
                        category = "CLOUD",
                        thumbnailPath = null,
                        notes = "Imported from external file picker"
                    )
                    val id = repository.insert(entity)
                    showToast("Imported PDF successfully! ($pageCount pages)")
                    val insertedDoc = repository.getById(id)
                    if (insertedDoc != null) {
                        viewingDocument.value = insertedDoc
                    }
                } else {
                    showToast("Unable to read PDF file")
                }
            } catch (e: Exception) {
                showToast("Import error: ${e.message}")
            } finally {
                isProcessing.value = false
            }
        }
    }

    // =========================================================================
    // DOCUMENT MANAGEMENT (TOGGLE FAVORITE, RENAME, DELETE, SHARE, PRINT)
    // =========================================================================
    fun toggleFavorite(document: PdfDocumentEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(document.id, !document.isFavorite)
        }
    }

    fun renameDocument(id: Long, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch {
            repository.rename(id, newTitle.trim())
            documentToRename.value = null
            showToast("Renamed to '$newTitle'")
        }
    }

    fun deleteDocument(document: PdfDocumentEntity) {
        viewModelScope.launch {
            repository.delete(document)
            documentToDelete.value = null
            if (viewingDocument.value?.id == document.id) {
                viewingDocument.value = null
            }
            if (activeDetailDocument.value?.id == document.id) {
                activeDetailDocument.value = null
            }
            showToast("Deleted '${document.title}'")
        }
    }

    fun shareDocument(document: PdfDocumentEntity) {
        try {
            val file = File(document.filePath)
            if (!file.exists()) {
                showToast("File not found on device")
                return
            }
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, document.title)
                putExtra(Intent.EXTRA_TEXT, "Sharing PDF document: ${document.title}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(shareIntent, "Share PDF Document").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            showToast("Sharing failed: ${e.message}")
        }
    }

    fun printDocument(document: PdfDocumentEntity) {
        try {
            val file = File(document.filePath)
            if (!file.exists()) {
                showToast("File not found on device")
                return
            }
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            if (printManager != null) {
                val printAdapter = object : android.print.PrintDocumentAdapter() {
                    override fun onLayout(
                        oldAttributes: PrintAttributes?,
                        newAttributes: PrintAttributes?,
                        cancellationSignal: android.os.CancellationSignal?,
                        callback: LayoutResultCallback?,
                        extras: android.os.Bundle?
                    ) {
                        if (cancellationSignal?.isCanceled == true) {
                            callback?.onLayoutCancelled()
                            return
                        }
                        val info = android.print.PrintDocumentInfo.Builder("${document.title}.pdf")
                            .setContentType(android.print.PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                            .setPageCount(document.pageCount)
                            .build()
                        callback?.onLayoutFinished(info, true)
                    }

                    override fun onWrite(
                        pages: Array<out android.print.PageRange>?,
                        destination: android.os.ParcelFileDescriptor?,
                        cancellationSignal: android.os.CancellationSignal?,
                        callback: WriteResultCallback?
                    ) {
                        try {
                            java.io.FileInputStream(file).use { input ->
                                java.io.FileOutputStream(destination?.fileDescriptor).use { output ->
                                    input.copyTo(output)
                                }
                            }
                            callback?.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES))
                        } catch (e: Exception) {
                            callback?.onWriteFailed(e.message)
                        }
                    }
                }
                printManager.print("PDF Studio - ${document.title}", printAdapter, PrintAttributes.Builder().build())
            } else {
                showToast("Print service unavailable")
            }
        } catch (e: Exception) {
            showToast("Print error: ${e.message}")
        }
    }

    private fun showToast(msg: String) {
        viewModelScope.launch(Dispatchers.Main) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }
}
