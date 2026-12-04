package com.karrar.downloadmanager.platform.adapters

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.Outcome
import com.karrar.downloadmanager.core.model.PlatformCapabilities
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

/**
 * Selects adapters in capability order. A page URL gets the real extraction
 * engine first and then the dependency-free public HTML extractor, so a device
 * where the bundled Python runtime cannot start still downloads what a page
 * exposes publicly. Catalogue entries never shadow a working extractor.
 */
class AdapterRegistry(
    directAdapter: DirectMediaAdapter = DirectMediaAdapter(),
    private val definitions: List<PlatformDefinition> = PlatformCatalog.definitions,
    private val ytDlpAdapter: PlatformAdapter? = null,
    private val htmlAdapter: PlatformAdapter? = null,
) {
    val directAdapter: DirectMediaAdapter = directAdapter
    val adapters: List<PlatformAdapter> =
        listOf(directAdapter) +
            listOfNotNull(ytDlpAdapter, htmlAdapter) +
            definitions.map { CatalogAdapter(it) }

    /** Every adapter that could handle [url], best first. Never empty. */
    fun candidates(url: HttpUrl): List<PlatformAdapter> {
        val result = mutableListOf<PlatformAdapter>()
        if (directAdapter.canHandle(url)) result += directAdapter
        listOfNotNull(ytDlpAdapter, htmlAdapter).forEach { adapter ->
            if (adapter.canHandle(url) && adapter !in result) result += adapter
        }
        definitions.forEach { definition ->
            val catalog = adapters.first { it.platformId == definition.id }
            if (catalog.canHandle(url) && catalog !in result) result += catalog
        }
        if (result.isEmpty()) result += directAdapter
        return result
    }

    fun select(url: HttpUrl): PlatformAdapter = candidates(url).first()

    fun capabilities(): List<PlatformCapabilities> = adapters.map { it.capabilities() }

    fun byId(id: String): PlatformAdapter? = adapters.firstOrNull { it.platformId == id }
}
