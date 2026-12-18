package dev.silkagent.app.core.market

import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.CustomPluginSpec
import dev.silkagent.app.core.model.CustomThemePack
import dev.silkagent.app.core.model.MarketIndexSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SilkPluginEngineTest {

    @Test
    fun parseHexColorToArgb_supports3And6DigitHex() {
        assertEquals(0xFF1A1B26L, SilkPluginEngine.parseHexColorToArgb("#1A1B26"))
        assertEquals(0xFFFF00AAL, SilkPluginEngine.parseHexColorToArgb("#f0a"))
        assertEquals(0xFF3B63F6L, SilkPluginEngine.parseHexColorToArgb("3b63f6"))
        assertEquals(null, SilkPluginEngine.parseHexColorToArgb("invalid"))
    }

    @Test
    fun compileThemeFromCss_extractsDarkAndLightPalettes() {
        val darkCss = """
            :root {
                --bg-canvas: #1a1b26;
                --sidebar-bg: #16161e;
                --surface-elevated: #24283b;
                --border-color: #2f3549;
                --accent-primary: #7aa2f7;
                --text-primary: #c0caf5;
                --text-muted: #9aa5ce;
            }
        """.trimIndent()
        val darkPack = SilkPluginEngine.compileThemeFromCss(
            pluginId = "owner/tokyo-night",
            name = "Tokyo Night",
            author = "community",
            description = "Dark coding theme",
            cssText = darkCss,
        )
        assertNotNull(darkPack)
        assertTrue(darkPack!!.isDark)
        assertEquals(0xFF1A1B26L, darkPack.canvasHex)
        assertEquals(0xFF7AA2F7L, darkPack.accentHex)
        assertEquals("owner/tokyo-night", darkPack.sourcePluginId)

        val lightCss = """
            :root {
                --background: #f8f9fa;
                --accent: #3b63f6;
                --text-primary: #14161b;
            }
        """.trimIndent()
        val lightPack = SilkPluginEngine.compileThemeFromCss(
            pluginId = "owner/soft-light",
            name = "Soft Light",
            author = "community",
            description = "",
            cssText = lightCss,
        )
        assertNotNull(lightPack)
        assertFalse(lightPack!!.isDark)
        assertEquals(0xFFF8F9FAL, lightPack.canvasHex)
    }

    @Test
    fun githubUrlParsersAndMirrorFallbacks_workForReposSubdirsAndBlobs() {
        val full = SilkPluginEngine.extractGitHubOwnerRepo("https://github.com/dsh-market/dsh-market")
        assertEquals(Triple("dsh-market", "dsh-market", ""), full)

        val sub = SilkPluginEngine.extractGitHubOwnerRepo("https://github.com/shuo67713-stack/SilkAgent/tree/main/skills/core-runtime")
        assertEquals(Triple("shuo67713-stack", "SilkAgent", "skills/core-runtime"), sub)

        val short = SilkPluginEngine.extractGitHubOwnerRepo("anthropics/skills")
        assertEquals(Triple("anthropics", "skills", ""), short)

        val blob = SilkPluginEngine.extractGitHubBlobFile("https://github.com/shuo67713-stack/SilkAgent/blob/main/skills/core-runtime/SKILL.md")
        assertEquals(Triple("shuo67713-stack", "SilkAgent", "skills/core-runtime/SKILL.md"), blob)

        val chinaMirrors = SilkPluginEngine.expandMirrorUrls(
            "https://raw.githubusercontent.com/shuo67713-stack/SilkAgent/main/skills/registry.json",
            region = "china",
        )
        assertTrue(chinaMirrors.first().contains("cdn.jsdelivr.net/gh/shuo67713-stack/SilkAgent@main/skills/registry.json"))
        assertTrue(chinaMirrors.any { it.contains("raw.githubusercontent.com") })

        assertTrue(SilkPluginEngine.OFFICIAL_SKILL_PACKS.size >= 6)
        assertTrue(SilkPluginEngine.GITHUB_DOWNLOAD_CHANNELS.size >= 4)
    }

    @Test
    fun sensitivityAndPreRankCandidates_workWithBilingualSynonyms() {
        assertTrue(SilkPluginEngine.isSensitiveCapability("shell"))
        assertTrue(SilkPluginEngine.isSensitiveCapability("credentials"))
        assertFalse(SilkPluginEngine.isSensitiveCapability("fs-read"))

        val entries = listOf(
            CommunityPluginEntry(
                id = "a/tokyo-theme",
                name = "tokyo-theme",
                owner = "a",
                url = "https://github.com/a/tokyo-theme",
                descZh = "东京夜幕深色皮肤",
                descEn = "Dark Tokyo Night theme",
                categories = listOf("theme"),
                stars = 420,
                downloads = 5000,
            ),
            CommunityPluginEntry(
                id = "b/ssh-helper",
                name = "ssh-helper",
                owner = "b",
                url = "https://github.com/b/ssh-helper",
                descZh = "远程终端 SSH 工具",
                descEn = "Remote terminal helper",
                categories = listOf("ops"),
                stars = 120,
                downloads = 800,
            ),
        )
        val ranked = SilkPluginEngine.preRankCandidates(entries, "主题")
        assertTrue(ranked.isNotEmpty())
        assertEquals("a/tokyo-theme", ranked.first().id)

        val aiJson = """[{"id":"b/ssh-helper","reason":"最适合 SSH 远程运维"}]"""
        val recs = SilkPluginEngine.parseAiRecommendations(aiJson, entries)
        assertEquals(1, recs.size)
        assertEquals("b/ssh-helper", recs.first().plugin.id)
    }

    @Test
    fun backupJson_roundTripsFavoritesNotesAndGroups() {
        val settings = AppSettings(
            enabledPlugins = setOf("plugin.kanban", "shuo67713-stack/silk-core-runtime"),
            customPlugins = listOf(
                CustomPluginSpec(
                    id = "shuo67713-stack/silk-core-runtime",
                    name = "核心运行技能包",
                    description = "官方基础运行技能包",
                )
            ),
            customThemes = listOf(
                CustomThemePack(
                    id = "theme_nord",
                    name = "Nord",
                    isDark = true,
                    canvasHex = 0xFF242933,
                    sidebarHex = 0xFF1E222A,
                    surfaceHex = 0xFF2E3440,
                    cardHex = 0xFF2B303B,
                    borderHex = 0xFF3B4252,
                    accentHex = 0xFF88C0D0,
                    textPrimaryHex = 0xFFECEFF4,
                    textSecondaryHex = 0xFFD8DEE9,
                )
            ),
            activeThemeId = "theme_nord",
            favoritePluginIds = setOf("shuo67713-stack/silk-core-runtime"),
            pluginGroups = mapOf("shuo67713-stack/silk-core-runtime" to "运行技能"),
            pluginNotes = mapOf("shuo67713-stack/silk-core-runtime" to "推荐必装"),
        )
        val backupJson = SilkPluginEngine.exportBackupJsonStatic(settings)
        val parsed = SilkPluginEngine.parseBackupJsonStatic(backupJson).getOrThrow()
        assertEquals("theme_nord", parsed.activeThemeId)
        assertTrue("shuo67713-stack/silk-core-runtime" in parsed.favoritePluginIds)
        assertEquals("运行技能", parsed.pluginGroups["shuo67713-stack/silk-core-runtime"])
        assertEquals("推荐必装", parsed.pluginNotes["shuo67713-stack/silk-core-runtime"])
    }

    @Test
    fun parseCatalogStreamSkipsMalformedItemsAndDefaultsInvalidCounters() {
        val raw = """
            {
              "count": "not-a-number",
              "plugins": [
                {"name":"good-plugin","owner":"owner","stars":"many","downloads":-8,"description":{"en":"usable"}},
                null,
                {"owner":"missing-name"},
                {"name":"good-plugin","owner":"owner","stars":900}
              ]
            }
        """.trimIndent()
        val parsed = SilkPluginEngine.parseCatalogStreamForTesting(
            ByteArrayInputStream(raw.toByteArray()),
            "simulated source",
        )

        assertEquals(1, parsed.plugins.size)
        assertEquals(0, parsed.plugins.single().stars)
        assertEquals(0, parsed.plugins.single().downloads)
        assertEquals(1, parsed.totalCount)
        assertEquals("simulated source", parsed.loadedFrom)
    }

    @Test
    fun largeCatalogSearchKeepsOnlyTopCandidatesAndHonorsExclusions() {
        val catalog = (0 until 12_000).map { index ->
            CommunityPluginEntry(
                id = "plugin-$index",
                name = "plugin-$index",
                owner = "test",
                url = "https://example.invalid/$index",
                descEn = "agent skill collection",
                stars = index % 5_000,
            )
        }
        val result = SilkPluginEngine.preRankCandidates(catalog, "skill", excludeIds = setOf("plugin-4999"), limit = 25)

        assertEquals(25, result.size)
        assertFalse(result.any { it.id == "plugin-4999" })
        // Scores intentionally bucket stars by 80. Ties preserve catalog order.
        val expected = catalog.filterNot { it.id == "plugin-4999" }.sortedByDescending { it.stars / 80 }.take(25)
        assertEquals(expected, result)
        assertTrue(SilkPluginEngine.preRankCandidates(catalog, "skill", limit = 0).isEmpty())
    }

    private fun mockClient(reply: (String) -> String) = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        Response.Builder().request(request).code(200).message("OK").protocol(Protocol.HTTP_1_1)
            .body(reply(request.url.toString()).toResponseBody()).build()
    }.build()

    private fun catalog(name: String) = """{"plugins":[{"name":"$name","owner":"fixture"}]}"""

    @Test
    fun forcedRefreshSharesOneRequestPerSourceAndOfflineRestartRespectsDisabledSources() = runBlocking {
        val dir = Files.createTempDirectory("silk_catalog_fixture").toFile()
        val calls = AtomicInteger()
        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val source = MarketIndexSource("fixture", "extra", "https://extra.invalid/catalog")
        val client = mockClient { url ->
            if (calls.incrementAndGet() == 1) {
                entered.complete(Unit)
                if (!release.await(5, TimeUnit.SECONDS)) throw IOException("fixture timeout")
            }
            when {
                url.contains("registry.json") -> catalog("skill")
                url.contains("extra.invalid") -> catalog("extra")
                else -> catalog("primary")
            }
        }
        try {
            val engine = SilkPluginEngine(dir, client)
            val first = async { engine.loadCatalog(extraSources = listOf(source), forceRefresh = true) }
            withTimeout(5_000) { entered.await() }
            val second = async(start = CoroutineStart.UNDISPATCHED) {
                engine.loadCatalog(extraSources = listOf(source), forceRefresh = true)
            }
            release.countDown()
            val loaded = first.await()
            assertEquals(loaded, second.await())
            assertEquals(3, calls.get())
            assertEquals(setOf("skill", "primary", "extra"), loaded.plugins.map { it.name }.toSet())
            val offline = SilkPluginEngine(dir, mockClient { throw IOException("offline") })
            val restored = offline.loadCatalog(extraSources = listOf(source), forceRefresh = true)
            assertEquals(loaded.plugins.map { it.id }, restored.plugins.map { it.id })
            assertTrue(restored.errorMessage.orEmpty().contains("保留"))
            val disabled = offline.loadCatalog(extraSources = listOf(source.copy(enabled = false)))
            assertEquals(setOf("primary", "skill"), disabled.plugins.map { it.name }.toSet())
        } finally {
            release.countDown()
            dir.deleteRecursively()
        }
    }

    @Test
    fun cancelledRefreshRestoresPreviousStateAndDoesNotPoisonNextLoad() = runBlocking {
        val dir = Files.createTempDirectory("silk_cancel_fixture").toFile()
        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val requests = AtomicInteger()
        val client = mockClient {
            if (requests.incrementAndGet() == 1) {
                entered.complete(Unit)
                release.await(5, TimeUnit.SECONDS)
                throw IOException("cancelled")
            }
            catalog("retry")
        }
        try {
            val engine = SilkPluginEngine(dir, client)
            val job = async { engine.loadCatalog(forceRefresh = true) }
            withTimeout(5_000) { entered.await() }
            withTimeout(2_000) { job.cancelAndJoin() }
            assertFalse(engine.catalogState.value.isLoading)
            release.countDown()
            assertEquals("retry", engine.loadCatalog().plugins.single().name)
            assertFalse(dir.listFiles().orEmpty().any { it.extension == "tmp" })
        } finally {
            release.countDown()
            dir.deleteRecursively()
        }
    }

    @Test
    fun failedUpdatePreservesInstalledSkillAndRejectsForeignRemovalPath() = runBlocking {
        val dir = Files.createTempDirectory("silk_install_fixture").toFile()
        try {
            val installed = File(dir, "silk-plugins/fixture").apply { mkdirs() }
            val skill = File(installed, "SKILL.md").apply { writeText("previous") }
            val engine = SilkPluginEngine(dir, mockClient { throw IOException("offline") })
            val entry = CommunityPluginEntry("fixture", "fixture", "mock", "", npm = "fixture")
            assertFalse(engine.installCommunityPlugin(entry).success)
            engine.removePluginFiles(CustomPluginSpec("other", "other", "mock", localPath = installed.path))
            assertEquals("previous", skill.readText())
            assertEquals(listOf("fixture"), installed.parentFile!!.list().orEmpty().toList())
        } finally {
            dir.deleteRecursively()
        }
    }

    private val skillEntry = CommunityPluginEntry(
        "fixture", "demo", "fixture", "https://github.com/fixture/repo/tree/main/skills/demo",
        categories = listOf("skill"),
    )

    private fun archive(vararg files: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((path, text) in files) {
                zip.putNextEntry(ZipEntry("repo-main/$path"))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun pluginClient(zip: ByteArray? = null, raw: Map<String, String> = emptyMap()) =
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val payload = if (request.url.host == "codeload.github.com") zip else {
                raw[request.url.pathSegments.last()]?.toByteArray()
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if (payload == null) 404 else 200).message("fixture")
                .body((payload ?: ByteArray(0)).toResponseBody()).build()
        }.build()

    @Test
    fun readmeOnlyFallbackCannotReplaceInstalledSkillAtRootOrSubPath() = runBlocking {
        val dir = Files.createTempDirectory("silk_readme_update").toFile()
        try {
            val installed = File(dir, "silk-plugins/fixture").apply { mkdirs() }
            val skill = File(installed, "SKILL.md").apply { writeText("original") }
            val engine = SilkPluginEngine(dir, pluginClient(raw = mapOf("README.md" to "only documentation")))
            for (entry in listOf(skillEntry, skillEntry.copy(url = "https://github.com/fixture/repo"))) {
                val result = engine.installCommunityPlugin(entry, region = "global")
                assertFalse(result.success)
                assertEquals(null, result.spec)
                assertEquals("original", skill.readText())
                assertFalse(File(installed, "README.md").exists())
                assertEquals(listOf("fixture"), installed.parentFile!!.list().orEmpty().toList())
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun subPathArchiveUpdatesSkillAndResourcesDespiteReadmeOnlyRawResponses() = runBlocking {
        val dir = Files.createTempDirectory("silk_scoped_update").toFile()
        try {
            val installed = File(dir, "silk-plugins/fixture").apply { mkdirs() }
            File(installed, "SKILL.md").writeText("original")
            val resource = File(installed, "assets/guide.txt").apply { parentFile!!.mkdirs(); writeText("old") }
            val zip = archive(
                "skills/other/SKILL.md" to "unrelated",
                "skills/demo/SKILL.md" to "updated",
                "skills/demo/assets/guide.txt" to "new",
            )
            val engine = SilkPluginEngine(dir, pluginClient(zip, mapOf("README.md" to "only documentation")))
            val result = engine.installCommunityPlugin(skillEntry, region = "global")
            assertTrue(result.success)
            assertEquals("updated", result.spec?.skillContent)
            assertEquals(installed.canonicalPath, result.spec?.localPath)
            assertEquals("updated", File(installed, "SKILL.md").readText())
            assertEquals("new", resource.readText())
            assertEquals(listOf("fixture"), installed.parentFile!!.list().orEmpty().toList())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun missingAssetsRejectBothLooseFilesAndIncompleteArchive() = runBlocking {
        val dir = Files.createTempDirectory("silk_missing_resource").toFile()
        try {
            val installed = File(dir, "silk-plugins/fixture").apply { mkdirs() }
            val skill = File(installed, "SKILL.md").apply { writeText("original") }
            val resource = File(installed, "assets/guide.txt").apply { parentFile!!.mkdirs(); writeText("old") }
            val zip = archive("skills/demo/SKILL.md" to "partial")
            for (client in listOf(pluginClient(zip), pluginClient(raw = mapOf("SKILL.md" to "partial")))) {
                val result = SilkPluginEngine(dir, client).installCommunityPlugin(skillEntry, region = "global")
                assertFalse(result.success)
                assertEquals("original", skill.readText())
                assertEquals("old", resource.readText())
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun metadataAndReadmeCannotReplaceManifestPromptEvenWhenAllPathsArePresent() = runBlocking {
        val dir = Files.createTempDirectory("silk_prompt_update").toFile()
        try {
            val installed = File(dir, "silk-plugins/fixture").apply { mkdirs() }
            val original = """{"name":"demo","skillPrompt":"original"}"""
            val manifest = File(installed, "silk-plugin.json").apply { writeText(original) }
            val raw = mapOf("silk-plugin.json" to """{"name":"demo"}""", "README.md" to "replacement text")
            val result = SilkPluginEngine(dir, pluginClient(raw = raw)).installCommunityPlugin(skillEntry, "global")
            assertFalse(result.success)
            assertEquals(null, result.spec)
            assertEquals(original, manifest.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun singleFileSkillCanInstallAndUpdateButTruncationPreservesLastVersion() = runBlocking {
        val dir = Files.createTempDirectory("silk_single_skill").toFile()
        try {
            suspend fun install(client: OkHttpClient) =
                SilkPluginEngine(dir, client).installCommunityPlugin(skillEntry, region = "global")
            assertTrue(install(pluginClient(raw = mapOf("SKILL.md" to "first"))).success)
            assertEquals("second", install(pluginClient(raw = mapOf("SKILL.md" to "second"))).spec?.skillContent)
            val zip = archive("skills/demo/SKILL.md" to "truncated")
            assertFalse(install(pluginClient(zip.copyOf(zip.size - 22))).success)
            assertFalse(install(pluginClient(raw = mapOf("SKILL.md" to "x".repeat(512_001)))).success)
            assertEquals("second", File(dir, "silk-plugins/fixture/SKILL.md").readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun extractZip_blocksPathTraversalAndExtractsFiles() {
        val tempDir = Files.createTempDirectory("silk_zip_test").toFile()
        try {
            val baos = ByteArrayOutputStream()
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("repo-main/SKILL.md"))
                zos.write("# Hello Skill".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("repo-main/../../evil.txt"))
                zos.write("blocked".toByteArray())
                zos.closeEntry()
            }
            val count = SilkPluginEngine.extractZip(
                rawStream = ByteArrayInputStream(baos.toByteArray()),
                targetDir = tempDir,
            )
            assertEquals(1, count)
            assertTrue(File(tempDir, "SKILL.md").exists())
            assertFalse(File(tempDir.parentFile, "evil.txt").exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
