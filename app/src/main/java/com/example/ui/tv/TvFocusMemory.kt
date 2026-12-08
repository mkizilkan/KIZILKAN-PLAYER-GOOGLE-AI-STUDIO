package com.example.ui.tv

import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FocusRestoreRequest(
    val scope: String,
    val stableKey: String,
    val nonce: Int,
    val startedAtMs: Long,
    val source: String
)

/**
 * Stable-key TV Box focus memory and restore coordinator (v18.0.0 -> v18.7.42 contract).
 * Remembers focused items by stable key ("${kind}:${itemId}") instead of volatile list index,
 * so returning from Player/Modal reliably restores focus even if catalog ordering shifted.
 */
class TvFocusMemoryStore(
    private val onPersistLastKey: ((String) -> Unit)? = null
) {
    private val rememberedByScope = LinkedHashMap<String, String>()
    private var nonceCounter = 0

    private val _restoreRequest = MutableStateFlow<FocusRestoreRequest?>(null)
    val restoreRequest: StateFlow<FocusRestoreRequest?> = _restoreRequest.asStateFlow()

    fun seed(scope: String, stableKey: String) {
        if (scope.isNotBlank() && stableKey.isNotBlank() && !rememberedByScope.containsKey(scope)) {
            rememberedByScope[scope] = stableKey
        }
    }

    fun remember(scope: String, stableKey: String) {
        if (scope.isBlank() || stableKey.isBlank()) return
        rememberedByScope[scope] = stableKey
        if (scope == SCOPE_TV_CHANNELS) {
            onPersistLastKey?.invoke(stableKey)
        }
        val active = _restoreRequest.value
        if (active != null && active.scope == scope && active.stableKey == stableKey) {
            fulfillRestore(active.nonce)
        }
    }

    fun rememberedKey(scope: String): String? = rememberedByScope[scope]

    fun requestRestore(
        scope: String = SCOPE_TV_CHANNELS,
        explicitKey: String? = null,
        source: String = "player_close",
        nowMs: Long = System.currentTimeMillis()
    ): FocusRestoreRequest? {
        val targetKey = explicitKey?.takeIf { it.isNotBlank() } ?: rememberedByScope[scope] ?: return null
        rememberedByScope[scope] = targetKey
        val req = FocusRestoreRequest(
            scope = scope,
            stableKey = targetKey,
            nonce = ++nonceCounter,
            startedAtMs = nowMs,
            source = source
        )
        _restoreRequest.value = req
        return req
    }

    fun fulfillRestore(nonce: Int) {
        val cur = _restoreRequest.value ?: return
        if (cur.nonce == nonce) {
            _restoreRequest.value = null
        }
    }

    fun expireIfTimedOut(nowMs: Long = System.currentTimeMillis(), timeoutMs: Long = RESTORE_TIMEOUT_TV_MS) {
        val cur = _restoreRequest.value ?: return
        if (nowMs - cur.startedAtMs >= timeoutMs) {
            _restoreRequest.value = null
        }
    }

    companion object {
        const val SCOPE_TV_CHANNELS = "tv_channels"
        const val RESTORE_TIMEOUT_TV_MS = 4000L
    }
}

val LocalTvFocusMemory = compositionLocalOf { TvFocusMemoryStore() }
