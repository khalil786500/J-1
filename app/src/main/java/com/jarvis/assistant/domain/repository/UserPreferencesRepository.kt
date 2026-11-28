package com.jarvis.assistant.domain.repository

import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.MemoryItem
import kotlinx.coroutines.flow.Flow

interface UserPreferencesRepository {
    val preferences: Flow<JarvisPreferences>
    suspend fun getCurrentPreferences(): JarvisPreferences
    suspend fun update(transform: (JarvisPreferences) -> JarvisPreferences)
    suspend fun resetToDefaults()
    suspend fun exportPreferencesJson(): String
    suspend fun importPreferencesJson(json: String): Result<Unit>
}

interface MemoryRepository {
    val memoryItems: Flow<List<MemoryItem>>
    suspend fun addMemoryItem(
        category: String,
        content: String,
        sensitiveApproved: Boolean = false,
        source: String = "User"
    ): Result<Unit>
    suspend fun updateMemoryItem(
        id: String,
        category: String,
        content: String,
        sensitiveApproved: Boolean = false
    ): Result<Unit>
    suspend fun deleteMemoryItem(id: String)
    suspend fun clearAllMemory()
    suspend fun getAllMemorySnapshot(): List<MemoryItem>
    suspend fun exportMemoryJson(): String
    suspend fun importMemoryJson(json: String): Result<Int>
}
