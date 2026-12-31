package com.pyqcr.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface AlbumDao {
    @Query("SELECT * FROM albums ORDER BY createdAt ASC")
    fun getAllAlbums(): Flow<List<AlbumEntity>>

    @Query("SELECT * FROM albums ORDER BY createdAt ASC")
    suspend fun getAllAlbumsOnce(): List<AlbumEntity>

    @Query("SELECT COALESCE(MAX(customOrder), -1) + 1 FROM albums")
    suspend fun nextAlbumCustomOrder(): Int

    @Query("SELECT * FROM albums WHERE id = :id LIMIT 1")
    suspend fun getAlbumById(id: Long): AlbumEntity?

    @Query("SELECT * FROM albums WHERE name = :name LIMIT 1")
    suspend fun getAlbumByName(name: String): AlbumEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlbum(album: AlbumEntity): Long

    @Query("UPDATE albums SET name = :name WHERE id = :id")
    suspend fun renameAlbum(id: Long, name: String)

    @Query("UPDATE albums SET coverUri = :uri WHERE id = :id")
    suspend fun setAlbumCover(id: Long, uri: String?)

    @Query("UPDATE albums SET customOrder = :order WHERE id = :id")
    suspend fun updateAlbumCustomOrder(id: Long, order: Int)

    @Query("DELETE FROM albums WHERE id = :id")
    suspend fun deleteAlbumById(id: Long)

    @Query("SELECT * FROM album_items ORDER BY addedAt ASC")
    fun getAllAlbumItems(): Flow<List<AlbumItemCrossRef>>

    @Query("SELECT * FROM album_items WHERE albumId = :albumId ORDER BY addedAt ASC")
    fun getItemsForAlbum(albumId: Long): Flow<List<AlbumItemCrossRef>>

    @Query("SELECT imageUri FROM album_items WHERE albumId = :albumId ORDER BY addedAt ASC")
    suspend fun getUrisForAlbum(albumId: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addItems(items: List<AlbumItemCrossRef>)

    @Query("DELETE FROM album_items WHERE albumId = :albumId")
    suspend fun removeAllItemsFromAlbum(albumId: Long)

    @Query("DELETE FROM album_items WHERE albumId = :albumId AND imageUri = :uri")
    suspend fun removeItem(albumId: Long, uri: String)

    @Query("DELETE FROM album_items WHERE imageUri IN (:uris)")
    suspend fun removeItemsWithUri(uris: List<String>)

    @Query("UPDATE album_items SET imageUri = :newUri WHERE imageUri = :oldUri")
    suspend fun moveItemUri(oldUri: String, newUri: String)
}
