package org.zotero.android.screens.librarychat

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.zotero.android.architecture.ScreenArguments
import org.zotero.android.architecture.navigation.ZoteroNavigation

const val LIBRARY_CHAT_ROUTE = "libraryChat"

fun NavGraphBuilder.libraryChatScreen(onBack: () -> Unit) {
    composable(route = LIBRARY_CHAT_ROUTE) {
        LibraryChatScreen(onBack = onBack)
    }
}

fun ZoteroNavigation.openLibraryChat(context: LibraryChatContext) {
    ScreenArguments.libraryChatContext = context
    navController.navigate(LIBRARY_CHAT_ROUTE)
}
