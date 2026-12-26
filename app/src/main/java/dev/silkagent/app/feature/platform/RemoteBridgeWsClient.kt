package dev.silkagent.app.feature.platform

import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * 远程遥控客户端：OkHttp WebSocket 连用户自填的 Bridge 地址。
 *
 * 整合点：
 * 1. 设置页让用户填 Bridge 地址（ws:// 或 wss://）与配对码，存
 *    DataStore（配对码建议加密）；本类不内置任何地址/Key。
 * 2. 远程页签构造本类，[connect] 后收到 HELLO_ACK 才算配对成功；
 *    TASK_EVENT / APPROVAL_REQUEST / STATUS_REPORT 经 [Listener]
 *    回到 UI（回调在 OkHttp 线程，整合者切主线程更新 Compose 状态）。
 * 3. 明文 ws:// 只适合局域网/Tailscale；公网务必 wss://。现有
 *    network_security_config 若禁明文，整合者需按需放行用户自填地址，
 *    本文件不改配置。
 * 4. 断线不自动重连（避免后台耗电与重复下发）；UI 提供重连按钮，
 *    或整合者在 onDisconnected 里做退避重连。
 */
enum class RemoteBridgeState {
    DISCONNECTED,
    CONNECTING,
    PAIRING,
    CONNECTED,
    ERROR,
}

class RemoteBridgeWsClient(
    private val listener: Listener,
    private val httpClient: OkHttpClient = defaultClient(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    interface Listener {
        fun onStateChanged(state: RemoteBridgeState, detail: String? = null)
        fun onMessage(message: RemoteMessage)
    }

    @Volatile
    var state: RemoteBridgeState = RemoteBridgeState.DISCONNECTED
        private set

    private var webSocket: WebSocket? = null

    /**
     * 连接用户自填的 [url] 并发送 hello 配对。[pairingCode] 只进
     * hello 帧，不落日志。地址非法直接走 ERROR 回调返回 false。
     */
    fun connect(url: String, pairingCode: String, deviceName: String): Boolean {
        if (!isValidBridgeUrl(url)) {
            setState(RemoteBridgeState.ERROR, "Bridge 地址必须是 ws:// 或 wss:// 开头")
            return false
        }
        disconnect()
        setState(RemoteBridgeState.CONNECTING)
        val request = Request.Builder().url(url).build()
        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                setState(RemoteBridgeState.PAIRING)
                send(
                    RemoteBridgeProtocol.hello(
                        id = newId(),
                        pairingCode = pairingCode,
                        deviceName = deviceName,
                        nowMillis = clock(),
                    ),
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = RemoteBridgeProtocol.decode(text) ?: return
                when (message.type) {
                    RemoteMessageType.HELLO_ACK ->
                        setState(RemoteBridgeState.CONNECTED)
                    RemoteMessageType.PING -> send(
                        RemoteMessage(
                            type = RemoteMessageType.PONG,
                            id = message.id,
                            timestampMillis = clock(),
                        ),
                    )
                    RemoteMessageType.ERROR ->
                        setState(RemoteBridgeState.ERROR, message.detail)
                    else -> listener.onMessage(message)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                setState(RemoteBridgeState.ERROR, t.message)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                setState(RemoteBridgeState.DISCONNECTED, reason.ifBlank { null })
            }
        })
        return true
    }

    /** 下发任务到 Bridge（电脑端执行）。未配对成功返回 false。 */
    fun dispatchTask(taskId: String, title: String, prompt: String): Boolean {
        if (state != RemoteBridgeState.CONNECTED) return false
        return send(
            RemoteBridgeProtocol.taskDispatch(
                id = newId(),
                taskId = taskId,
                title = title,
                prompt = prompt,
                nowMillis = clock(),
            ),
        )
    }

    /** 回传审批结果。 */
    fun respondApproval(taskId: String, approvalId: String, approved: Boolean): Boolean =
        send(
            RemoteBridgeProtocol.approvalResponse(
                id = newId(),
                taskId = taskId,
                approvalId = approvalId,
                approved = approved,
                nowMillis = clock(),
            ),
        )

    /** 上报本机任务状态（手机当执行端时用）。 */
    fun reportStatus(taskId: String, status: String, detail: String? = null): Boolean =
        send(
            RemoteBridgeProtocol.statusReport(
                id = newId(),
                taskId = taskId,
                status = status,
                detail = detail,
                nowMillis = clock(),
            ),
        )

    fun send(message: RemoteMessage): Boolean {
        val socket = webSocket ?: return false
        return socket.send(RemoteBridgeProtocol.encode(message))
    }

    fun disconnect() {
        webSocket?.close(NORMAL_CLOSURE, "client disconnect")
        webSocket = null
        if (state != RemoteBridgeState.DISCONNECTED) {
            setState(RemoteBridgeState.DISCONNECTED)
        }
    }

    private fun setState(next: RemoteBridgeState, detail: String? = null) {
        state = next
        listener.onStateChanged(next, detail)
    }

    private fun newId(): String = UUID.randomUUID().toString()

    companion object {
        private const val NORMAL_CLOSURE = 1000

        /** 纯逻辑：只接受 ws/wss 且带主机名的地址。 */
        fun isValidBridgeUrl(url: String): Boolean {
            val trimmed = url.trim()
            val schemeEnd = trimmed.indexOf("://")
            if (schemeEnd <= 0) return false
            val scheme = trimmed.substring(0, schemeEnd).lowercase()
            if (scheme != "ws" && scheme != "wss") return false
            val rest = trimmed.substring(schemeEnd + 3)
            val host = rest.substringBefore('/').substringBefore(':')
            return host.isNotBlank() && !host.contains(' ')
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS) // WebSocket 长连接不设读超时
            .pingInterval(30, TimeUnit.SECONDS)
            .build()
    }
}
