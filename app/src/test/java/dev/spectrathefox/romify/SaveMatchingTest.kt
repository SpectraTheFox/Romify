package dev.spectrathefox.romify

import dev.spectrathefox.romify.data.saves.PathSaveFolder
import dev.spectrathefox.romify.data.saves.SaveMatching
import dev.spectrathefox.romify.data.saves.SaveMatching.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveMatchingTest {
    private val roms = listOf(
        SaveMatching.RomKey(1, "Star Fox (USA) (Rev 2).sfc", "Star Fox (USA) (Rev 2)"),
        SaveMatching.RomKey(2, "Pokemon Unbound (v2.1.1.1).gba", "Pokemon Unbound (v2.1.1.1)"),
        SaveMatching.RomKey(3, "Final Fantasy VII (USA)", "Final Fantasy VII (USA)"),
    )
    private val index = SaveMatching.index(roms)

    @Test fun recognisesSaveFiles() {
        assertTrue(SaveMatching.isSave("Star Fox (USA) (Rev 2).srm"))
        assertTrue(SaveMatching.isSave("game.SAV"))
        assertFalse(SaveMatching.isSave("game.state1"))
        assertFalse(SaveMatching.isSave(".hidden.sav"))
        assertFalse(SaveMatching.isSave("game.sav.romify-tmp"))
        assertFalse(SaveMatching.isSave("game.gba"))
    }

    @Test fun matchesSavesToRomsByName() {
        assertEquals(1, SaveMatching.romFor("Star Fox (USA) (Rev 2).srm", index))
        assertEquals(2, SaveMatching.romFor("pokemon unbound (v2.1.1.1).sav", index))
        assertEquals(3, SaveMatching.romFor("Final Fantasy VII (USA).mcr", index))
        assertNull(SaveMatching.romFor("Something Else.sav", index))
    }

    @Test fun retroArchCoreHints() {
        assertTrue(SaveMatching.coreMatches("mGBA", "gba"))
        assertTrue(SaveMatching.coreMatches("Snes9x", "snes"))
        assertFalse(SaveMatching.coreMatches("Snes9x", "gba"))
    }

    @Test fun sameHashIsSynced() =
        assertEquals(State.SYNCED, SaveMatching.state("abc", "ABC", null, 10, 20))

    @Test fun onlyLocalChangedUploads() =
        assertEquals(State.LOCAL_NEWER, SaveMatching.state("new", "old", "old", 0, 999))

    @Test fun onlyServerChangedDownloads() =
        assertEquals(State.SERVER_NEWER, SaveMatching.state("old", "new", "old", 999, 0))

    @Test fun bothChangedIsConflict() =
        assertEquals(State.CONFLICT, SaveMatching.state("a", "b", "c", 0, 0))

    @Test fun firstSyncUsesNewerTimestamp() {
        assertEquals(State.LOCAL_NEWER, SaveMatching.state("a", "b", null, 200, 100))
        assertEquals(State.SERVER_NEWER, SaveMatching.state("a", "b", null, 100, 200))
    }

    @Test fun missingSides() {
        assertEquals(State.SERVER_ONLY, SaveMatching.state(null, "b", null, 0, 100))
        assertEquals(State.LOCAL_ONLY, SaveMatching.state("a", null, null, 100, 0))
    }

    @Test fun describesPaths() {
        assertEquals("Internal storage/RetroArch/saves", PathSaveFolder.describePath("/storage/emulated/0/RetroArch/saves"))
        assertEquals("SD card/Game Roms/gba", PathSaveFolder.describePath("/storage/4471-F474/Game Roms/gba"))
    }
}
