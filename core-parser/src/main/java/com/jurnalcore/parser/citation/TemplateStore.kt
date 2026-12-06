package com.jurnalcore.parser.citation

import com.jurnalcore.parser.model.TemplatePreset
import java.util.concurrent.ConcurrentHashMap

interface TemplateStore {
    fun list(): List<TemplatePreset>
    fun get(id: String): TemplatePreset?
    fun save(preset: TemplatePreset)
    fun delete(id: String): Boolean
}

class InMemoryTemplateStore : TemplateStore {
    private val map = ConcurrentHashMap<String, TemplatePreset>()

    override fun list(): List<TemplatePreset> =
        map.values.sortedByDescending { it.createdAt }

    override fun get(id: String): TemplatePreset? = map[id]

    override fun save(preset: TemplatePreset) {
        map[preset.id] = preset
    }

    override fun delete(id: String): Boolean = map.remove(id) != null
}
