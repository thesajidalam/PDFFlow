package com.example

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.PdfViewModel
import com.example.ui.components.AppBottomNavigation
import com.example.ui.components.AppHeader
import com.example.ui.components.ProgressOverlay
import com.example.ui.dialogs.DeleteConfirmDialog
import com.example.ui.dialogs.ExportSafDialog
import com.example.ui.dialogs.ImageToPdfDialog
import com.example.ui.dialogs.MergePdfDialog
import com.example.ui.dialogs.PdfToImagesDialog
import com.example.ui.dialogs.PdfViewerDialog
import com.example.ui.dialogs.RenameDocumentDialog
import com.example.ui.dialogs.ReorderRotateDialog
import com.example.ui.dialogs.SplitPdfDialog
import com.example.ui.dialogs.TextToPdfDialog
import com.example.ui.dialogs.WatermarkDialog
import com.example.ui.screens.CloudScreen
import com.example.ui.screens.DocumentsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                PdfStudioApp()
            }
        }
    }
}

@Composable
fun PdfStudioApp(viewModel: PdfViewModel = viewModel()) {
    val currentTab by viewModel.currentTab.collectAsState()
    val allDocs by viewModel.filteredDocuments.collectAsState()
    val isProcessing by viewModel.isProcessing.collectAsState()
    val processingMessage by viewModel.processingMessage.collectAsState()

    // Dialog state collectors
    val viewingDoc by viewModel.viewingDocument.collectAsState()
    val detailDoc by viewModel.activeDetailDocument.collectAsState()
    val renameDoc by viewModel.documentToRename.collectAsState()
    val deleteDoc by viewModel.documentToDelete.collectAsState()

    val showImageToPdf by viewModel.showImageToPdfDialog.collectAsState()
    val showTextToPdf by viewModel.showTextToPdfDialog.collectAsState()
    val showMergePdf by viewModel.showMergePdfDialog.collectAsState()
    val showSplitPdf by viewModel.showSplitPdfDialog.collectAsState()
    val showWatermark by viewModel.showWatermarkDialog.collectAsState()
    val showReorderRotate by viewModel.showReorderRotateDialog.collectAsState()
    val showPdfToImages by viewModel.showPdfToImagesDialog.collectAsState()

    // External PDF import launcher
    val importPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importExternalPdf(uri)
        }
    }

    Scaffold(
        topBar = {
            AppHeader(
                onImportPdfClick = { importPdfLauncher.launch("application/pdf") },
                onCloudClick = { viewModel.currentTab.value = 2 },
                cloudSyncCount = allDocs.count { it.cloudSyncStatus == "SYNCED" }
            )
        },
        bottomBar = {
            AppBottomNavigation(
                selectedTab = currentTab,
                onTabSelected = { viewModel.currentTab.value = it }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Crossfade(targetState = currentTab, label = "TabCrossfade") { tab ->
                when (tab) {
                    0 -> HomeScreen(
                        viewModel = viewModel,
                        onNavigateToTab = { viewModel.currentTab.value = it }
                    )
                    1 -> ToolsScreen(viewModel = viewModel)
                    2 -> CloudScreen(viewModel = viewModel)
                    3 -> DocumentsScreen(viewModel = viewModel)
                }
            }

            // Global Processing Overlay
            ProgressOverlay(
                isProcessing = isProcessing,
                message = processingMessage
            )
        }
    }

    // Active Dialogs
    if (showImageToPdf) {
        ImageToPdfDialog(
            viewModel = viewModel,
            onDismiss = { viewModel.showImageToPdfDialog.value = false }
        )
    }

    if (showTextToPdf) {
        TextToPdfDialog(
            viewModel = viewModel,
            onDismiss = { viewModel.showTextToPdfDialog.value = false }
        )
    }

    if (showMergePdf) {
        MergePdfDialog(
            viewModel = viewModel,
            onDismiss = { viewModel.showMergePdfDialog.value = false }
        )
    }

    if (showSplitPdf) {
        SplitPdfDialog(
            viewModel = viewModel,
            onDismiss = { viewModel.showSplitPdfDialog.value = false }
        )
    }

    if (showWatermark) {
        WatermarkDialog(
            viewModel = viewModel,
            onDismiss = { viewModel.showWatermarkDialog.value = false }
        )
    }

    if (showReorderRotate) {
        ReorderRotateDialog(
            viewModel = viewModel,
            onDismiss = { viewModel.showReorderRotateDialog.value = false }
        )
    }

    if (showPdfToImages) {
        PdfToImagesDialog(
            viewModel = viewModel,
            onDismiss = { viewModel.showPdfToImagesDialog.value = false }
        )
    }

    viewingDoc?.let { doc ->
        PdfViewerDialog(
            document = doc,
            viewModel = viewModel,
            onDismiss = { viewModel.viewingDocument.value = null }
        )
    }

    detailDoc?.let { doc ->
        ExportSafDialog(
            document = doc,
            viewModel = viewModel,
            onDismiss = { viewModel.activeDetailDocument.value = null }
        )
    }

    renameDoc?.let { doc ->
        RenameDocumentDialog(
            document = doc,
            onConfirm = { newTitle ->
                viewModel.renameDocument(doc.id, newTitle)
            },
            onDismiss = { viewModel.documentToRename.value = null }
        )
    }

    deleteDoc?.let { doc ->
        DeleteConfirmDialog(
            document = doc,
            onConfirm = {
                viewModel.deleteDocument(doc)
            },
            onDismiss = { viewModel.documentToDelete.value = null }
        )
    }
}
