package com.sumizuri.app.data.model.controls

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.put

private const val VersionField = "version"
private const val BindsVersion = 2

// The bindings as text, for the database. Reading is forgiving: a place that is missing keeps its usual bindings, and a step of an action this version does not know is left out, as is a binding with no steps left.
fun KeyBinds.toJson(): String = buildJsonObject {
    put(VersionField, BindsVersion)
    for (place in KeyPlace.entries) {
        put(
            place.name.lowercase(),
            buildJsonArray {
                of(place).forEach { add(bindToJson(it)) }
            },
        )
    }
}.toString()

fun keyBindsOf(text: String): KeyBinds? {
    val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
    fun place(place: KeyPlace): List<KeyBind> {
        val list = root[place.name.lowercase()] as? JsonArray ?: return KeyBinds.Defaults.of(place)
        val seen = HashSet<Any>()
        return list.mapNotNull(::bindOf).filter { seen.add(it.chord) }
    }
    val binds = KeyBinds(place(KeyPlace.Reader), place(KeyPlace.Player), place(KeyPlace.Everywhere))
    // Text without a version was made while a few usual keys, such as F11 for the full screen, were left out by mistake. From then on a key that is not there was taken away by the person.
    return if (root[VersionField] == null) binds.completed() else binds
}

private fun bindToJson(bind: KeyBind): JsonObject = buildJsonObject {
    put("key", chordToJson(bind.chord))
    put(
        "steps",
        buildJsonArray {
            for (step in bind.steps) {
                add(
                    buildJsonObject {
                        put("action", step.action)
                        step.value?.let { put("value", it) }
                    },
                )
            }
        },
    )
    bind.name?.let { put("name", it) }
}

private fun bindOf(element: JsonElement): KeyBind? {
    val obj = element as? JsonObject ?: return null
    val chord = obj["key"]?.let(::chordOf) ?: return null
    val steps = (obj["steps"] as? JsonArray).orEmpty().mapNotNull { item ->
        val step = item as? JsonObject ?: return@mapNotNull null
        val action =
            (step["action"] as? JsonPrimitive)?.contentOrNull?.takeIf { BindCatalog.of(it) != null }
                ?: return@mapNotNull null
        KeyStep(action, (step["value"] as? JsonPrimitive)?.floatOrNull)
    }
    if (steps.isEmpty()) return null
    return KeyBind(chord, steps, (obj["name"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() })
}
