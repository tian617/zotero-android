package org.zotero.android.screens.librarychat

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject

class LibraryChatClient @Inject constructor(
    private val tools: LibraryChatTools,
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    fun reply(
        baseUrl: String,
        apiKey: String,
        model: String,
        history: List<LibraryChatTurn>,
        context: LibraryChatContext?,
    ): String {
        val libraryId = context?.resolvedLibrary()
            ?: org.zotero.android.sync.LibraryIdentifier.custom(
                org.zotero.android.database.objects.RCustomLibraryType.myLibrary
            )
        val messages = JsonArray()
        messages.add(textMessage("system", systemPrompt(context)))
        history.forEach { turn ->
            messages.add(chatMessage(turn))
        }
        repeat(MAX_TOOL_ROUNDS) {
            val assistant = post(baseUrl, apiKey, model, messages)
            if (assistant.toolCalls.isEmpty()) {
                return assistant.content.ifBlank { "模型没有返回内容。" }
            }
            messages.add(assistant.raw)
            assistant.toolCalls.forEach { call ->
                val output = tools.execute(call.name, call.arguments, libraryId)
                val toolMessage = JsonObject()
                toolMessage.addProperty("role", "tool")
                toolMessage.addProperty("tool_call_id", call.id)
                toolMessage.addProperty("content", output)
                messages.add(toolMessage)
            }
        }
        return "工具调用次数已到上限，请把问题说得更具体一些。"
    }

    fun testConnection(baseUrl: String, apiKey: String, model: String): String {
        val trimmedUrl = baseUrl.trim()
        val trimmedModel = model.trim()
        if (trimmedUrl.isEmpty() || trimmedModel.isEmpty()) {
            throw IllegalArgumentException("请先填写接口地址和模型名。")
        }
        if (!trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
            throw IllegalArgumentException("接口地址需要以 http:// 或 https:// 开头。")
        }
        val messages = JsonArray()
        messages.add(textMessage("user", "Reply with OK."))
        val responseBody = try {
            postProbe(trimmedUrl, apiKey.trim(), trimmedModel, messages, "max_tokens")
        } catch (error: IOException) {
            throw IllegalStateException("无法连接：${error.message ?: "网络错误"}")
        }
        return probeSummary(responseBody)
    }

    private fun post(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: JsonArray,
    ): AssistantMessage {
        val body = JsonObject()
        body.addProperty("model", model)
        body.add("messages", messages)
        body.add("tools", toolSchemas())
        val request = Request.Builder()
            .url(chatCompletionsUrl(baseUrl))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON))
            .build()
        http.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(
                    "接口返回 ${response.code}：${responseBody.take(300)}"
                )
            }
            return parseAssistant(responseBody)
        }
    }

    private fun postProbe(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: JsonArray,
        tokenLimitField: String,
    ): String {
        val body = JsonObject()
        body.addProperty("model", model)
        body.add("messages", messages)
        body.addProperty(tokenLimitField, 16)
        val request = Request.Builder()
            .url(chatCompletionsUrl(baseUrl))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON))
            .build()
        http.newCall(request).execute().use { response ->
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                if (tokenLimitField == "max_tokens" &&
                    response.code == 400 &&
                    responseBody.contains("max_tokens")
                ) {
                    return postProbe(baseUrl, apiKey, model, messages, "max_completion_tokens")
                }
                throw IllegalStateException(
                    "接口返回 ${response.code}：${responseBody.take(300)}"
                )
            }
            return responseBody
        }
    }

    private fun probeSummary(responseBody: String): String {
        val root = try {
            JsonParser.parseString(responseBody).asJsonObject
        } catch (error: Exception) {
            throw IllegalStateException("已收到响应，但不是对话接口的返回。")
        }
        val choices = root.get("choices")?.takeIf { it.isJsonArray }?.asJsonArray
            ?: throw IllegalStateException("已收到响应，但没有 choices。请确认地址以 /v1 结尾。")
        if (choices.size() == 0) {
            throw IllegalStateException("已连通，但模型没有返回结果。")
        }
        val contentElement = choices.get(0).asJsonObject
            .get("message")
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject
            ?.get("content")
        val content = when {
            contentElement == null || contentElement.isJsonNull -> ""
            contentElement.isJsonPrimitive -> contentElement.asString
            else -> contentElement.toString()
        }.trim()
        return if (content.isEmpty()) {
            "已连通，模型没有返回文字。"
        } else {
            "已连通。模型回复：${content.take(80)}"
        }
    }

    private fun parseAssistant(responseBody: String): AssistantMessage {
        val root = JsonParser.parseString(responseBody).asJsonObject
        val message = root.getAsJsonArray("choices")
            .get(0)
            .asJsonObject
            .getAsJsonObject("message")
        if (!message.has("role") || message.get("role").isJsonNull) {
            message.addProperty("role", "assistant")
        }
        val content = message.get("content")
            ?.takeIf { !it.isJsonNull }
            ?.asString
            .orEmpty()
        val calls = ArrayList<ToolCall>()
        val toolCalls = message.get("tool_calls")
        if (toolCalls != null && toolCalls.isJsonArray) {
            toolCalls.asJsonArray.forEach { element ->
                val call = element.asJsonObject
                val function = call.getAsJsonObject("function")
                calls.add(
                    ToolCall(
                        id = call.get("id")?.asString ?: "",
                        name = function.get("name")?.asString ?: "",
                        arguments = function.get("arguments")?.let { arguments ->
                            if (arguments.isJsonPrimitive) arguments.asString else arguments.toString()
                        } ?: "{}",
                    )
                )
            }
        }
        return AssistantMessage(content = content, toolCalls = calls, raw = message)
    }

    private fun systemPrompt(context: LibraryChatContext?): String {
        val reading = if (context?.itemKey.isNullOrBlank()) {
            "用户正在浏览文献列表。"
        } else {
            "用户正在阅读条目 key=${context?.itemKey}，位置：${context?.pageLabel ?: "未知"}。问题默认针对当前这一页。"
        }
        return "你是本机 Zotero 文库助手。可以搜索、阅读、修改这台设备上的文献、笔记、批注、标签和分类。" +
            "用户从阅读器提问时，默认只讨论当前页。消息里如果带了该页文字或截图，就根据这些内容回答，不要编造页面上没有的内容。" +
            "不要编造库里没有的条目。写操作完成后说明新的 key。" +
            "新建高亮如果没有文字坐标，只出现在侧边栏，不会自动标到 PDF 的某个词上。回答用简体中文。" +
            "公式用 LaTeX：行内写成 \\( ... \\)，单独成段写成 \\[ ... \\]。$reading"
    }

    private fun chatMessage(turn: LibraryChatTurn): JsonObject {
        val image = turn.imageDataUrl
        if (image.isNullOrBlank()) {
            return textMessage(turn.role, turn.modelContent)
        }
        val parts = JsonArray()
        parts.add(JsonObject().apply {
            addProperty("type", "text")
            addProperty("text", turn.modelContent)
        })
        parts.add(JsonObject().apply {
            addProperty("type", "image_url")
            add("image_url", JsonObject().apply {
                addProperty("url", image)
            })
        })
        return JsonObject().apply {
            addProperty("role", turn.role)
            add("content", parts)
        }
    }

    private fun textMessage(role: String, content: String): JsonObject {
        val message = JsonObject()
        message.addProperty("role", role)
        message.addProperty("content", content)
        return message
    }

    private fun toolSchemas(): JsonArray {
        val tools = JsonArray()
        tools.add(tool("search_library", "按题名、作者、标签或字段搜索文献", listOf("query", "tag", "field", "value")))
        tools.add(tool("read_item", "读取一条文献的字段、笔记全文和批注", listOf("key")))
        tools.add(tool("list_recent_items", "列出最近修改的文献", emptyList()))
        tools.add(tool("list_tags", "列出文库里的标签", emptyList()))
        tools.add(tool("list_collections", "列出分类树", emptyList()))
        tools.add(tool("search_collections", "按名称查找分类", listOf("query")))
        tools.add(tool("list_collection_items", "列出一个分类里的文献", listOf("collection")))
        tools.add(tool("get_notes", "读取或搜索笔记全文", listOf("key", "query")))
        tools.add(tool("get_annotations", "读取一条文献的批注", listOf("key")))
        tools.add(tool("get_attachment_paths", "读取附件在本机的文件路径", listOf("key")))
        tools.add(tool("get_fulltext", "读取已经抽出的附件纯文本", listOf("key")))
        tools.add(tool("export_bibliography", "用当前引用样式导出参考文献", listOf("key", "keys")))
        tools.add(tool("manage_note", "创建、修改或删除笔记。action=create|update|delete", listOf("action", "key", "parent_key", "text", "collection_key")))
        tools.add(tool("create_annotation", "在附件上新建高亮、下划线或便签。type=highlight|underline|note", listOf("parent_key", "type", "page", "text", "comment", "color")))
        tools.add(tool("update_annotation", "修改批注的评论、颜色或摘录", listOf("key", "comment", "color", "text")))
        tools.add(tool("delete_annotation", "把批注移入回收站", listOf("key")))
        tools.add(tool("update_item", "修改文献字段和标签。fields 是对象，tags 是字符串数组", listOf("key", "fields", "tags")))
        tools.add(tool("set_item_collections", "把文献加入或移出分类。action=add|remove", listOf("key", "keys", "collection", "action")))
        tools.add(tool("manage_collection", "创建、改名或删除分类。action=create|update|delete", listOf("action", "key", "name", "parent_key")))
        tools.add(tool("trash_item", "把文献移入回收站", listOf("key", "keys")))
        return tools
    }

    private fun tool(name: String, description: String, arguments: List<String>): JsonObject {
        val properties = JsonObject()
        arguments.forEach { argument ->
            properties.add(argument, JsonObject().apply { addProperty("type", "string") })
        }
        return JsonObject().apply {
            addProperty("type", "function")
            add("function", JsonObject().apply {
                addProperty("name", name)
                addProperty("description", description)
                add("parameters", JsonObject().apply {
                    addProperty("type", "object")
                    add("properties", properties)
                })
            })
        }
    }

    private fun chatCompletionsUrl(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return if (trimmed.endsWith("/chat/completions")) {
            trimmed
        } else {
            "$trimmed/chat/completions"
        }
    }

    private data class ToolCall(
        val id: String,
        val name: String,
        val arguments: String,
    )

    private data class AssistantMessage(
        val content: String,
        val toolCalls: List<ToolCall>,
        val raw: JsonObject,
    )

    private companion object {
        const val MAX_TOOL_ROUNDS = 4
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
