package com.karrar.downloadmanager.platform.adapters

import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.PlatformCapabilities
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/**
 * Contract for one platform. Implementations never perform downloads from the UI
 * and never fake support: capability status is explicit and evidence-backed.
 */
interface PlatformAdapter {
    val platformId: String
    val displayName: String
    val canonicalDomains: Set<String>
    val shortDomains: Set<String>

    fun canHandle(url: HttpUrl): Boolean

    fun capabilities(): PlatformCapabilities

    suspend fun resolve(url: HttpUrl, client: OkHttpClient): Outcome<MediaInfo>

    fun hostMatches(url: HttpUrl): Boolean {
        val host = url.host.lowercase()
        return canonicalDomains.any { host == it || host.endsWith(".$it") } ||
            shortDomains.any { host == it }
    }
}
