package dev.spectrathefox.romify.data.saves

/** Pure rules for recognising save files and deciding which way a save should sync. */
object SaveMatching {
    /** Battery/memory-card save extensions. Save states are deliberately left out. */
    val EXTENSIONS = setOf("srm", "sav", "dsv", "eep", "fla", "sra", "mpk", "mcr", "mcd", "sa1")

    fun isSave(name: String): Boolean =
        !name.startsWith('.') && !name.endsWith(".romify-tmp") &&
            name.substringAfterLast('.', "").lowercase() in EXTENSIONS

    private fun norm(s: String) = s.trim().lowercase()

    /** What a game's saves are called: its file name without extension (and the full name for folder games). */
    data class RomKey(val id: Int, val fsName: String, val fsNameNoExt: String)

    /** Builds a lookup from normalised save stem to ROM id. */
    fun index(roms: List<RomKey>): Map<String, Int> {
        val out = HashMap<String, Int>()
        for (r in roms) {
            if (r.fsNameNoExt.isNotBlank()) out.putIfAbsent(norm(r.fsNameNoExt), r.id)
            if (r.fsName.isNotBlank()) out.putIfAbsent(norm(r.fsName), r.id)
        }
        return out
    }

    /** The ROM a save file belongs to, matched on the name before the extension. */
    fun romFor(saveName: String, index: Map<String, Int>): Int? = index[norm(saveName.substringBeforeLast('.'))]

    /**
     * RetroArch keeps one save folder per core ("Sort saves into folders by core name"). These hint
     * which core folders belong to a platform, so an empty one can still be offered as a target.
     * Keys are lower-case core folder names; values are RomM fs_slugs.
     */
    val RETROARCH_CORES: Map<String, Set<String>> = buildMap {
        fun put(slugs: Set<String>, vararg cores: String) = cores.forEach { put(it, slugs) }
        put(setOf("gba", "gb", "gbc"), "mgba", "vba-m", "vba next", "gpsp")
        put(setOf("gb", "gbc"), "gambatte", "gearboy", "sameboy", "tgb dual")
        put(setOf("snes", "sfam"), "snes9x", "snes9x 2010", "bsnes", "bsnes-hd beta", "bsnes-mercury performance", "mesen-s")
        put(setOf("nes", "famicom"), "nestopia", "fceumm", "mesen", "quicknes")
        put(setOf("n64"), "mupen64plus-next", "parallel n64")
        put(setOf("nds"), "melonds", "melonds ds", "desmume", "desmume 2015")
        put(setOf("psx"), "beetle psx", "beetle psx hw", "swanstation", "pcsx-rearmed", "pcsx rearmed")
        put(setOf("genesis", "genesis-slash-megadrive", "sms", "gamegear", "segacd", "sega32"), "genesis plus gx", "picodrive", "blastem")
        put(setOf("psp"), "ppsspp")
        put(setOf("dc"), "flycast")
        put(setOf("saturn"), "beetle saturn", "yabause", "kronos")
        put(setOf("pce", "tg16", "supergrafx"), "beetle pce fast", "beetle pce", "beetle supergrafx")
        put(setOf("atari2600"), "stella", "stella 2014")
        put(setOf("lynx"), "handy", "beetle lynx")
        put(setOf("ngp", "ngpc"), "beetle neopop")
        put(setOf("wonderswan", "wonderswan-color"), "beetle wonderswan")
    }

    fun coreMatches(coreFolder: String, fsSlug: String): Boolean = fsSlug.lowercase() in RETROARCH_CORES[coreFolder.lowercase()].orEmpty()

    enum class State { SYNCED, LOCAL_NEWER, SERVER_NEWER, LOCAL_ONLY, SERVER_ONLY, CONFLICT }

    /**
     * Decides a save's state. [lastSynced] is the hash both sides had after Romify last synced this
     * save, so whichever side no longer matches it is the one that changed. Without that record
     * (first sync), the newer timestamp wins.
     */
    fun state(
        localHash: String?,
        remoteHash: String?,
        lastSynced: String?,
        localModified: Long,
        remoteModified: Long,
    ): State {
        if (localHash == null && remoteHash == null && remoteModified == 0L) return State.LOCAL_ONLY
        if (localHash == null) return State.SERVER_ONLY
        if (remoteModified == 0L && remoteHash == null) return State.LOCAL_ONLY
        if (remoteHash != null && remoteHash.equals(localHash, ignoreCase = true)) return State.SYNCED
        if (lastSynced != null && remoteHash != null) {
            val localChanged = !localHash.equals(lastSynced, true)
            val remoteChanged = !remoteHash.equals(lastSynced, true)
            return when {
                localChanged && !remoteChanged -> State.LOCAL_NEWER
                remoteChanged && !localChanged -> State.SERVER_NEWER
                else -> State.CONFLICT
            }
        }
        return if (localModified >= remoteModified) State.LOCAL_NEWER else State.SERVER_NEWER
    }
}
