package com.tripnavigator.app.data.net

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * Google API keys restricted to an Android app are checked against these two headers when the
 * app calls the REST APIs directly (rather than through a Google SDK).
 */
data class AppIdentity(val packageName: String, val certSha1: String?) {
    companion object {
        @SuppressLint("PackageManagerGetSignatures")
        fun of(context: Context): AppIdentity {
            val pm = context.packageManager
            val sha1 = runCatching {
                val signatures = if (Build.VERSION.SDK_INT >= 28) {
                    pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                        .signingInfo?.apkContentsSigners
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
                }
                signatures?.firstOrNull()?.toByteArray()?.let { cert ->
                    MessageDigest.getInstance("SHA-1").digest(cert).joinToString("") { "%02X".format(it) }
                }
            }.getOrNull()
            return AppIdentity(context.packageName, sha1)
        }
    }
}
