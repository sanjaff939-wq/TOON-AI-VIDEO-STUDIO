package com.example.video

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types

internal object JsonCompat {
    private val moshi: Moshi = Moshi.Builder().build()
    private val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(mapType)

    fun parseObject(raw: String): Map<String, Any?>? = runCatching {
        if (raw.isBlank()) null else mapAdapter.fromJson(raw)
    }.getOrNull()

    fun toJson(map: Map<String, Any?>): String = mapAdapter.toJson(map)

    @Suppress("UNCHECKED_CAST")
    fun asMap(value: Any?): Map<String, Any?>? = value as? Map<String, Any?>

    @Suppress("UNCHECKED_CAST")
    fun asList(value: Any?): List<Any?>? = value as? List<Any?>

    fun asString(value: Any?): String? = value as? String

    fun asBoolean(value: Any?): Boolean = value as? Boolean ?: false
}
