package dev.silkagent.app.feature.platform

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 远程遥控 Bridge 协议：手机 <-> 用户自有 Bridge 的 WebSocket JSON 消息
 * 编解码（纯逻辑，可单测）。不内置任何服务器地址与配对码。
 *
 * 整合点：
 * 1. 地址与配对码由用户在设置里自填（整合者接 DataStore，配对码建议
 *    加密存储）；连接实现见同包 RemoteBridgeWsClient.kt。
 * 2. Bridge 端（用户电脑上）按本协议实现：收到 hello 校验 pairingCode，
 *    回 hello_ack；收到 task_dispatch 在电脑上跑任务并以 task_event /
 *    status_report 回报；需要审批时发 approval_request，手机以
 *    approval_response 回传。
 * 3. 与 core/codex 的 BridgeEndpoint / BridgeConnectionState 可并存：
 *    整合者二选一收敛，本协议不依赖那套骨架模型。
 *
 * 线格式：单条 JSON 对象，字段 type / id / ts + 各类型负载字段平铺。
 */
enum class RemoteMessageType(val wire: String) {
    HELLO("hello"),
    HELLO_ACK("hello_ack"),
    TASK_DISPATCH("task_dispatch"),
    TASK_EVENT("task_event"),
    APPROVAL_REQUEST("approval_request"),
    APPROVAL_RESPONSE("approval_response"),
    STATUS_REPORT("status_report"),
    PING("ping"),
    PONG("pong"),
    ERROR("error"),
    ;

    companion object {
        fun fromWire(wire: String): RemoteMessageType? =
            entries.firstOrNull { it.wire == wire }
    }
}

data class RemoteMessage(
    val type: RemoteMessageType,
    /** 消息 id（发送方生成，用于请求/响应对应）。 */
    val id: String,
    val timestampMillis: Long = 0L,
    val taskId: String? = null,
    val approvalId: String? = null,
    /** hello 用：用户自填配对码。绝不写日志。 */
    val pairingCode: String? = null,
    val deviceName: String? = null,
    /** task_dispatch 的任务内容 / task_event 的文本增量。 */
    val prompt: String? = null,
    val title: String? = null,
    /** approval_response：true 批准 / false 拒绝。 */
    val approved: Boolean? = null,
    /** status_report / task_event 的状态名（如 running/succeeded/failed）。 */
    val status: String? = null,
    val detail: String? = null,
)

object RemoteBridgeProtocol {

    const val PROTOCOL_VERSION: Int = 1

    fun encode(message: RemoteMessage): String {
        val obj = buildJsonObject {
            put("type", message.type.wire)
            put("id", message.id)
            put("v", PROTOCOL_VERSION)
            if (message.timestampMillis > 0) put("ts", message.timestampMillis)
            message.taskId?.let { put("taskId", it) }
            message.approvalId?.let { put("approvalId", it) }
            message.pairingCode?.let { put("pairingCode", it) }
            message.deviceName?.let { put("deviceName", it) }
            message.prompt?.let { put("prompt", it) }
            message.title?.let { put("title", it) }
            message.approved?.let { put("approved", it) }
            message.status?.let { put("status", it) }
            message.detail?.let { put("detail", it) }
        }
        return obj.toString()
    }

    /** 解码；JSON 非法、type 未知或缺 id 返回 null（调用方忽略该帧）。 */
    fun decode(text: String): RemoteMessage? {
        val obj: JsonObject = try {
            Json.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            return null
        }
        val type = obj.string("type")?.let { RemoteMessageType.fromWire(it) } ?: return null
        val id = obj.string("id")?.takeIf { it.isNotBlank() } ?: return null
        return RemoteMessage(
            type = type,
            id = id,
            timestampMillis = obj.string("ts")?.toLongOrNull() ?: 0L,
            taskId = obj.string("taskId"),
            approvalId = obj.string("approvalId"),
            pairingCode = obj.string("pairingCode"),
            deviceName = obj.string("deviceName"),
            prompt = obj.string("prompt"),
            title = obj.string("title"),
            approved = obj["approved"]?.jsonPrimitive?.booleanOrNull,
            status = obj.string("status"),
            detail = obj.string("detail"),
        )
    }

    private fun JsonObject.string(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull

    // ---- 常用消息构造（id 由调用方生成，如 UUID） ----

    fun hello(id: String, pairingCode: String, deviceName: String, nowMillis: Long) =
        RemoteMessage(
            type = RemoteMessageType.HELLO,
            id = id,
            timestampMillis = nowMillis,
            pairingCode = pairingCode,
            deviceName = deviceName,
        )

    fun taskDispatch(id: String, taskId: String, title: String, prompt: String, nowMillis: Long) =
        RemoteMessage(
            type = RemoteMessageType.TASK_DISPATCH,
            id = id,
            timestampMillis = nowMillis,
            taskId = taskId,
            title = title,
            prompt = prompt,
        )

    fun approvalResponse(
        id: String,
        taskId: String,
        approvalId: String,
        approved: Boolean,
        nowMillis: Long,
    ) = RemoteMessage(
        type = RemoteMessageType.APPROVAL_RESPONSE,
        id = id,
        timestampMillis = nowMillis,
        taskId = taskId,
        approvalId = approvalId,
        approved = approved,
    )

    fun statusReport(
        id: String,
        taskId: String,
        status: String,
        detail: String?,
        nowMillis: Long,
    ) = RemoteMessage(
        type = RemoteMessageType.STATUS_REPORT,
        id = id,
        timestampMillis = nowMillis,
        taskId = taskId,
        status = status,
        detail = detail,
    )

    fun ping(id: String, nowMillis: Long) = RemoteMessage(
        type = RemoteMessageType.PING,
        id = id,
        timestampMillis = nowMillis,
    )
}
