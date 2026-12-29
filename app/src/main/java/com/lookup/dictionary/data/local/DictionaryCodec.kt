package com.lookup.dictionary.data.local

import com.lookup.dictionary.domain.model.DefinitionGroup
import com.lookup.dictionary.domain.model.ExampleSentence
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight codec built on Android's platform org.json to avoid heavy
 * reflection/serialization libraries while preserving structured bilingual entries.
 */
object DictionaryCodec {

    fun encodeDefinitions(groups: List<DefinitionGroup>): String {
        val arr = JSONArray()
        for (g in groups) {
            val obj = JSONObject()
            if (!g.context.isNullOrBlank()) {
                obj.put("c", g.context)
            }
            obj.put("en", g.english)
            obj.put("ar", g.arabic)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeDefinitions(json: String): List<DefinitionGroup> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val context = obj.optString("c", obj.optString("context", "")).takeIf { it.isNotBlank() }
                    val english = obj.optString("en", obj.optString("english", "")).trim()
                    val arabic = obj.optString("ar", obj.optString("arabic", "")).trim()
                    if (english.isNotEmpty() || arabic.isNotEmpty()) {
                        add(DefinitionGroup(context = context, english = english, arabic = arabic))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeExamples(examples: List<ExampleSentence>): String {
        if (examples.isEmpty()) return "[]"
        val arr = JSONArray()
        for (ex in examples) {
            val obj = JSONObject()
            obj.put("en", ex.english)
            if (!ex.arabic.isNullOrBlank()) {
                obj.put("ar", ex.arabic)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decodeExamples(json: String): List<ExampleSentence> {
        if (json.isBlank() || json == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val item = arr.opt(i)
                    when (item) {
                        is JSONObject -> {
                            val en = item.optString("en", item.optString("english", "")).trim()
                            val ar = item.optString("ar", item.optString("arabic", "")).trim().takeIf { it.isNotEmpty() }
                            if (en.isNotEmpty()) add(ExampleSentence(english = en, arabic = ar))
                        }
                        is String -> {
                            if (item.isNotBlank()) add(ExampleSentence(english = item.trim()))
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeSynonyms(synonyms: List<String>): String {
        if (synonyms.isEmpty()) return "[]"
        val arr = JSONArray()
        synonyms.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .forEach { arr.put(it) }
        return arr.toString()
    }

    fun decodeSynonyms(json: String): List<String> {
        if (json.isBlank() || json == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotEmpty()) add(value)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun buildSearchText(
        definitions: List<DefinitionGroup>,
        synonyms: List<String>
    ): String {
        val sb = StringBuilder()
        for (def in definitions) {
            if (!def.context.isNullOrBlank()) {
                sb.append(def.context).append(' ')
            }
            if (def.english.isNotBlank()) {
                sb.append(def.english).append(' ')
            }
            if (def.arabic.isNotBlank()) {
                sb.append(def.arabic).append(' ')
            }
        }
        for (syn in synonyms) {
            sb.append(syn).append(' ')
        }
        return sb.toString().trim()
    }
}
