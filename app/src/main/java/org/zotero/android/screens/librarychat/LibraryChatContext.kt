package org.zotero.android.screens.librarychat

import org.zotero.android.database.objects.RCustomLibraryType
import org.zotero.android.sync.LibraryIdentifier

data class LibraryChatContext(
    val itemKey: String?,
    val libraryId: LibraryIdentifier,
    val pageLabel: String?,
) {
    fun resolvedLibrary(): LibraryIdentifier {
        return when (libraryId) {
            is LibraryIdentifier.group -> {
                if (libraryId.groupId == 0) {
                    LibraryIdentifier.custom(RCustomLibraryType.myLibrary)
                } else {
                    libraryId
                }
            }
            is LibraryIdentifier.custom -> libraryId
        }
    }
}

data class LibraryChatTurn(
    val role: String,
    val content: String,
)
