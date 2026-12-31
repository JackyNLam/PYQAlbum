package com.pyqcr.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "albums",
    indices = [Index(value = ["name"], unique = true)]
)
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val coverUri: String? = null,
    val customOrder: Int = 0
)

@Entity(
    tableName = "album_items",
    primaryKeys = ["albumId", "imageUri"],
    indices = [Index(value = ["albumId"])]
)
data class AlbumItemCrossRef(
    val albumId: Long,
    val imageUri: String,
    val addedAt: Long = System.currentTimeMillis()
)
