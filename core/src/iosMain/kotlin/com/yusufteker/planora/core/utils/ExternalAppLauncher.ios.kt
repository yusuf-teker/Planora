package com.yusufteker.planora.core.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.Foundation.NSURL
import platform.UIKit.UIApplication

class IosExternalAppLauncher : ExternalAppLauncher {
    override fun isAppInstalled(app: ExternalApp): Boolean {
        val url = NSURL.URLWithString(app.scheme) ?: return false
        return UIApplication.sharedApplication.canOpenURL(url)
    }

    override fun openApp(app: ExternalApp): Boolean {
        val url = NSURL.URLWithString(app.scheme) ?: return false
        if (UIApplication.sharedApplication.canOpenURL(url)) {
            UIApplication.sharedApplication.openURL(url)
            return true
        }
        return false
    }

    override fun openLocationInMaps(query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return false

        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            val directUrl = NSURL.URLWithString(trimmed) ?: return false
            UIApplication.sharedApplication.openURL(directUrl)
            return true
        }

        val encoded = encodeUrlQueryComponent(trimmed)
        val googleMapsUrl = NSURL.URLWithString("comgooglemaps://?q=$encoded")
        if (googleMapsUrl != null && UIApplication.sharedApplication.canOpenURL(googleMapsUrl)) {
            UIApplication.sharedApplication.openURL(googleMapsUrl)
            return true
        }

        val webUrl = NSURL.URLWithString("https://www.google.com/maps/search/?api=1&query=$encoded")
            ?: return false
        UIApplication.sharedApplication.openURL(webUrl)
        return true
    }

    private fun encodeUrlQueryComponent(value: String): String {
        val hex = "0123456789ABCDEF"
        val bytes = value.encodeToByteArray()
        val sb = StringBuilder(bytes.size * 2)
        for (byte in bytes) {
            val b = byte.toInt() and 0xFF
            val isUnreserved = (b in 'A'.code..'Z'.code) ||
                (b in 'a'.code..'z'.code) ||
                (b in '0'.code..'9'.code) ||
                b == '-'.code || b == '_'.code || b == '.'.code || b == '~'.code
            if (isUnreserved) {
                sb.append(b.toChar())
            } else {
                sb.append('%')
                sb.append(hex[(b ushr 4) and 0x0F])
                sb.append(hex[b and 0x0F])
            }
        }
        return sb.toString()
    }
}

@Composable
actual fun rememberExternalAppLauncher(): ExternalAppLauncher {
    return remember {
        IosExternalAppLauncher()
    }
}
