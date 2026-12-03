package com.universaldownloader.platform.adapters

import com.universaldownloader.core.model.AppError
import com.universaldownloader.core.model.MediaInfo
import com.universaldownloader.core.model.Outcome
import com.universaldownloader.core.model.PlatformCapabilities
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/** Declarative adapter for catalogue entries that are not implemented. */
class CatalogAdapter(private val definition: PlatformDefinition) : PlatformAdapter {
    override val platformId = definition.id
    override val displayName = definition.displayName
    override val canonicalDomains = definition.domains
    override val shortDomains = definition.shortDomains

    override fun canHandle(url: HttpUrl): Boolean = hostMatches(url)

    override fun capabilities() = PlatformCapabilities(
        platformId = definition.id,
        displayName = definition.displayName,
        status = definition.status,
        lastTested = definition.lastTested,
        evidence = definition.evidence,
        supportsMetadata = false,
        supportsDirectDownload = false,
        authenticationRequired = definition.authenticationRequired,
        limitation = definition.limitation,
        canonicalDomains = definition.domains,
        shortDomains = definition.shortDomains,
    )

    override suspend fun resolve(url: HttpUrl, client: OkHttpClient): Outcome<MediaInfo> =
        Outcome.Failure(AppError.PlatformUnavailable)
}

/** Selects the first matching adapter; unknown hosts fall back to direct-media probing. */
class AdapterRegistry(
    directAdapter: DirectMediaAdapter = DirectMediaAdapter(),
    definitions: List<PlatformDefinition> = PlatformCatalog.definitions,
    ytDlpAdapter: PlatformAdapter? = null,
) {
    val directAdapter: DirectMediaAdapter = directAdapter
    val adapters: List<PlatformAdapter> =
        listOf(directAdapter) +
            listOfNotNull(ytDlpAdapter) +
            definitions.map { CatalogAdapter(it) }

    fun select(url: HttpUrl): PlatformAdapter =
        adapters.firstOrNull { it.canHandle(url) } ?: directAdapter

    fun capabilities(): List<PlatformCapabilities> = adapters.map { it.capabilities() }

    fun byId(id: String): PlatformAdapter? = adapters.firstOrNull { it.platformId == id }
}
