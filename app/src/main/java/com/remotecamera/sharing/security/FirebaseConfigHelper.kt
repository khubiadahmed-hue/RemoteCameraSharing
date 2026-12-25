package com.remotecamera.sharing.security

import android.content.Context
import com.google.firebase.FirebaseApp

/**
 * Checks whether Firebase has been configured via google-services.json
 * so the app can surface clear setup instructions instead of crashing.
 */
object FirebaseConfigHelper {
    fun isFirebaseConfigured(context: Context): Boolean {
        return try {
            FirebaseApp.getApps(context).isNotEmpty() ||
                FirebaseApp.initializeApp(context) != null
        } catch (_: Exception) {
            false
        }
    }

    fun getDefaultWebClientId(context: Context): String? {
        val resId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        )
        return if (resId != 0) context.getString(resId).takeIf { it.isNotBlank() } else null
    }
}
