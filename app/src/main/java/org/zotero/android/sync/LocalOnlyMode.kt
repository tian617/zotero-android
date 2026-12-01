package org.zotero.android.sync

/**
 * Personal build: open a local library without a Zotero or Google account,
 * and do not sync with zotero.org or WebDAV.
 */
object LocalOnlyMode {
    val enabled = true
    const val userId = 1L
    const val username = "local"
    const val displayName = "Local"
    const val apiToken = "local"
}
