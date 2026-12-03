package tachiyomi.domain.library.model

/** How the library list is grouped. NONE keeps the user-created categories. */
enum class LibraryGrouping {
    NONE,
    SOURCE,
    AUTHOR,
    STATUS,
    TAG,
}
