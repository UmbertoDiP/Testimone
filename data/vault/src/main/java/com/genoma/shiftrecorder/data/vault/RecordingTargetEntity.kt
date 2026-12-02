package com.genoma.shiftrecorder.data.vault

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Un soggetto che il turno deve registrare (numero normalizzato, univoco). */
@Entity(
    tableName = "recording_targets",
    indices = [Index(value = ["normalizedNumber"], unique = true)],
)
data class RecordingTargetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val normalizedNumber: String,
    val displayName: String?,
    val source: String,
    val createdAtEpochMs: Long,
)
