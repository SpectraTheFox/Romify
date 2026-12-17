package dev.spectrathefox.romify.data.local

/** What a platform folder on the device contains, normalised for matching. */
data class LocalFolderIndex(
    /** Document ID of the platform folder, or null if it doesn't exist yet. */
    val folderDocumentId: String?,
    /** Lower-cased file names. */
    val files: Set<String>,
    /** Lower-cased file names without their last extension. */
    val stems: Set<String>,
    /** Lower-cased names of sub-folders. */
    val dirs: Set<String>,
) {
    val isEmpty get() = files.isEmpty() && dirs.isEmpty()

    companion object {
        val Missing = LocalFolderIndex(null, emptySet(), emptySet(), emptySet())

        fun of(folderDocumentId: String?, fileNames: Collection<String>, dirNames: Collection<String>): LocalFolderIndex {
            val files = fileNames
                .filterNot { RomMatcher.isTemporary(it) }
                .map { it.lowercase() }
                .toSet()
            return LocalFolderIndex(
                folderDocumentId = folderDocumentId,
                files = files,
                stems = files.map { RomMatcher.stem(it) }.toSet(),
                dirs = dirNames.map { it.lowercase() }.toSet(),
            )
        }
    }
}

object RomMatcher {
    const val PART_SUFFIX = ".romify-part"

    fun isTemporary(name: String) = name.endsWith(PART_SUFFIX, ignoreCase = true) || name.startsWith(".")

    fun stem(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    /**
     * True when a ROM from the server is already in [index]. Matches, in order:
     * the exact file name; the name without extension against local stems (so a server `.zip`
     * matches a local `.7z` or extracted `.sfc` of the same name); and a folder with the ROM's name
     * (multi-file games extracted to a folder).
     */
    fun isOnDevice(fsName: String, fsNameNoExt: String, index: LocalFolderIndex?): Boolean {
        if (index == null || index.isEmpty) return false
        val name = fsName.lowercase()
        val noExt = fsNameNoExt.ifBlank { stem(fsName) }.lowercase()
        return name in index.files ||
            noExt in index.stems ||
            name in index.stems ||
            name in index.dirs ||
            noExt in index.dirs
    }
}

object FolderMapping {
    /** The sub-folder name used for a platform: the user's override, else RomM's fs_slug. */
    fun folderFor(fsSlug: String, overrides: Map<String, String>): String =
        overrides[fsSlug]?.trim()?.trim('/')?.takeIf { it.isNotEmpty() } ?: fsSlug
}
