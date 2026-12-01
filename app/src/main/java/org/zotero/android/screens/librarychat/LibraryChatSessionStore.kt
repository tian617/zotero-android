package org.zotero.android.screens.librarychat

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryChatSessionStore @Inject constructor(
    context: Context,
    private val gson: Gson,
) {
    private val file = File(context.filesDir, "library-chat-sessions.json")
    private val sessions = ArrayList<LibraryChatSession>()
    private var loaded = false

    fun load(documentScope: String): List<LibraryChatSession> {
        synchronized(sessions) {
            ensureLoaded()
            return sessions
                .filter { it.documentScope == documentScope && it.turns.isNotEmpty() }
                .sortedByDescending { it.updatedAt }
        }
    }

    fun upsert(
        documentScope: String,
        id: String,
        turns: List<LibraryChatTurn>,
    ): List<LibraryChatSessionSummary> {
        synchronized(sessions) {
            ensureLoaded()
            sessions.removeAll { it.id == id }
            if (turns.isNotEmpty()) {
                sessions.add(
                    0,
                    LibraryChatSession(
                        id = id,
                        title = titleFor(turns),
                        updatedAt = System.currentTimeMillis(),
                        turns = turns,
                        documentScope = documentScope,
                    )
                )
            }
            val overflow = sessions
                .filter { it.documentScope == documentScope }
                .drop(MAX_SESSIONS)
                .map { it.id }
                .toSet()
            if (overflow.isNotEmpty()) {
                sessions.removeAll { it.id in overflow }
            }
            write()
            return summariesLocked(documentScope)
        }
    }

    private fun ensureLoaded() {
        if (loaded) {
            return
        }
        loaded = true
        if (!file.exists()) {
            return
        }
        val parsed = runCatching {
            val type = object : TypeToken<List<LibraryChatSession>>() {}.type
            gson.fromJson<List<LibraryChatSession>>(file.readText(), type)
        }.getOrNull().orEmpty()
        sessions.clear()
        sessions.addAll(parsed.filter { it.turns.isNotEmpty() }.sortedByDescending { it.updatedAt })
    }

    private fun write() {
        runCatching {
            file.writeText(gson.toJson(sessions))
        }
    }

    private fun summariesLocked(documentScope: String): List<LibraryChatSessionSummary> {
        return sessions
            .filter { it.documentScope == documentScope && it.turns.isNotEmpty() }
            .sortedByDescending { it.updatedAt }
            .map {
                LibraryChatSessionSummary(
                    id = it.id,
                    title = it.title,
                    updatedAt = it.updatedAt,
                )
            }
    }

    private fun titleFor(turns: List<LibraryChatTurn>): String {
        val first = turns.firstOrNull { it.role == "user" }?.content.orEmpty()
        val line = first.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            .substringBefore("（已附上")
            .substringBefore("（当前第")
            .trim()
        if (line.isEmpty()) {
            return "未命名聊天"
        }
        return if (line.length <= 24) line else line.take(24) + "…"
    }

    private companion object {
        const val MAX_SESSIONS = 30
    }
}
