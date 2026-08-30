package com.example.pdf

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CloudSyncManager {

    data class CloudProviderInfo(
        val id: String,
        val name: String,
        val iconName: String,
        val isConnected: Boolean,
        val accountName: String?,
        val usedSpaceMb: Float,
        val totalSpaceMb: Float,
        val lastSyncTimestamp: Long?
    )

    data class CloudSyncLog(
        val id: Long = System.currentTimeMillis(),
        val documentTitle: String,
        val providerName: String,
        val action: String, // "UPLOAD", "BACKUP", "EXPORT", "DOWNLOAD"
        val timestamp: Long = System.currentTimeMillis(),
        val isSuccess: Boolean = true,
        val details: String = ""
    )

    private val syncLogs = mutableListOf<CloudSyncLog>()

    fun getInitialProviders(): List<CloudProviderInfo> {
        return listOf(
            CloudProviderInfo(
                id = "gdrive",
                name = "Google Drive",
                iconName = "gdrive",
                isConnected = true,
                accountName = "sajidalamhere@gmail.com",
                usedSpaceMb = 1420.5f,
                totalSpaceMb = 15360.0f,
                lastSyncTimestamp = System.currentTimeMillis() - 1000 * 60 * 15
            ),
            CloudProviderInfo(
                id = "onedrive",
                name = "Microsoft OneDrive",
                iconName = "onedrive",
                isConnected = false,
                accountName = null,
                usedSpaceMb = 0f,
                totalSpaceMb = 5120.0f,
                lastSyncTimestamp = null
            ),
            CloudProviderInfo(
                id = "dropbox",
                name = "Dropbox",
                iconName = "dropbox",
                isConnected = false,
                accountName = null,
                usedSpaceMb = 0f,
                totalSpaceMb = 2048.0f,
                lastSyncTimestamp = null
            ),
            CloudProviderInfo(
                id = "nextcloud",
                name = "Nextcloud / WebDAV",
                iconName = "nextcloud",
                isConnected = false,
                accountName = null,
                usedSpaceMb = 0f,
                totalSpaceMb = 10240.0f,
                lastSyncTimestamp = null
            )
        )
    }

    suspend fun simulateUploadToCloud(
        documentTitle: String,
        file: File,
        provider: CloudProviderInfo
    ): Boolean = withContext(Dispatchers.IO) {
        delay(1200) // Realistic upload network transfer simulation
        val log = CloudSyncLog(
            documentTitle = documentTitle,
            providerName = provider.name,
            action = "BACKUP",
            timestamp = System.currentTimeMillis(),
            isSuccess = true,
            details = "Backed up ${(file.length() / 1024).toInt()} KB to ${provider.name} root/PDFStudio folder"
        )
        syncLogs.add(0, log)
        true
    }

    suspend fun savePdfToStorageAccessUri(
        context: Context,
        sourceFile: File,
        destinationUri: Uri
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openOutputStream(destinationUri)?.use { output ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(output)
                }
            }
            val log = CloudSyncLog(
                documentTitle = sourceFile.nameWithoutExtension,
                providerName = "Device / Cloud Storage",
                action = "EXPORT",
                timestamp = System.currentTimeMillis(),
                isSuccess = true,
                details = "Saved via Storage Access Framework"
            )
            syncLogs.add(0, log)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getSyncLogs(): List<CloudSyncLog> = syncLogs.toList()

    fun addCustomLog(title: String, provider: String, action: String, details: String) {
        syncLogs.add(0, CloudSyncLog(
            documentTitle = title,
            providerName = provider,
            action = action,
            timestamp = System.currentTimeMillis(),
            isSuccess = true,
            details = details
        ))
    }
}
