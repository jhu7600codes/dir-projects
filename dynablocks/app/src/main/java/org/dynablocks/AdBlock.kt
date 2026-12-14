package org.dynablocks

import android.net.Uri

/** tiny host blocklist for the ad / tracking scripts dynablocks.org pulls in */
object AdBlock {
    private val HOSTS = setOf(
        "googlesyndication.com",
        "doubleclick.net",
        "googleadservices.com",
        "adservice.google.com",
        "googletagservices.com",
        "googletagmanager.com",
        "google-analytics.com",
        "fundingchoicesmessages.google.com",
        "ep1.adtrafficquality.google",
        "ep2.adtrafficquality.google",
        "amazon-adsystem.com",
        "adnxs.com",
        "criteo.com",
        "taboola.com",
        "outbrain.com",
    )

    fun isAd(uri: Uri): Boolean {
        var host = uri.host?.lowercase() ?: return false
        while (true) {
            if (host in HOSTS) return true
            val dot = host.indexOf('.')
            if (dot < 0 || host.indexOf('.', dot + 1) < 0) return false
            host = host.substring(dot + 1)
        }
    }
}
