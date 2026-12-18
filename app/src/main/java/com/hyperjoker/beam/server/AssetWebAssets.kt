package com.hyperjoker.beam.server

import android.content.Context

/** Reads the small phone page from APK assets. Only these four names are served. */
class AssetWebAssets(context: Context) : WebAssets {
    private val appContext = context.applicationContext

    override fun read(name: String): ByteArray? {
        if (name !in allowedNames) return null
        return runCatching {
            appContext.assets.open("web/$name").use { it.readBytes() }
        }.getOrNull()
    }

    companion object {
        private val allowedNames = setOf("index.html", "styles.css", "app.js", "favicon.svg")
    }
}
