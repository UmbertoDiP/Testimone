package com.genoma.shiftrecorder.data.vault

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Un fascicolo raggruppa le voci di un committente. Il fascicolo predefinito
 * `folder_default_main` raccoglie tutto cio' che non e' ancora stato assegnato.
 */
@Entity(
    tableName = "folder",
    indices = [
        Index("archived"),
        Index("name"),
    ],
)
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorIndex: Int,
    val reserved: Boolean = false,
    val archived: Boolean = false,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

/**
 * Lega un contatto (numero di telefono o thread WhatsApp) al suo fascicolo: le voci
 * future dello stesso contatto finiscono nel fascicolo giusto senza chiedere nulla.
 */
@Entity(
    tableName = "folder_contact",
    primaryKeys = ["folderId", "contactKey", "contactKind"],
    indices = [Index("contactKey")],
)
data class FolderContactEntity(
    val folderId: String,
    val contactKey: String,
    val contactKind: String,
    val createdAtEpochMs: Long,
)
