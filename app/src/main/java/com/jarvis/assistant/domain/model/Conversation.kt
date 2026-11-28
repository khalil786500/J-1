package com.jarvis.assistant.domain.model

import java.util.UUID

data class Conversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val messageCount: Int = 0,
    val folderName: String = "General",
    val isPinned: Boolean = false,
    val summary: String = ""
)

data class MemoryItem(
    val id: String = UUID.randomUUID().toString(),
    val category: String,
    val content: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = createdAtMillis,
    val isSensitiveApproved: Boolean = false,
    val source: String = "User"
)
