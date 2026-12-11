package com.nyota.tv.protection.config

import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import org.json.JSONException

/**
 * Decides whether a failed [SecureConfigStore] read means the stored blob is dead (clear it)
 * or whether the read merely failed for now (keep it and report the error).
 *
 * Clearing on every exception used to unpair a TV because of a transient Keystore hiccup.
 */
internal object ConfigLoadFailure {

    fun isCorruption(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            when (current) {
                // Wrong key for this blob (AEAD tag mismatch) or a missing/regenerated alias.
                is AEADBadTagException, is UnrecoverableKeyException -> return true
                // Unparsable payload or missing/mistyped field.
                is JSONException, is IllegalArgumentException -> return true
            }
            current = current.cause
            depth += 1
        }
        return false
    }
}
