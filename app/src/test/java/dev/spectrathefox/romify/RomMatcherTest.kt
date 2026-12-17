package dev.spectrathefox.romify

import dev.spectrathefox.romify.data.local.FolderMapping
import dev.spectrathefox.romify.data.local.LocalFolderIndex
import dev.spectrathefox.romify.data.local.RomMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RomMatcherTest {
    private val index = LocalFolderIndex.of(
        folderDocumentId = "primary:Roms/snes",
        fileNames = listOf(
            "Super Mario World (USA).sfc",
            "Chrono Trigger (USA).7z",
            "Secret of Mana (USA).zip.romify-part",
            ".DS_Store",
        ),
        dirNames = listOf("Final Fantasy VII (USA)"),
    )

    @Test fun exactFileNameMatches() {
        assertTrue(RomMatcher.isOnDevice("Super Mario World (USA).sfc", "Super Mario World (USA)", index))
    }

    @Test fun matchIsCaseInsensitive() {
        assertTrue(RomMatcher.isOnDevice("SUPER MARIO WORLD (USA).SFC", "SUPER MARIO WORLD (USA)", index))
    }

    @Test fun differentArchiveExtensionStillMatches() {
        // Server has a .zip, device has a .7z of the same game.
        assertTrue(RomMatcher.isOnDevice("Chrono Trigger (USA).zip", "Chrono Trigger (USA)", index))
        // Server has the raw file, device has it extracted under the same stem.
        assertTrue(RomMatcher.isOnDevice("Super Mario World (USA).zip", "Super Mario World (USA)", index))
    }

    @Test fun multiFileGameMatchesFolder() {
        assertTrue(RomMatcher.isOnDevice("Final Fantasy VII (USA)", "Final Fantasy VII (USA)", index))
    }

    @Test fun partialDownloadsAndHiddenFilesDoNotCount() {
        assertFalse(RomMatcher.isOnDevice("Secret of Mana (USA).zip", "Secret of Mana (USA)", index))
        assertFalse(RomMatcher.isOnDevice(".DS_Store", ".DS_Store", index))
    }

    @Test fun missingGameIsMissing() {
        assertFalse(RomMatcher.isOnDevice("EarthBound (USA).sfc", "EarthBound (USA)", index))
    }

    @Test fun missingFolderMeansNothingOnDevice() {
        assertFalse(RomMatcher.isOnDevice("Super Mario World (USA).sfc", "Super Mario World (USA)", LocalFolderIndex.Missing))
        assertFalse(RomMatcher.isOnDevice("Super Mario World (USA).sfc", "Super Mario World (USA)", null))
    }

    @Test fun blankNoExtFallsBackToStem() {
        assertTrue(RomMatcher.isOnDevice("Chrono Trigger (USA).sfc", "", index))
    }

    @Test fun stemDropsOnlyLastExtension() {
        assertEquals("game.nkit", RomMatcher.stem("game.nkit.iso"))
        assertEquals("noext", RomMatcher.stem("noext"))
        assertEquals(".hidden", RomMatcher.stem(".hidden"))
    }

    @Test fun folderMappingUsesOverrideOrSlug() {
        val overrides = mapOf("ps" to "psx", "snes" to " /Nintendo/SNES/ ", "gb" to "  ")
        assertEquals("psx", FolderMapping.folderFor("ps", overrides))
        assertEquals("Nintendo/SNES", FolderMapping.folderFor("snes", overrides))
        assertEquals("gb", FolderMapping.folderFor("gb", overrides))
        assertEquals("gba", FolderMapping.folderFor("gba", overrides))
    }
}
