package dev.silkagent.app.core.market

import dev.silkagent.app.core.model.AppSettings
import dev.silkagent.app.core.model.CustomPluginSpec
import dev.silkagent.app.core.model.CustomThemePack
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
