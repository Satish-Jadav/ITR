package `in`.zerotax.core.taxengine.compiler.official

import com.fasterxml.jackson.databind.ObjectMapper
import com.networknt.schema.JsonSchema
import com.networknt.schema.JsonSchemaFactory
import com.networknt.schema.SpecVersion

/** Loads an official CBDT schema from test resources and lists every validation error for a file. */
object OfficialSchemaValidator {
    private val mapper = ObjectMapper()
    private val cache = mutableMapOf<String, JsonSchema>()

    fun errors(schemaFile: String, json: String): List<String> {
        val schema = cache.getOrPut(schemaFile) {
            val stream = javaClass.classLoader.getResourceAsStream("official-schemas/ay2026-27/$schemaFile")
                ?: error("Missing schema $schemaFile in test resources")
            JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V4).getSchema(stream)
        }
        return schema.validate(mapper.readTree(json)).map { it.message }.sorted()
    }
}
