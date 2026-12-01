package org.zotero.android.screens.librarychat

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.realm.Realm
import io.realm.Sort
import io.realm.kotlin.createObject
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.zotero.android.api.pojo.sync.KeyBaseKeyPair
import org.zotero.android.architecture.Defaults
import org.zotero.android.citation.CitationController
import org.zotero.android.database.DbRequest
import org.zotero.android.database.DbWrapperMain
import org.zotero.android.database.objects.AllItemsDbRowCreator
import org.zotero.android.database.objects.AnnotationType
import org.zotero.android.database.objects.FieldKeys
import org.zotero.android.database.objects.ItemTypes
import org.zotero.android.database.objects.ObjectSyncState
import org.zotero.android.database.objects.RCollection
import org.zotero.android.database.objects.RCollectionChanges
import org.zotero.android.database.objects.RItem
import org.zotero.android.database.objects.RItemChanges
import org.zotero.android.database.objects.RItemField
import org.zotero.android.database.objects.RObjectChange
import org.zotero.android.database.objects.RTag
import org.zotero.android.database.objects.UpdatableChangeType
import org.zotero.android.database.requests.AssignItemsToCollectionsDbRequest
import org.zotero.android.database.requests.CreateCollectionDbRequest
import org.zotero.android.database.requests.CreateNoteDbRequest
import org.zotero.android.database.requests.EditItemFieldsDbRequest
import org.zotero.android.database.requests.EditNoteDbRequest
import org.zotero.android.database.requests.EditTagsForItemDbRequest
import org.zotero.android.database.requests.MarkItemsAsTrashedDbRequest
import org.zotero.android.database.requests.MarkObjectsAsDeletedDbRequest
import org.zotero.android.database.requests.key
import org.zotero.android.database.requests.library
import org.zotero.android.files.FileStore
import org.zotero.android.sync.DateParser
import org.zotero.android.sync.KeyGenerator
import org.zotero.android.sync.LibraryIdentifier
import org.zotero.android.sync.Note
import org.zotero.android.sync.SchemaController
import org.zotero.android.sync.Tag
import java.util.Date
import javax.inject.Inject

