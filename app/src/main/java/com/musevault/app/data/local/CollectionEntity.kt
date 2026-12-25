package com.musevault.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey val name: String,
    val createdAt: Long = System.currentTimeMillis()
)
