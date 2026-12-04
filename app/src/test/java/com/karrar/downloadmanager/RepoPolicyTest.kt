package com.karrar.downloadmanager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Converts "hard lines" prose in repo instructions into executable checks.
 *
 * No amount of documentation catches a bad diff, so the rules that CAN be
 * mechanically checked are checked here instead of being repeated in prose:
 *
 *  - the extractor updater exists only as one explicit, stable-channel,
 *    user-confirmed action (never automatic, never nightly/master);
 *  - no cookie capture / cookie reuse;
 *  - no `VARG_*` credentials and no upload endpoints;
 *  - no `-u`/`--username`/`--password`/`--netrc` credential injection.
 *
 * Only shipped sources are scanned. `poc-extraction/vdl-vendored` is a vendored
 * third-party reference project that is not a Gradle module and is not shipped;
 * it is excluded (see docs/PROSE_AUDIT.md).
 */
class RepoPolicyTest {

    /** yt-dlp flag prefixes that must never reach a real process. */
    private val forbiddenArgPrefixes = listOf(
        "--cookies",              // covers --cookies, --cookies-from-browser, --cookies=...
        "--username",
        "--password",
        "--netrc",
        "--netrc-location",
    )

    /** Identifiers/functions that must never appear. */
    private val forbiddenIdentifiers = listOf(
        "vdl update",
        "VARG_API_KEY",
        "VARG_TOKEN",
        "X-Content-Hash",
        "/v2/files",
    )

    /** Exact string-literal fragments that must never appear in code. */
    private val forbiddenStringFragments = listOf(
        "cookiesFromBrowser",
        "cookies-from-browser",
        "\"-u\"",
        "'-u'",
    )

    /** Kotlin `/* */` blocks and `//` line comments are stripped before scanning. */
    private fun stripKotlinComments(text: String): String {
        val noBlock = text.replace(Regex("(?s)/\\*.*?\\*/"), " ")
        return noBlock.lineSequence().joinToString("\n") { it.substringBefore("//") }
    }

    /** Only shipped production sources are scanned; tests and vendored third-party code are not. */
    private fun shippedSourceRoots(): List<File> {
        val userDir = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val candidates = listOf(
            File(userDir, "src/main"),
            File(userDir, "app/src/main"),
            File(userDir.parentFile, "app/src/main"),
            File(userDir, "media-extraction-poc/src/main"),
            File(userDir.parentFile, "media-extraction-poc/src/main"),
        )
        return candidates.filter { it.isDirectory }.distinct()
    }

    private fun kotlinSources(): List<File> = shippedSourceRoots()
        .flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }

    @Test
    fun `shipped sources never enable cookies or credential injection`() {
        val sources = kotlinSources()
        assertTrue("no shipped sources found; check working directory", sources.isNotEmpty())

        val violations = mutableListOf<String>()
        sources.forEach { file ->
            val text = stripKotlinComments(file.readText())
            (forbiddenArgPrefixes + forbiddenIdentifiers + forbiddenStringFragments).forEach { token ->
                if (text.contains(token, ignoreCase = false)) {
                    violations += "${file.name}: $token"
                }
            }
        }
        assertTrue("forbidden tokens in shipped sources: $violations", violations.isEmpty())
    }

    @Test
    fun `extractor update is one explicit stable-channel user action`() {
        val sources = kotlinSources()
        val callers = sources.filter {
            Regex("""\bupdateYoutubeDL\s*\(""").containsMatchIn(stripKotlinComments(it.readText()))
        }.map { it.name }.sorted()
        assertEquals(
            "the updater may only be called from YtDlpAdapter.updateEngine",
            listOf("YtDlpAdapter.kt"),
            callers,
        )
        val unstable = sources.filter {
            val text = stripKotlinComments(it.readText())
            text.contains("UpdateChannel.NIGHTLY") || text.contains("UpdateChannel.MASTER")
        }.map { it.name }
        assertTrue("only the stable channel is allowed: $unstable", unstable.isEmpty())
    }

    @Test
    fun `nothing in shipped sources claims VERIFIED`() {
        val sources = kotlinSources()
        // `SupportStatus.VERIFIED` may exist in the enum, but no adapter may assign it.
        val hits = sources.filter { file ->
            Regex("""status\s*=\s*SupportStatus\.VERIFIED""").containsMatchIn(stripKotlinComments(file.readText()))
        }.map { it.name }
        assertTrue("no adapter may claim VERIFIED without a recorded permitted test: $hits", hits.isEmpty())
    }
}
