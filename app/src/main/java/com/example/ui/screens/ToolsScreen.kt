package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.PdfViewModel

@Composable
fun ToolsScreen(viewModel: PdfViewModel) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Section 1: Conversion & Creation Studio
        item {
            ToolCategorySection(
                title = "Create & Convert",
                subtitle = "Generate high-grade PDFs from images, text & notes"
            ) {
                ToolStudioRowItem(
                    title = "Images to PDF",
                    description = "Combine single or multiple gallery photos into a styled multi-page PDF with custom margins and filters.",
                    icon = Icons.Default.Image,
                    accentColor = Color(0xFF4F46E5),
                    tag = "tool_images_to_pdf",
                    onClick = { viewModel.showImageToPdfDialog.value = true }
                )

                Spacer(modifier = Modifier.height(10.dp))

                ToolStudioRowItem(
                    title = "Text & Note to PDF",
                    description = "Write formatted notes, formal letters, reports and business invoices with custom typography and date headers.",
                    icon = Icons.Default.EditNote,
                    accentColor = Color(0xFF0284C7),
                    tag = "tool_text_to_pdf",
                    onClick = { viewModel.showTextToPdfDialog.value = true }
                )

                Spacer(modifier = Modifier.height(10.dp))

                ToolStudioRowItem(
                    title = "PDF to Image Gallery",
                    description = "Extract high-resolution JPG image files from all pages of any PDF document directly to your device.",
                    icon = Icons.Default.Collections,
                    accentColor = Color(0xFF059669),
                    tag = "tool_pdf_to_images",
                    onClick = { viewModel.showPdfToImagesDialog.value = true }
                )
            }
        }

        // Section 2: Merge, Split & Structure
        item {
            ToolCategorySection(
                title = "Merge & Split Studio",
                subtitle = "Reorganize, combine, or extract pages easily"
            ) {
                ToolStudioRowItem(
                    title = "Merge Multiple PDFs",
                    description = "Combine two or more PDF files into a single seamless document with page reordering and custom naming.",
                    icon = Icons.Default.MergeType,
                    accentColor = Color(0xFF7C3AED),
                    tag = "tool_merge_pdfs",
                    onClick = { viewModel.showMergePdfDialog.value = true }
                )

                Spacer(modifier = Modifier.height(10.dp))

                ToolStudioRowItem(
                    title = "Split & Page Extractor",
                    description = "Extract selected page ranges (e.g. pages 1, 3-5) or split PDF into clean independent documents.",
                    icon = Icons.Default.CallSplit,
                    accentColor = Color(0xFFD97706),
                    tag = "tool_split_pdf",
                    onClick = { viewModel.showSplitPdfDialog.value = true }
                )

                Spacer(modifier = Modifier.height(10.dp))

                ToolStudioRowItem(
                    title = "Reorder & Rotate Pages",
                    description = "Rotate individual pages by 90°, 180°, 270°, rearrange sequence order, or remove unwanted pages.",
                    icon = Icons.Default.RotateRight,
                    accentColor = Color(0xFF0891B2),
                    tag = "tool_reorder_rotate",
                    onClick = { viewModel.showReorderRotateDialog.value = true }
                )
            }
        }

        // Section 3: Security & Watermarking
        item {
            ToolCategorySection(
                title = "Protect & Cloud Vault",
                subtitle = "Watermark documents and cloud backup sync"
            ) {
                ToolStudioRowItem(
                    title = "Add Text Watermark",
                    description = "Overlay diagonal semi-transparent watermarks (e.g., 'CONFIDENTIAL', 'DRAFT', 'APPROVED') on all pages.",
                    icon = Icons.Default.Security,
                    accentColor = Color(0xFFDB2777),
                    tag = "tool_watermark",
                    onClick = { viewModel.showWatermarkDialog.value = true }
                )

                Spacer(modifier = Modifier.height(10.dp))

                ToolStudioRowItem(
                    title = "Backup to Cloud Drive",
                    description = "Sync and safeguard all generated documents to Google Drive, Microsoft OneDrive, and Dropbox.",
                    icon = Icons.Default.CloudUpload,
                    accentColor = Color(0xFF0284C7),
                    tag = "tool_cloud_backup",
                    onClick = { viewModel.backupAllToCloud("Google Drive") }
                )
            }
        }
    }
}

@Composable
fun ToolCategorySection(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@Composable
fun ToolStudioRowItem(
    title: String,
    description: String,
    icon: ImageVector,
    accentColor: Color,
    tag: String,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accentColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
            }
        }
    }
}
