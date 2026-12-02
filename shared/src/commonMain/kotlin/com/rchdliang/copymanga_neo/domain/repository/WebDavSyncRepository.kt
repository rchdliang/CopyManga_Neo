package com.rchdliang.copymanga_neo.domain.repository

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

@Serializable
data class WebDavSettings(
    val directory: String = "",
    val username: String = "",
    val automatic: Boolean = false,
    val hasPassword: Boolean = false
)

data class WebDavSyncState(
    val settings: WebDavSettings = WebDavSettings(),
    val ready: Boolean = false,
    val syncing: Boolean = false,
    val lastSuccessAt: Long = 0,
    val error: String? = null
)

interface WebDavSyncRepository {
    val state: StateFlow<WebDavSyncState>
    val persistentPassword: Boolean
    suspend fun load(): Result<Unit>
    /** A null password retains the current password only for the same directory and username. */
    suspend fun configure(directory: String, username: String, password: String?, automatic: Boolean): Result<Unit>
    suspend fun setAutomatic(enabled: Boolean): Result<Unit>
    suspend fun disconnect(): Result<Unit>
    suspend fun sync(): Result<Unit>
    suspend fun runWhileForeground()
}
