package com.rchdliang.copymanga_neo.data.local.portable

import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.json.*

/** 启动页只接收文件名和字段路径，不暴露包含凭据或阅读内容的 JSON。 */
internal class UnknownDocumentFields(
    val fileName: String,
    val paths: List<String>,
    val clear: suspend () -> Unit
) : IllegalArgumentException("本地文档 $fileName 包含未知字段")

private val simpleName = Regex("[A-Za-z_][A-Za-z0-9_]*")

// 只在严格反序列化失败时遍历。Map 的键是用户数据，不是模型字段。
internal fun JsonElement.withoutUnknownFields(
    descriptor: SerialDescriptor,
    paths: MutableList<String>,
    path: String = "$"
): JsonElement = when {
    this is JsonObject && descriptor.kind == StructureKind.CLASS -> buildJsonObject {
        for ((name, value) in this@withoutUnknownFields) {
            val index = descriptor.getElementIndex(name)
            val child = if (simpleName.matches(name)) "$path.$name" else "$path[${JsonPrimitive(name)}]"
            when {
                index != CompositeDecoder.UNKNOWN_NAME ->
                    put(name, value.withoutUnknownFields(descriptor.getElementDescriptor(index), paths, child))
                // 单开关版的兼容字段由自定义反序列化器读取，不能随其他未知字段删除。
                descriptor == AppSettingsDiskSerializer.descriptor && name == "hapticsEnabled" -> put(name, value)
                else -> paths += child
            }
        }
    }
    this is JsonArray && descriptor.kind == StructureKind.LIST -> JsonArray(mapIndexed { index, item ->
        item.withoutUnknownFields(descriptor.getElementDescriptor(0), paths, "$path[$index]")
    })
    this is JsonObject && descriptor.kind == StructureKind.MAP -> JsonObject(mapValues { (key, value) ->
        value.withoutUnknownFields(descriptor.getElementDescriptor(1), paths, "$path[${JsonPrimitive(key)}]")
    })
    else -> this
}
