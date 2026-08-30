package com.example.data.repository

import com.example.data.db.PdfDocumentDao
import com.example.data.model.PdfDocumentEntity
import kotlinx.coroutines.flow.Flow
import java.io.File

class PdfRepository(private val dao: PdfDocumentDao) {
    val allDocuments: Flow<List<PdfDocumentEntity>> = dao.getAllDocuments()
    val favoriteDocuments: Flow<List<PdfDocumentEntity>> = dao.getFavoriteDocuments()
    val cloudSyncedDocuments: Flow<List<PdfDocumentEntity>> = dao.getCloudSyncedDocuments()

    fun getByCategory(category: String): Flow<List<PdfDocumentEntity>> = dao.getDocumentsByCategory(category)

    suspend fun getById(id: Long): PdfDocumentEntity? = dao.getDocumentById(id)

    suspend fun insert(document: PdfDocumentEntity): Long = dao.insertDocument(document)

    suspend fun update(document: PdfDocumentEntity) = dao.updateDocument(document)

    suspend fun delete(document: PdfDocumentEntity) {
        // Remove actual file if exists
        try {
            val file = File(document.filePath)
            if (file.exists()) file.delete()
            document.thumbnailPath?.let {
                val thumbFile = File(it)
                if (thumbFile.exists()) thumbFile.delete()
            }
        } catch (_: Exception) {}
        dao.deleteDocument(document)
    }

    suspend fun deleteById(id: Long) {
        val doc = dao.getDocumentById(id)
        if (doc != null) {
            delete(doc)
        } else {
            dao.deleteDocumentById(id)
        }
    }

    suspend fun toggleFavorite(id: Long, isFavorite: Boolean) = dao.toggleFavorite(id, isFavorite)

    suspend fun updateCloudStatus(id: Long, status: String, provider: String?, syncedAt: Long?) =
        dao.updateCloudStatus(id, status, provider, syncedAt)

    suspend fun rename(id: Long, newTitle: String) = dao.renameDocument(id, newTitle)
}