class LibraryChatTools @Inject constructor(
    private val dbWrapperMain: DbWrapperMain,
    private val fileStore: FileStore,
    private val defaults: Defaults,
    private val citationController: CitationController,
    private val schemaController: SchemaController,
    private val dateParser: DateParser,
    private val editItemFieldsDbRequestFactory: EditItemFieldsDbRequest.Factory,
) {
    fun execute(name: String, arguments: String, libraryId: LibraryIdentifier): String {
        val args = parseArgs(arguments)
        val text = try {
            when (name) {
                "search_library" -> search(libraryId, args.string("query"), args.string("tag"), args.string("field"), args.string("value"))
                "read_item" -> readItem(libraryId, args.string("key"))
                "list_recent_items" -> recent(libraryId)
                "list_tags" -> listTags(libraryId)
                "list_collections" -> listCollections(libraryId)
                "search_collections" -> searchCollections(libraryId, args.string("query"))
                "list_collection_items" -> collectionItems(libraryId, args.string("collection"))
                "get_notes" -> notes(libraryId, args.string("key"), args.string("query"))
                "get_annotations" -> annotations(libraryId, args.string("key"))
                "get_attachment_paths" -> attachmentPaths(libraryId, args.string("key"))
                "get_fulltext" -> fullText(libraryId, args.string("key"))
                "export_bibliography" -> bibliography(libraryId, args.stringList("keys").ifEmpty { listOf(args.string("key")) })
                "manage_note" -> manageNote(libraryId, args)
                "create_annotation" -> createAnnotation(libraryId, args)
                "update_annotation" -> updateAnnotation(libraryId, args)
                "delete_annotation" -> trashItems(libraryId, listOf(args.string("key")), "批注")
                "update_item" -> updateItem(libraryId, args)
                "set_item_collections" -> setItemCollections(libraryId, args)
                "manage_collection" -> manageCollection(libraryId, args)
                "trash_item" -> trashItems(libraryId, args.stringList("keys").ifEmpty { listOf(args.string("key")) }, "条目")
                else -> "未知工具：$name"
            }
        } catch (error: Exception) {
            "查询失败：${error.message ?: error.javaClass.simpleName}"
        }
        return text.take(MAX_CHARS)
    }

    private fun search(
        libraryId: LibraryIdentifier,
        query: String,
        tag: String,
        field: String,
        value: String,
    ): String {
        val needle = query.trim()
        val tagName = tag.trim()
        val fieldName = field.trim()
        val fieldValue = value.trim()
        if (needle.isEmpty() && tagName.isEmpty() && fieldName.isEmpty()) {
            return "请提供题名、作者、标签或字段条件。"
        }
        val lines = ArrayList<String>()
        withItems { database ->
            val results = database.where(RItem::class.java)
                .equalTo("deleted", false)
                .equalTo("trash", false)
                .isNull("parent")
                .notEqualTo("rawType", ItemTypes.annotation)
                .library(libraryId)
                .findAll()
                .filter { item ->
                    val queryMatches = needle.isEmpty() ||
                        item.displayTitle.contains(needle, ignoreCase = true) ||
                        (item.creatorSummary?.contains(needle, ignoreCase = true) == true)
                    val tagMatches = tagName.isEmpty() || item.tags?.any {
                        it.tag?.name.equals(tagName, ignoreCase = true) == true
                    } == true
                    val fieldMatches = fieldName.isEmpty() || item.fields.any {
                        it.key.equals(fieldName, ignoreCase = true) &&
                            it.value.contains(fieldValue, ignoreCase = true)
                    }
                    queryMatches && tagMatches && fieldMatches
                }
                .take(20)
            if (results.isEmpty()) {
                lines.add("没有找到匹配的条目。")
            } else {
                lines.add("找到 ${results.size} 条：")
                results.forEach { lines.add(summaryLine(it)) }
            }
        }
        return lines.joinToString("\n")
    }

    private fun recent(libraryId: LibraryIdentifier): String {
        val lines = ArrayList<String>()
        withItems { database ->
            val results = database.where(RItem::class.java)
                .equalTo("deleted", false)
                .equalTo("trash", false)
                .isNull("parent")
                .notEqualTo("rawType", ItemTypes.annotation)
                .notEqualTo("rawType", ItemTypes.attachment)
                .notEqualTo("rawType", ItemTypes.note)
                .library(libraryId)
                .sort("dateModified", Sort.DESCENDING)
                .limit(15)
                .findAll()
            if (results.isEmpty()) {
                lines.add("这个文库里还没有文献。")
            } else {
                lines.add("最近修改的文献：")
                results.forEach { lines.add(summaryLine(it)) }
            }
        }
        return lines.joinToString("\n")
    }

    private fun readItem(libraryId: LibraryIdentifier, key: String): String {
        val itemKey = key.trim()
        if (itemKey.isEmpty()) {
            return "请提供条目 key。"
        }
        var text = "没有找到 key 为 $itemKey 的条目。"
        withItems { database ->
            val item = database.where(RItem::class.java)
                .equalTo("deleted", false)
                .equalTo("key", itemKey)
                .library(libraryId)
                .findFirst()
            if (item != null) {
                text = formatItem(item)
            }
        }
        return text
    }

    private fun withItems(block: (io.realm.Realm) -> Unit) {
        if (!dbWrapperMain.isInitialized) {
            throw IllegalStateException("文库还没准备好")
        }
        dbWrapperMain.realmDbStorage.perform { coordinator ->
            block(coordinator.realm)
        }
    }

    private fun summaryLine(item: RItem): String {
        val creators = item.creatorSummary?.takeIf { it.isNotBlank() } ?: "无作者"
        return "${item.key} | ${item.displayTitle.ifBlank { "（无题名）" }} | $creators | ${item.rawType}"
    }

    private fun formatItem(item: RItem): String {
        val lines = ArrayList<String>()
        lines.add("key: ${item.key}")
        lines.add("type: ${item.rawType}")
        lines.add("title: ${item.displayTitle}")
        val creators = item.creators.joinToString("; ") { creator ->
            listOf(creator.firstName, creator.lastName, creator.name)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        }
        if (creators.isNotBlank()) {
            lines.add("creators: $creators")
        }
        val tags = item.tags?.mapNotNull { it.tag?.name }?.filter { it.isNotBlank() }.orEmpty()
        if (tags.isNotEmpty()) {
            lines.add("tags: ${tags.joinToString(", ")}")
        }
        item.fields.forEach { field ->
            if (field.key in includedFields && field.value.isNotBlank()) {
                lines.add("${field.key}: ${field.value.take(500)}")
            }
        }
        val notes = childNotes(item)
        if (notes.isNotEmpty()) {
            lines.add("notes:")
            notes.take(8).forEach { note ->
                lines.add("- key=${note.key} ${stripMarkup(noteText(note)).take(2000)}")
            }
        }
        val annotationItems = childAnnotations(item)
        if (annotationItems.isNotEmpty()) {
            lines.add("annotations:")
            annotationItems.take(20).forEach { lines.add(annotationLine(it)) }
        }
        val attachments = item.children
            ?.filter { it.rawType == ItemTypes.attachment && !it.deleted && !it.trash }
            ?.take(10)
            .orEmpty()
        if (attachments.isNotEmpty()) {
            lines.add("attachments:")
            attachments.forEach { attachment ->
                val filename = attachment.fields
                    .firstOrNull { it.key == FieldKeys.Item.Attachment.filename }
                    ?.value
                    ?.takeIf { it.isNotBlank() }
                    ?: attachment.displayTitle
                lines.add("- ${attachment.key} $filename")
            }
        }
        return lines.joinToString("\n")
    }

    private fun listTags(libraryId: LibraryIdentifier): String {
        val names = ArrayList<String>()
        withItems { database ->
            database.where(RTag::class.java)
                .library(libraryId)
                .sort("name", Sort.ASCENDING)
                .limit(200)
                .findAll()
                .forEach { if (it.name.isNotBlank()) names.add(it.name) }
        }
        return if (names.isEmpty()) "没有标签。" else names.joinToString("\n")
    }

    private fun listCollections(libraryId: LibraryIdentifier): String {
        val lines = ArrayList<String>()
        withItems { database ->
            val collections = liveCollections(database, libraryId)
            if (collections.isEmpty()) {
                lines.add("没有分类。")
            } else {
                val byParent = collections.groupBy { it.parentKey }
                fun walk(parent: String?, indent: String) {
                    byParent[parent].orEmpty().sortedBy { it.name }.forEach { collection ->
                        lines.add("$indent${collection.name} key=${collection.key}")
                        walk(collection.key, "$indent  ")
                    }
                }
                walk(null, "")
            }
        }
        return lines.joinToString("\n")
    }

    private fun searchCollections(libraryId: LibraryIdentifier, query: String): String {
        val needle = query.trim()
        if (needle.isEmpty()) return "请提供分类名称。"
        val lines = ArrayList<String>()
        withItems { database ->
            val matches = liveCollections(database, libraryId)
                .filter { it.name.contains(needle, ignoreCase = true) }
                .take(20)
            if (matches.isEmpty()) {
                lines.add("没有找到分类「$needle」。")
            } else {
                matches.forEach { lines.add("${it.name} key=${it.key}") }
            }
        }
        return lines.joinToString("\n")
    }

    private fun collectionItems(libraryId: LibraryIdentifier, collection: String): String {
        val nameOrKey = collection.trim()
        if (nameOrKey.isEmpty()) return "请提供分类 key 或名称。"
        val lines = ArrayList<String>()
        withItems { database ->
            val found = resolveCollections(database, libraryId, nameOrKey)
            if (found.isEmpty()) {
                lines.add("没有找到分类「$nameOrKey」。")
            } else {
                found.take(3).forEach { itemCollection ->
                    lines.add("分类 ${itemCollection.name} key=${itemCollection.key}")
                    val items = itemCollection.items.filter { !it.deleted && !it.trash }.take(30)
                    if (items.isEmpty()) lines.add("（空）") else items.forEach { lines.add(summaryLine(it)) }
                }
            }
        }
        return lines.joinToString("\n")
    }

    private fun notes(libraryId: LibraryIdentifier, key: String, query: String): String {
        val lines = ArrayList<String>()
        withItems { database ->
            val found = if (key.isNotBlank()) {
                val item = findItem(database, libraryId, key)
                if (item == null) emptyList() else childNotes(item)
            } else {
                database.where(RItem::class.java)
                    .equalTo("deleted", false)
                    .equalTo("trash", false)
                    .equalTo("rawType", ItemTypes.note)
                    .library(libraryId)
                    .findAll()
                    .filter { query.isBlank() || noteText(it).contains(query, ignoreCase = true) }
                    .take(20)
            }
            if (found.isEmpty()) {
                lines.add("没有找到笔记。")
            } else {
                found.forEach { note ->
                    lines.add("key=${note.key} parent=${note.parent?.key ?: ""}")
                    lines.add(stripMarkup(noteText(note)).take(2000))
                }
            }
        }
        return lines.joinToString("\n")
    }

    private fun annotations(libraryId: LibraryIdentifier, key: String): String {
        if (key.isBlank()) return "请提供文献或附件 key。"
        val lines = ArrayList<String>()
        withItems { database ->
            val item = findItem(database, libraryId, key)
            if (item == null) {
                lines.add("没有找到 key 为 $key 的条目。")
            } else {
                val found = childAnnotations(item)
                if (found.isEmpty()) lines.add("没有批注。")
                found.forEach { lines.add(annotationLine(it)) }
            }
        }
        return lines.joinToString("\n")
    }

    private fun attachmentPaths(libraryId: LibraryIdentifier, key: String): String {
        if (key.isBlank()) return "请提供文献或附件 key。"
        val lines = ArrayList<String>()
        withItems { database ->
            val item = findItem(database, libraryId, key) ?: return@withItems
            val attachments = if (item.rawType == ItemTypes.attachment) listOf(item) else childAttachments(item)
            if (attachments.isEmpty()) {
                lines.add("没有附件。")
            }
            attachments.forEach { attachment ->
                val filename = filenameOf(attachment)
                val file = fileStore.attachmentFile(libraryId, attachment.key, filename)
                val state = if (file.exists() && file.length() > 0L) file.absolutePath else "文件不在本机"
                lines.add("${attachment.key} $filename $state")
            }
        }
        return if (lines.isEmpty()) "没有找到 key 为 $key 的条目。" else lines.joinToString("\n")
    }

    private fun fullText(libraryId: LibraryIdentifier, key: String): String {
        if (key.isBlank()) return "请提供条目 key。"
        var text = "没有找到 key 为 $key 的条目。"
        withItems { database ->
            val item = findItem(database, libraryId, key) ?: return@withItems
            val parts = ArrayList<String>()
            fun addText(source: RItem) {
                val body = source.htmlFreeContent?.takeIf { it.isNotBlank() }
                    ?: source.fields.firstOrNull { it.key == FieldKeys.Item.note }?.value
                if (!body.isNullOrBlank()) parts.add(stripMarkup(body))
            }
            addText(item)
            childAttachments(item).forEach(::addText)
            text = if (parts.isEmpty()) {
                "这条文献没有已经抽出的纯文本，不能按页截图。"
            } else {
                parts.joinToString("\n\n").take(6000)
            }
        }
        return text
    }

    private fun bibliography(libraryId: LibraryIdentifier, keys: List<String>): String {
        val itemKeys = keys.map { it.trim() }.filter { it.isNotEmpty() }
        if (itemKeys.isEmpty()) return "请提供条目 key。"
        return try {
            runBlocking {
                withTimeout(20_000) {
                    val session = citationController.startSession(
                        itemIds = itemKeys.toSet(),
                        libraryId = libraryId,
                        styleId = defaults.getQuickCopyStyleId(),
                        localeId = defaults.getQuickCopyCslLocaleId(),
                    )
                    citationController.bibliography(session, CitationController.Format.text)
                }
            }
        } catch (error: Exception) {
            val lines = ArrayList<String>()
            withItems { database ->
                itemKeys.forEach { key ->
                    val item = findItem(database, libraryId, key)
                    lines.add(
                        if (item == null) {
                            "没有找到 $key"
                        } else {
                            val year = item.fields.firstOrNull { it.key == FieldKeys.Item.date }?.value.orEmpty()
                            "${item.creatorSummary ?: "无作者"} ($year). ${item.displayTitle}."
                        }
                    )
                }
            }
            lines.add("引用样式引擎不可用：${error.message ?: "未知错误"}")
            lines.joinToString("\n")
        }
    }

    private fun manageNote(libraryId: LibraryIdentifier, args: JsonObject): String {
        val action = args.string("action").ifBlank { "create" }
        return write { database ->
            when (action) {
                "create" -> {
                    val text = args.string("text")
                    if (text.isBlank()) return@write "请提供笔记正文。"
                    val key = KeyGenerator.newKey()
                    val parentKey = args.string("parent_key").ifBlank { null }
                    CreateNoteDbRequest(
                        note = Note(key = key, text = text, tags = emptyList()),
                        localizedType = schemaController.localizedItemType(ItemTypes.note) ?: "Note",
                        libraryId = libraryId,
                        collectionKey = args.string("collection_key").ifBlank { null },
                        parentKey = parentKey,
                    ).process(database)
                    "已创建笔记 key=$key"
                }
                "update" -> {
                    val key = args.string("key")
                    val existing = findItem(database, libraryId, key)
                        ?: return@write "没有找到笔记 $key。"
                    EditNoteDbRequest(
                        note = Note(
                            key = key,
                            text = args.string("text"),
                            tags = existing.tags?.map { Tag(it) } ?: emptyList(),
                        ),
                        libraryId = libraryId,
                    ).process(database)
                    "已修改笔记 key=$key"
                }
                "delete" -> {
                    val key = args.string("key")
                    MarkItemsAsTrashedDbRequest(listOf(key), libraryId, true).process(database)
                    "已把笔记 key=$key 移入回收站。"
                }
                else -> "action 只能是 create、update 或 delete。"
            }
        }
    }

    private fun createAnnotation(libraryId: LibraryIdentifier, args: JsonObject): String {
        val parentKey = args.string("parent_key")
        if (parentKey.isBlank()) return "请提供文献或附件 key。"
        val typeName = args.string("type").ifBlank { "highlight" }
        val type = runCatching { AnnotationType.valueOf(typeName) }.getOrElse {
            return "批注类型只能是 highlight、underline 或 note。"
        }
        return write { database ->
            val requested = findItem(database, libraryId, parentKey)
                ?: return@write "没有找到 $parentKey。"
            val parent = if (requested.rawType == ItemTypes.attachment) {
                requested
            } else {
                childAttachments(requested).firstOrNull() ?: requested
            }
            val key = KeyGenerator.newKey()
            val item = database.createObject<RItem>()
            item.key = key
            item.rawType = ItemTypes.annotation
            item.localizedType = schemaController.localizedItemType(ItemTypes.annotation) ?: "Annotation"
            item.annotationType = type.name
            item.syncState = ObjectSyncState.synced.name
            item.changeType = UpdatableChangeType.user.name
            item.dateAdded = Date()
            item.dateModified = Date()
            item.libraryId = libraryId
            item.parent = parent
            val comment = args.string("comment")
            val quote = args.string("text")
            val color = args.string("color").ifBlank { "#ffd400" }
            val page = args.string("page").ifBlank { "1" }
            val pageIndex = ((page.toIntOrNull() ?: 1) - 1).coerceAtLeast(0)
            val sortIndex = "00000|${System.currentTimeMillis()}|00000"
            item.annotationSortIndex = sortIndex
            item.htmlFreeContent = comment.ifBlank { null }
            mapOf(
                FieldKeys.Item.Annotation.type to type.name,
                FieldKeys.Item.Annotation.color to color,
                FieldKeys.Item.Annotation.comment to comment,
                FieldKeys.Item.Annotation.text to quote,
                FieldKeys.Item.Annotation.pageLabel to page,
                FieldKeys.Item.Annotation.sortIndex to sortIndex,
                FieldKeys.Item.Annotation.position to
                    "{\"pageIndex\":$pageIndex,\"rects\":[]}",
            ).forEach { (fieldKey, fieldValue) ->
                val field = database.createEmbeddedObject(RItemField::class.java, item, "fields")
                field.key = fieldKey
                field.value = fieldValue
                field.changed = true
            }
            item.changes.add(
                RObjectChange.create(
                    changes = listOf(RItemChanges.type, RItemChanges.parent, RItemChanges.fields)
                )
            )
            AllItemsDbRowCreator.createOrUpdate(item, database)
            AllItemsDbRowCreator.createOrUpdate(parent, database)
            "已创建${type.name}批注 key=$key。没有文字坐标时它出现在侧边栏，不会自动标到 PDF 的某个词上。"
        }
    }

    private fun updateAnnotation(libraryId: LibraryIdentifier, args: JsonObject): String {
        val key = args.string("key")
        if (key.isBlank()) return "请提供批注 key。"
        val values = linkedMapOf<KeyBaseKeyPair, String>()
        if (args.has("comment")) values[KeyBaseKeyPair(FieldKeys.Item.Annotation.comment, null)] = args.string("comment")
        if (args.has("color")) values[KeyBaseKeyPair(FieldKeys.Item.Annotation.color, null)] = args.string("color")
        if (args.has("text")) values[KeyBaseKeyPair(FieldKeys.Item.Annotation.text, null)] = args.string("text")
        if (values.isEmpty()) return "请提供要修改的 comment、color 或 text。"
        return write { database ->
            editItemFieldsDbRequestFactory.create(key, libraryId, values).process(database)
            "已修改批注 key=$key"
        }
    }

    private fun updateItem(libraryId: LibraryIdentifier, args: JsonObject): String {
        val key = args.string("key")
        if (key.isBlank()) return "请提供条目 key。"
        val fieldValues = linkedMapOf<KeyBaseKeyPair, String>()
        val fieldsElement = args.get("fields")
        if (fieldsElement != null && fieldsElement.isJsonObject) {
            fieldsElement.asJsonObject.entrySet().forEach { (field, value) ->
                if (!value.isJsonNull) fieldValues[KeyBaseKeyPair(field, null)] = value.asString
            }
        }
        val tags = args.stringList("tags").map { Tag(name = it, color = "") }
        return write { database ->
            if (findItem(database, libraryId, key) == null) return@write "没有找到 $key。"
            if (fieldValues.isNotEmpty()) {
                fieldValues.forEach { (pair, value) ->
                    val item = findItem(database, libraryId, key) ?: return@forEach
                    var field = item.fields.where().key(pair.key).findFirst()
                    if (field == null) {
                        field = database.createEmbeddedObject(RItemField::class.java, item, "fields")
                        field.key = pair.key
                    }
                    field.value = value
                    field.changed = true
                    if (pair.key == FieldKeys.Item.title) item.set(title = value)
                    if (pair.key == FieldKeys.Item.date) item.setDateFieldMetadata(value, dateParser)
                }
                val item = findItem(database, libraryId, key)
                if (item != null) {
                    item.changeType = UpdatableChangeType.user.name
                    item.dateModified = Date()
                    item.changes.add(RObjectChange.create(changes = listOf(RItemChanges.fields)))
                    AllItemsDbRowCreator.createOrUpdate(item, database)
                }
            }
            if (args.has("tags")) {
                EditTagsForItemDbRequest(key, libraryId, tags).process(database)
                findItem(database, libraryId, key)?.let { AllItemsDbRowCreator.createOrUpdate(it, database) }
            }
            "已更新条目 key=$key"
        }
    }

    private fun setItemCollections(libraryId: LibraryIdentifier, args: JsonObject): String {
        val itemKeys = args.stringList("keys").ifEmpty { listOf(args.string("key")) }.filter { it.isNotBlank() }
        val collection = args.string("collection")
        val action = args.string("action").ifBlank { "add" }
        if (itemKeys.isEmpty() || collection.isBlank()) return "请提供条目 key 和分类。"
        return write { database ->
            val found = resolveCollections(database, libraryId, collection)
            if (found.isEmpty()) return@write "没有找到分类「$collection」。"
            val collectionKeys = found.map { it.key }.toSet()
            if (action == "remove") {
                found.forEach { itemCollection ->
                    itemKeys.forEach { itemKey ->
                        val item = itemCollection.items.where().key(itemKey).findFirst()
                        if (item != null) {
                            itemCollection.items.remove(item)
                            item.changeType = UpdatableChangeType.user.name
                            item.changes.add(RObjectChange.create(changes = listOf(RItemChanges.collections)))
                        }
                    }
                }
                "已从分类移出 ${itemKeys.joinToString(",")}。"
            } else {
                AssignItemsToCollectionsDbRequest(collectionKeys, itemKeys.toSet(), libraryId).process(database)
                "已加入分类 ${found.joinToString { it.name }}。"
            }
        }
    }

    private fun manageCollection(libraryId: LibraryIdentifier, args: JsonObject): String {
        val action = args.string("action").ifBlank { "create" }
        return write { database ->
            when (action) {
                "create" -> {
                    val name = args.string("name")
                    if (name.isBlank()) return@write "请提供分类名称。"
                    val key = KeyGenerator.newKey()
                    CreateCollectionDbRequest(
                        libraryId = libraryId,
                        key = key,
                        name = name,
                        parentKey = args.string("parent_key").ifBlank { null },
                    ).process(database)
                    database.where(RCollection::class.java).equalTo("key", key).library(libraryId).findFirst()?.let {
                        it.dateModified = Date()
                        it.lastUsed = Date()
                    }
                    "已创建分类 key=$key"
                }
                "update" -> {
                    val key = args.string("key")
                    val collection = database.where(RCollection::class.java).equalTo("key", key).library(libraryId).findFirst()
                        ?: return@write "没有找到分类 $key。"
                    val name = args.string("name")
                    if (name.isNotBlank()) collection.name = name
                    val parent = args.string("parent_key")
                    if (args.has("parent_key")) collection.parentKey = parent.ifBlank { null }
                    collection.changeType = UpdatableChangeType.user.name
                    collection.dateModified = Date()
                    collection.changes.add(RObjectChange.create(changes = listOf(RCollectionChanges.nameS, RCollectionChanges.parent)))
                    "已修改分类 key=$key"
                }
                "delete" -> {
                    val key = args.string("key")
                    MarkObjectsAsDeletedDbRequest(RCollection::class, listOf(key), libraryId).process(database)
                    "已删除分类 key=$key"
                }
                else -> "action 只能是 create、update 或 delete。"
            }
        }
    }

    private fun trashItems(libraryId: LibraryIdentifier, keys: List<String>, label: String): String {
        val itemKeys = keys.map { it.trim() }.filter { it.isNotEmpty() }
        if (itemKeys.isEmpty()) return "请提供${label} key。"
        return write { database ->
            MarkItemsAsTrashedDbRequest(itemKeys, libraryId, true).process(database)
            "已把${label} ${itemKeys.joinToString(",")} 移入回收站。"
        }
    }

    private fun write(block: (Realm) -> String): String {
        if (!dbWrapperMain.isInitialized) return "文库还没准备好。"
        var result = ""
        dbWrapperMain.realmDbStorage.perform(object : DbRequest {
            override val needsWrite = true
            override fun process(database: Realm) {
                result = block(database)
            }
        })
        return result.take(MAX_CHARS)
    }

    private fun liveCollections(database: Realm, libraryId: LibraryIdentifier): List<RCollection> {
        return database.where(RCollection::class.java)
            .equalTo("deleted", false)
            .library(libraryId)
            .findAll()
            .filter { !it.deleted }
    }

    private fun resolveCollections(
        database: Realm,
        libraryId: LibraryIdentifier,
        nameOrKey: String,
    ): List<RCollection> {
        val byKey = database.where(RCollection::class.java).key(nameOrKey, libraryId).findFirst()
        if (byKey != null && !byKey.deleted) return listOf(byKey)
        return liveCollections(database, libraryId).filter { it.name.equals(nameOrKey, ignoreCase = true) }
    }

    private fun findItem(database: Realm, libraryId: LibraryIdentifier, key: String): RItem? {
        return database.where(RItem::class.java)
            .equalTo("deleted", false)
            .equalTo("key", key)
            .library(libraryId)
            .findFirst()
    }

    private fun childNotes(item: RItem): List<RItem> {
        val own = if (item.rawType == ItemTypes.note) listOf(item) else emptyList()
        val children = item.children
            ?.filter { it.rawType == ItemTypes.note && !it.deleted && !it.trash }
            .orEmpty()
        return own + children
    }

    private fun childAnnotations(item: RItem): List<RItem> {
        val direct = item.children
            ?.filter { it.rawType == ItemTypes.annotation && !it.deleted && !it.trash }
            .orEmpty()
        val nested = childAttachments(item).flatMap { attachment ->
            attachment.children
                ?.filter { it.rawType == ItemTypes.annotation && !it.deleted && !it.trash }
                .orEmpty()
        }
        return (direct + nested).distinctBy { it.key }
    }

    private fun childAttachments(item: RItem): List<RItem> {
        if (item.rawType == ItemTypes.attachment) return listOf(item)
        return item.children
            ?.filter { it.rawType == ItemTypes.attachment && !it.deleted && !it.trash }
            .orEmpty()
    }

    private fun noteText(note: RItem): String {
        return note.fields.firstOrNull { it.key == FieldKeys.Item.note }?.value
            ?: note.htmlFreeContent
            ?: ""
    }

    private fun filenameOf(attachment: RItem): String {
        return attachment.fields
            .firstOrNull { it.key == FieldKeys.Item.Attachment.filename }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: attachment.displayTitle.ifBlank { "file" }
    }

    private fun annotationLine(annotation: RItem): String {
        fun field(name: String) = annotation.fields.firstOrNull { it.key == name }?.value.orEmpty()
        return "key=${annotation.key} type=${annotation.annotationType} page=${field(FieldKeys.Item.Annotation.pageLabel)} " +
            "color=${field(FieldKeys.Item.Annotation.color)} text=${field(FieldKeys.Item.Annotation.text).take(300)} " +
            "comment=${field(FieldKeys.Item.Annotation.comment).take(300)}"
    }

    private fun stripMarkup(value: String): String {
        return value
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun parseArgs(arguments: String): JsonObject {
        return try {
            JsonParser.parseString(arguments).asJsonObject
        } catch (_: Exception) {
            JsonObject()
        }
    }

    private fun JsonObject.string(name: String): String {
        val value = get(name) ?: return ""
        return if (value.isJsonNull) "" else value.asString
    }

    private fun JsonObject.stringList(name: String): List<String> {
        val value = get(name) ?: return emptyList()
        return when {
            value.isJsonArray -> value.asJsonArray.mapNotNull { element ->
                if (element.isJsonNull) null else element.asString
            }
            value.isJsonPrimitive -> value.asString.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
    }

    private companion object {
        const val MAX_CHARS = 8_000
        val includedFields = setOf(
            FieldKeys.Item.title,
            FieldKeys.Item.abstractN,
            FieldKeys.Item.date,
            FieldKeys.Item.publicationTitle,
            FieldKeys.Item.doi,
            FieldKeys.Item.url,
            FieldKeys.Item.note,
        )
    }
}
