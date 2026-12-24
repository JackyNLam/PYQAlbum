package com.pyqcr.util

import com.pyqcr.data.db.AlbumDao
import com.pyqcr.data.db.AlbumEntity
import com.pyqcr.data.db.AlbumItemCrossRef

object AlbumStore {
    /** Find an album by exact name or create it. Returns null for a blank name. */
    suspend fun getOrCreateAlbum(dao: AlbumDao, rawName: String): AlbumEntity? {
        val name = rawName.trim()
        if (name.isEmpty()) return null
        dao.getAlbumByName(name)?.let { return it }
        val id = dao.insertAlbum(AlbumEntity(name = name))
        if (id != -1L) return dao.getAlbumById(id)
        return dao.getAlbumByName(name)
    }

    suspend fun addToAlbum(dao: AlbumDao, albumId: Long, uris: List<String>) {
        if (uris.isEmpty()) return
        val base = System.currentTimeMillis()
        dao.addItems(
            uris.distinct().mapIndexed { index, uri ->
                AlbumItemCrossRef(albumId = albumId, imageUri = uri, addedAt = base + index)
            }
        )
    }
}
