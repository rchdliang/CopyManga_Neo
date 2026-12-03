package com.rchdliang.copymanga_neo.data.repository.portable

import com.rchdliang.copymanga_neo.data.remote.portable.PortableSession
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.domain.repository.RestoreMode
import kotlinx.serialization.Serializable

/** This structure may only be stored in the OS-protected restore slot. */
@Serializable
internal data class StagedSessions(
    val id: String, val incoming: Map<RequestMode, StoredCredential>,
    val before: Map<RequestMode, StoredCredential>? = null
)

internal fun restoredSessions(
    local: Map<RequestMode, StoredCredential>, incoming: Map<RequestMode, StoredCredential>,
    mode: RestoreMode, supported: Set<RequestMode>
): Map<RequestMode, StoredCredential> = local.toMutableMap().apply {
    for (kind in supported) {
        val old = local[kind]
        if (mode == RestoreMode.MERGE && old?.session?.token?.isNotBlank() == true) continue
        val restored = incoming[kind]
        if (restored != null) {
            this[kind] = if (old != null && old.savedUsername == restored.session.username)
                old.copy(session = restored.session, appIdentity = restored.appIdentity)
            else restored
        } else if (mode == RestoreMode.REPLACE && old != null) {
            this[kind] = old.copy(session = PortableSession(), autoLogin = false, appIdentity = null)
        }
    }
}
