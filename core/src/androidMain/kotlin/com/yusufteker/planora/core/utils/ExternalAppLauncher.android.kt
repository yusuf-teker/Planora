package com.yusufteker.planora.core.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

class AndroidExternalAppLauncher(private val context: Context) : ExternalAppLauncher {
    override fun isAppInstalled(app: ExternalApp): Boolean {
        return try {
            val pm = context.packageManager
            // 1. Check if launch intent exists by package name
            if (pm.getLaunchIntentForPackage(app.packageName) != null) {
                return true
            }
            // 2. Check if deep link scheme resolves
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(app.scheme))
            intent.resolveActivity(pm) != null
        } catch (_: Exception) {
            false
        }
    }

    override fun openApp(app: ExternalApp): Boolean {
        return try {
            val pm = context.packageManager
            val launchIntent = pm.getLaunchIntentForPackage(app.packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                true
            } else {
                val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(app.scheme)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (viewIntent.resolveActivity(pm) != null) {
                    context.startActivity(viewIntent)
                    true
                } else {
                    false
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun openLocationInMaps(query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val pm = context.packageManager
            if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                val urlIntent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(urlIntent)
                return true
            }

            val encoded = Uri.encode(trimmed)
            val googleMapsIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
                setPackage("com.google.android.apps.maps")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (googleMapsIntent.resolveActivity(pm) != null) {
                context.startActivity(googleMapsIntent)
                return true
            }

            val anyMapsIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (anyMapsIntent.resolveActivity(pm) != null) {
                context.startActivity(anyMapsIntent)
                return true
            }

            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/maps/search/?api=1&query=$encoded")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webIntent)
            true
        } catch (_: Exception) {
            false
        }
    }
}

@Composable
actual fun rememberExternalAppLauncher(): ExternalAppLauncher {
    val context = LocalContext.current
    return remember(context) {
        AndroidExternalAppLauncher(context)
    }
}
