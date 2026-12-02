package com.universaldownloader.poc.engine

import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Stage 3/4 runtime verification of the REAL yt-dlp engine on an Android
 * runtime (executed by GitHub Actions on an x86_64 emulator, API 30).
 *
 * What this proves when green:
 *  - `YoutubeDL.init` extracts and boots the bundled Python + yt-dlp runtime
 *    on Android (the AAR ships `res/raw/ytdlp` + native libs for x86_64);
 *  - `analyze()` runs a real `--dump-json` against a permitted public sample
 *    and maps real formats;
 *  - `download()` performs a real network transfer to app storage and the
 *    upstream `after_move:filepath` output resolves to a real file;
 *  - `MediaMetadataRetriever` reads duration > 0 → the file is decodable
 *    (playback-capable), not just bytes on disk.
 *
 * What it does NOT prove: support for any social platform, any ToS-sensitive
 * URL, or a physical device (emulator only). No platform becomes VERIFIED
 * from this test alone. The sample URL is a direct public MP4 from Google's
 * commondatastorage sample bucket — a plain file URL, no login/DRM/anti-bot.
 *
 * Generous timeouts: first init unzips the bundled Python runtime on CI.
 */
@RunWith(AndroidJUnit4::class)
class YtDlpRuntimeInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val engine = YtDlpPocEngine(context)

    @Before
    fun cleanDestination() {
        destination().deleteRecursively()
    }

    private fun destination(): File =
        File(context.filesDir, "poc-runtime-test").apply { mkdirs() }

    /** Stage 3: runtime init of the bundled Python + yt-dlp + FFmpeg. */
    @Test(timeout = 10 * 60 * 1000L)
    fun initialize_bundledRuntimeBootsOnAndroid() {
        runBlocking {
            val result = engine.initialize()
            assertTrue(
                "yt-dlp init failed: ${result.exceptionOrNull()?.message}",
                result.isSuccess,
            )
        }
        assertTrue("engine reports unavailable after init", engine.isAvailable)
    }

    /** Stage 4a: real `--dump-json` extraction of a permitted public sample. */
    @Test(timeout = 10 * 60 * 1000L)
    fun analyze_realExtractionOfPermittedPublicSample() {
        runBlocking {
            engine.initialize().getOrThrow()
            val result = engine.analyze(SAMPLE_URL)
            val success = result as? PocAnalyzeResult.Success
                ?: throw AssertionError(
                    "analyze failed: ${(result as PocAnalyzeResult.Failure).message}",
                )
            assertTrue("title blank", success.info.title.isNotBlank())
            assertTrue("no formats mapped", success.info.formats.isNotEmpty())
            // Duration is NOT asserted here: yt-dlp's generic extractor does
            // not probe duration for plain file URLs (ground truth 2026-12-02:
            // duration empty → mapped honestly as 0). The playback-capable
            // proof is MediaMetadataRetriever in the download test below.
            assertTrue(
                "duration negative (must be 0 when unknown)",
                success.info.durationSeconds >= 0,
            )
            val video = success.info.formats.firstOrNull { !it.isAudioOnly }
            assertNotNull("no video format in listing", video)
        }
    }

    /** Stage 4b: real download → real file → decodable (playback-capable). */
    @Test(timeout = 15 * 60 * 1000L)
    fun download_realTransferProducesDecodableFile() {
        val progressLines = mutableListOf<PocProgress>()
        var downloaded: File? = null

        runBlocking {
            engine.initialize().getOrThrow()
            // Single-file selector: the sample is one combined MP4, so no merge
            // step is involved in this assertion (merge is unit-covered).
            val result = engine.download(
                url = SAMPLE_URL,
                formatSelector = "b",
                destinationDir = destination(),
                onProgress = { progressLines += it },
            )
            downloaded = when (result) {
                is PocDownloadResult.Success -> result.file
                is PocDownloadResult.Failure ->
                    throw AssertionError("download failed: ${result.message}")
                PocDownloadResult.Cancelled ->
                    throw AssertionError("download unexpectedly cancelled")
            }
        }

        val file = downloaded ?: throw AssertionError("no file reference")
        assertTrue("file missing: $file", file.exists())
        assertTrue("file empty: $file", file.length() > 0L)
        // Compare canonical paths: on Android /data/user/0 and /data/data are
        // the same directory via symlink, and the engine's parser (correctly)
        // returns a canonical path after its own containment validation.
        val dest = destination().canonicalFile
        val canonical = file.canonicalFile
        assertTrue(
            "file escaped destination dir: ${canonical.path} not under ${dest.path}",
            canonical.path.startsWith(dest.path + File.separator),
        )
        // Progress must come from the engine's own stdout lines — never faked.
        assertTrue("no engine output observed", progressLines.isNotEmpty())

        // Playback-capable proof: the container must yield a real duration.
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val duration = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
            assertNotNull("no duration metadata", duration)
            assertTrue("duration not > 0 (got $duration)", duration!! > 0L)
        } finally {
            retriever.release()
        }
    }

    companion object {
        /**
         * Direct public MP4 test file (Big Buck Bunny clip from
         * test-videos.co.uk — openly licensed sample, ~1 MB, 10 s) — a plain
         * file URL with no account, no DRM, no paywall, no anti-bot.
         * Permitted for automated testing; NOT a social-platform URL.
         * (The previously used Google gtv-videos-bucket URL now returns
         * HTTP 403 from all networks, verified 2026-12-02 — replaced.)
         * HEAD-checked 200 on 2026-12-02 before use.
         */
        private const val SAMPLE_URL =
            "https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/360/" +
                "Big_Buck_Bunny_360_10s_1MB.mp4"
    }
}
