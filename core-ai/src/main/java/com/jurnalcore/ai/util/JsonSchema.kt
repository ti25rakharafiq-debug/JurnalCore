package com.jurnalcore.ai.util

import org.json.JSONArray
import org.json.JSONObject

object Schema {

    fun string(description: String? = null, options: List<String>? = null): JSONObject {
        val o = JSONObject().put("type", "STRING")
        if (description != null) o.put("description", description)
        if (options != null) o.put("enum", JSONArray(options))
        return o
    }

    fun number(description: String? = null): JSONObject {
        val o = JSONObject().put("type", "NUMBER")
        if (description != null) o.put("description", description)
        return o
    }

    fun integer(description: String? = null): JSONObject {
        val o = JSONObject().put("type", "INTEGER")
        if (description != null) o.put("description", description)
        return o
    }

    fun boolean(description: String? = null): JSONObject {
        val o = JSONObject().put("type", "BOOLEAN")
        if (description != null) o.put("description", description)
        return o
    }

    fun array(items: JSONObject, description: String? = null): JSONObject {
        val o = JSONObject().put("type", "ARRAY").put("items", items)
        if (description != null) o.put("description", description)
        return o
    }

    fun obj(
        properties: Map<String, JSONObject>,
        required: List<String>? = null,
        description: String? = null
    ): JSONObject {
        val props = JSONObject()
        for ((k, v) in properties) props.put(k, v)
        val o = JSONObject().put("type", "OBJECT").put("properties", props)
        if (required != null && required.isNotEmpty()) o.put("required", JSONArray(required))
        if (description != null) o.put("description", description)
        return o
    }
}

object JsonUtil {
    fun strings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }

    fun objects(arr: JSONArray?): List<JSONObject> {
        if (arr == null) return emptyList()
        val out = ArrayList<JSONObject>()
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { out.add(it) }
        }
        return out
    }
}
