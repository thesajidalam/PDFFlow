package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pdf_documents")
data class PdfDocumentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val filePath: String,
    val fileSizeBytes: Long = 0L,
    val pageCount: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val category: String = "CREATED", // CREATED, CONVERTED, MERGED, SPLIT, SCANNED, WATERMARKED, CLOUD
    val isFavorite: Boolean = false,
    val cloudSyncStatus: String = "LOCAL_ONLY", // LOCAL_ONLY, SYNCED, UPLOADING, BACKED_UP
    val cloudProvider: String? = null, // "Google Drive", "OneDrive", "Dropbox", "Nextcloud"
    val cloudSyncedAt: Long? = null,
    val thumbnailPath: String? = null,
    val notes: String? = null
)
