package com.wangzan101.mika.core.tool

import com.wangzan101.mika.core.capability.Capability
import com.wangzan101.mika.core.capability.CapabilityStatus
import com.wangzan101.mika.core.capability.PromptEnv
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Property schema definition for a host-provided [HostTool]. */
data class HostToolProp(
    val type: String,
    val description: String,
    val enumValues: List<String> = emptyList(),
    val itemType: String? = null,
) {
    fun toSchema(): JsonObject = buildJsonObject {
        put("type", type)
        put("description", description)
        if (enumValues.isNotEmpty()) putJsonArray("enum") { enumValues.forEach { add(JsonPrimitive(it)) } }
        if (type == "array" && itemType != null) putJsonObject("items") { put("type", itemType) }
    }
}

/** Result returned by a host-provided [HostTool] execution. */
data class HostToolResult(
    val content: JsonObject,
    val images: List<ByteArray> = emptyList(),
)

/**
 * Native Android tool provided by the host app module and registered via [com.wangzan101.mika.core.assembly.toolDispatcher].
 */
interface HostTool {
    val name: String
    val label: String
    val description: String
    val props: Map<String, HostToolProp>
    val required: List<String> get() = emptyList()
    val risk: Risk get() = Risk.Write
    val available: Boolean get() = true

    suspend fun execute(args: JsonObject, visionEnabled: Boolean): HostToolResult
}

internal class HostToolAdapter(private val host: HostTool) : AgentTool {
    override val def: ToolDef = ToolDef(
        host.name,
        host.description,
        host.props.mapValues { (_, p) -> p.toSchema() },
        host.required,
    )
    override val label: String get() = host.label
    override val verb = Verb.PluginScript
    override val risk: Risk get() = host.risk
    override val offScreen: Boolean get() = true

    override fun available(ctx: ToolContext): Boolean = host.available

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val result = host.execute(a.o, ctx.config.visionEnabled)
        return ToolExecution(result.content, images = result.images)
    }
}

internal class HostToolsCapability(
    private val tools: List<HostTool>,
    private val promptNote: String = "",
) : Capability {
    override val id = "deepsh_studio"
    override fun status() = CapabilityStatus.Available
    override fun tools(): List<AgentTool> = tools.map(::HostToolAdapter)
    override fun sections(env: PromptEnv): List<String> =
        if (promptNote.isBlank() || tools.none { it.name in env.offered }) emptyList() else listOf(promptNote)
}
