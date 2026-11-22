package com.mncat.ncm_solver

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

object ArtistSerializer : JsonTransformingSerializer<List<List<String>>>(
    ListSerializer(ListSerializer(String.serializer()))
) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        buildJsonArray {
            element.jsonArray.forEach { inner ->
                add(buildJsonArray {
                    inner.jsonArray
                        .filter { it.jsonPrimitive.isString }
                        .forEach { add(it) }
                })
            }
        }
}

// 非关键字段都给默认值：个别 NCM 缺字段时只影响对应显示，不会让整个文件解码失败
@Serializable
data class MetaData(
    val album: String = "",
    val alias: List<String> = emptyList(),
    @Serializable(with = ArtistSerializer::class)
    val artist: List<List<String>> = emptyList(),
    val format: String,
    val musicName: String,
)

fun artistsToString(artists: List<List<String>>): String {
    // 用 index 拼接，避免空列表越界；同时兼容同名歌手（不能用元素值判断是否为最后一个）
    return artists.mapNotNull { it.firstOrNull() }.joinToString(", ")
}