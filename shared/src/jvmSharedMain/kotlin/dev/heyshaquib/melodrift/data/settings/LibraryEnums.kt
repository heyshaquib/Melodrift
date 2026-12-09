package dev.heyshaquib.melodrift.data.settings

/**
 * Stable persisted ordering for a Library "Show all" grid — playlists or
 * albums. A card there only ever carries a title, so unlike `LocalMusicSort`
 * there is nothing date-based to offer.
 */
enum class LibrarySort {
    /** Whatever order the shelf itself arrived in — YouTube Music's own. */
    DEFAULT,
    TITLE_ASC,
    TITLE_DESC,
}

/** Display mode for music lists: compact rows or grid cards. */
enum class LibraryViewType {
    LIST,
    GRID,
}

/** Sections available on the Library overview screen. */
enum class LibrarySection {
    PLAYLISTS,
    ARTISTS,
    ALBUMS,
    SONGS,
    MADE_FOR_YOU,
    GENRES,
    FOLDERS,
}

/** Ordered, toggleable Library overview layout modeled after Mornye. */
data class LibraryLayout(
    val order: List<String> = emptyList(),
    val hidden: Set<String> = DEFAULT_HIDDEN,
) {
    val sections: List<LibrarySection>
        get() {
            val byName = LibrarySection.entries.associateBy { it.name }
            val result = ArrayList<LibrarySection>(LibrarySection.entries.size)
            order.forEach { name ->
                val sec = byName[name]
                if (sec != null && sec !in result) result += sec
            }
            LibrarySection.entries.forEach { sec ->
                if (sec !in result) result += sec
            }
            return result
        }

    val shownSections: List<LibrarySection>
        get() = sections.filter { shows(it) }.ifEmpty { sections }

    fun shows(section: LibrarySection): Boolean = section.name !in hidden

    fun withOrder(ordered: List<LibrarySection>): LibraryLayout =
        copy(order = ordered.map { it.name }.distinct())

    fun withVisible(section: LibrarySection, visible: Boolean): LibraryLayout {
        if (!visible && shows(section) && shownSections.size <= 1) return this
        val nextHidden = if (visible) hidden - section.name else hidden + section.name
        return copy(hidden = nextHidden)
    }

    fun move(fromIndex: Int, toIndex: Int): LibraryLayout {
        val current = sections.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return this
        val moved = current.removeAt(fromIndex)
        current.add(toIndex, moved)
        return withOrder(current)
    }

    fun encode(): String {
        val orderText = sections.joinToString(",") { it.name }
        val hiddenText = hidden.filter { name -> LibrarySection.entries.any { it.name == name } }
            .sorted()
            .joinToString(",")
        return "v1|order=$orderText|hidden=$hiddenText"
    }

    companion object {
        val DEFAULT_HIDDEN: Set<String> = setOf(
            LibrarySection.GENRES.name,
            LibrarySection.FOLDERS.name,
        )

        fun decode(raw: String?): LibraryLayout {
            if (raw.isNullOrBlank()) return LibraryLayout()
            val parts = raw.split('|')
            val orderPart = parts.firstOrNull { it.startsWith("order=") }?.removePrefix("order=")
            val hiddenPart = parts.firstOrNull { it.startsWith("hidden=") }?.removePrefix("hidden=")
            val order = orderPart
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            val hidden = if (hiddenPart == null) {
                DEFAULT_HIDDEN
            } else {
                hiddenPart.split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .toSet()
            }
            val allHidden = LibrarySection.entries.all { it.name in hidden }
            return LibraryLayout(
                order = order,
                hidden = if (allHidden) DEFAULT_HIDDEN else hidden,
            )
        }
    }
}

enum class PlaylistsSort {
    DEFAULT,
    TITLE_ASC,
    TITLE_DESC,
    SONG_COUNT_DESC,
}

enum class ArtistsSort {
    TITLE_ASC,
    TITLE_DESC,
    SONG_COUNT_DESC,
    ALBUM_COUNT_DESC,
}

enum class AlbumsSort {
    TITLE_ASC,
    TITLE_DESC,
    ARTIST_ASC,
    DATE_ADDED_DESC,
    YEAR_DESC,
}

enum class SongsSort {
    TITLE_ASC,
    TITLE_DESC,
    ARTIST_ASC,
    ALBUM_ASC,
    DATE_ADDED_DESC,
    MOST_PLAYED_DESC,
}

enum class MadeForYouSort {
    DEFAULT,
    TITLE_ASC,
    TRACK_COUNT_DESC,
}

enum class GenresSort {
    TITLE_ASC,
    TITLE_DESC,
    TRACK_COUNT_DESC,
}
