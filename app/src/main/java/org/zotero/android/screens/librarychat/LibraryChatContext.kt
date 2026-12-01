package org.zotero.android.screens.librarychat

import org.zotero.android.database.objects.RCustomLibraryType
import org.zotero.android.sync.LibraryIdentifier

data class LibraryChatContext(
    val itemKey: String?,
    val libraryId: LibraryIdentifier,
    val pageLabel: String?,
    val documentKey: String? = null,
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

    fun documentScope(): String {
        val libraryPart = when (val library = resolvedLibrary()) {
            is LibraryIdentifier.custom -> "custom:${library.type.name}"
            is LibraryIdentifier.group -> "group:${library.groupId}"
        }
        val document = documentKey?.takeIf { it.isNotBlank() } ?: "library"
        return "$libraryPart|$document"
    }
}

data class LibraryChatPageContent(
    val pageNumber: Int,
    val text: String? = null,
    val imageDataUrl: String? = null,
)

data class LibraryChatTurn(
    val role: String,
    val content: String,
    val modelContent: String = content,
    val imageDataUrl: String? = null,
)

data class LibraryChatSession(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val turns: List<LibraryChatTurn>,
    val documentScope: String? = null,
)

data class LibraryChatSessionSummary(
    val id: String,
    val title: String,
    val updatedAt: Long,
)
