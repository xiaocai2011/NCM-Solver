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

object IdSerializer : JsonTransformingSerializer<String>(
    String.serializer(),
) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        return JsonPrimitive(element.jsonPrimitive.content)
    }
}

@Serializable
data class MetaData(
    val album: String,
    val alias: List<String>,
    @Serializable(with = ArtistSerializer::class)
    val artist: List<List<String>>,
    val format: String,
    @Serializable(with = IdSerializer::class)
    val musicId: String,
    val musicName: String,
)

fun artistsToString(artists: List<List<String>>): String {
    var result = ""
    for (artist in artists) {
        result += artist[0]
        if (artist != artists[artists.size - 1]) {
            result += ", "
        }
    }
    return result
}