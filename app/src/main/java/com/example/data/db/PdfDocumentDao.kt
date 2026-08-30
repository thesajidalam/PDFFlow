package com.example.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.PdfDocumentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfDocumentDao {
    @Query("SELECT * FROM pdf_documents ORDER BY updatedAt DESC")
    fun getAllDocuments(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE isFavorite = 1 ORDER BY updatedAt DESC")
    fun getFavoriteDocuments(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE category = :category ORDER BY updatedAt DESC")
    fun getDocumentsByCategory(category: String): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE cloudSyncStatus = 'SYNCED' OR cloudSyncStatus = 'BACKED_UP' ORDER BY updatedAt DESC")
    fun getCloudSyncedDocuments(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE id = :id LIMIT 1")
    suspend fun getDocumentById(id: Long): PdfDocumentEntity?

    @Query("SELECT * FROM pdf_documents WHERE filePath = :filePath LIMIT 1")
    suspend fun getDocumentByPath(filePath: String): PdfDocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: PdfDocumentEntity): Long

    @Update
    suspend fun updateDocument(document: PdfDocumentEntity)

    @Delete
    suspend fun deleteDocument(document: PdfDocumentEntity)

    @Query("DELETE FROM pdf_documents WHERE id = :id")
    suspend fun deleteDocumentById(id: Long)

    @Query("UPDATE pdf_documents SET isFavorite = :isFavorite, updatedAt = :updatedAt WHERE id = :id")
    suspend fun toggleFavorite(id: Long, isFavorite: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE pdf_documents SET cloudSyncStatus = :status, cloudProvider = :provider, cloudSyncedAt = :syncedAt, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateCloudStatus(id: Long, status: String, provider: String?, syncedAt: Long?, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE pdf_documents SET title = :newTitle, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameDocument(id: Long, newTitle: String, updatedAt: Long = System.currentTimeMillis())
}
