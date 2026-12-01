package poc.extraction

/**
 * Honest Kotlin port of the MIT `vargHQ/social-media-video-downloader`
 * (`@vargai/video-downloader`, download.ts) build/progress logic.
 *
 * Local PoC only. NOT in `:app`. NOT compiled. NOT executed. NOT VERIFIED.
 * yt-dlp itself is NOT integrated here; a [YtDlpProcessRunner] must supply it
 * (e.g. a verified Chaquopy/Python or bundled binary runner + FFmpeg for merge).
 *
 * Deliberately NOT ported: `-c/--cookies-from-browser`, `--cookies` (session/
 * login cookies), `uploadToVarg`, `VARG_*`, `varg.*`. No credential collection,
 * no login/private-account access, no upload, no DRM/paywall/anti-bot bypass.
 */

data class VideoInfo(
    val id: String,
    val title: String,
    val uploader: String? = null,
    val duration: Double? = null,
    val webpageUrl: String,
    val extractor: String,
    val width: Int? = null,
    val height: Int? = null,
    val ext: String,
    val thumbnail: String? = null,
)

data class Progress(val percent: Double, val speed: String? = null, val eta: String? = null)

data class DownloadedFile(val info: VideoInfo, val path: String, val platform: String)

data class DownloadOptions(
    val outDir: String? = null,
    val maxHeight: Int? = null,        // cap by smaller side (vertical safe)
    val audioOnly: Boolean = false,    // mp3
    val playlist: Boolean = false,
    val maxFilesize: String? = null,   // yt-dlp syntax "500M"
    val extraArgs: List<String> = emptyList(),
    val onProgress: ((Progress) -> Unit)? = null,
    // NOTE: no cookiesFromBrowser / cookiesFile / varg upload.
)

object VdlKotlin {
    const val PROGRESS = "VDL_PROGRESS "
    const val DONE = "VDL_DONE "
    val FIELDS = listOf(
        "id", "title", "uploader", "duration", "webpage_url",
        "extractor_key", "width", "height", "ext", "filepath", "thumbnail"
    ).joinToString(",")

    /** yt-dlp `-S` sort: `res` on the smaller side + prefer h264/m4a/mp4. */
    fun formatSort(maxHeight: Int?): String =
        listOfNotNull(maxHeight?.let { "res:$it" } ?: "res", "vcodec:h264", "acodec:m4a", "ext:mp4:m4a")
            .joinToString(",")

    /** Faithful port of `buildArgs`, minus cookies/varg. `url` passed after `--`. */
    fun buildArgs(url: String, opts: DownloadOptions = DownloadOptions(), outDirResolved: String): List<String> {
        val args = mutableListOf(
            "--no-simulate", "--newline", "--progress",
            "--progress-template", "download:$PROGRESS%(progress._percent_str)s|%(progress._speed_str)s|%(progress._eta_str)s",
            "--print", "after_move:$DONE%(.{$FIELDS})j",
            "-P", outDirResolved,
            "-o", "%(extractor_key)s/%(title).80B [%(id)s].%(ext)s",
            "--no-mtime",
            if (opts.playlist) "--yes-playlist" else "--no-playlist",
        )
        if (opts.audioOnly) {
            args += listOf("-f", "ba/b", "-x", "--audio-format", "mp3")
        } else {
            args += listOf("-f", "bv*+ba/b", "-S", formatSort(opts.maxHeight))
            // `--merge-output-format mp4` added only when FFmpeg available; not verified here.
        }
        opts.maxFilesize?.let { args += listOf("--max-filesize", it) }
        args += opts.extraArgs
        args += listOf("--", url)
        return args
    }

    /** Faithful port of `parseProgress`. */
    fun parseProgress(line: String): Progress? {
        if (!line.startsWith(PROGRESS)) return null
        val parts = line.removePrefix(PROGRESS).split("|").map { it.trim() }
        val percent = parts.getOrNull(0)?.toDoubleOrNull() ?: return null
        fun clean(s: String?): String? = s?.takeIf { it.isNotEmpty() && it != "NA" && it != "Unknown" }
        return Progress(percent, clean(parts.getOrNull(1)), clean(parts.getOrNull(2)))
    }

    /** `getInfo` args (no cookies). */
    fun infoArgs(url: String): List<String> = listOf("--no-playlist", "-J", "--", url)
}

/** Implemented by an Android-safe runner. NOT implemented here. */
interface YtDlpProcessRunner {
    /** Returns stdout lines; throws on non-zero exit. */
    suspend fun run(args: List<String>, onLine: ((String) -> Unit)? = null): List<String>
}

/** NOT VERIFIED; requires a verified yt-dlp Android runtime + FFmpeg. */
interface UniversalExtractionEngine {
    suspend fun getInfo(url: String): VideoInfo
    suspend fun download(url: String, opts: DownloadOptions = DownloadOptions()): List<DownloadedFile>
}
