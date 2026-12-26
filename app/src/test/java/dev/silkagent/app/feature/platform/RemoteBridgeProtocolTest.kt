package dev.silkagent.app.feature.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteBridgeProtocolTest {

    @Test
    fun encodeDecodeRoundTrip() {
        val original = RemoteBridgeProtocol.taskDispatch(
            id = "m1",
            taskId = "task-1",
            title = "修 bug",
            prompt = "把登录页的空指针修了",
            nowMillis = 1_700_000_000_000L,
        )
        val decoded = RemoteBridgeProtocol.decode(RemoteBridgeProtocol.encode(original))
        assertEquals(original, decoded)
    }

    @Test
    fun approvalResponseRoundTrip() {
        val original = RemoteBridgeProtocol.approvalResponse(
            id = "m2",
            taskId = "task-1",
            approvalId = "ap-1",
            approved = true,
            nowMillis = 42L,
        )
        val decoded = RemoteBridgeProtocol.decode(RemoteBridgeProtocol.encode(original))
        assertEquals(true, decoded?.approved)
        assertEquals(RemoteMessageType.APPROVAL_RESPONSE, decoded?.type)
    }

    @Test
    fun helloCarriesPairingCode() {
        val encoded = RemoteBridgeProtocol.encode(
            RemoteBridgeProtocol.hello("m3", "123456", "老大平板", 7L),
        )
        val decoded = RemoteBridgeProtocol.decode(encoded)
        assertEquals("123456", decoded?.pairingCode)
        assertEquals(RemoteMessageType.HELLO, decoded?.type)
    }

    @Test
    fun decodeRejectsGarbage() {
        assertNull(RemoteBridgeProtocol.decode("not json"))
        assertNull(RemoteBridgeProtocol.decode("{}"))
        assertNull(RemoteBridgeProtocol.decode("""{"type":"unknown_type","id":"x"}"""))
        assertNull(RemoteBridgeProtocol.decode("""{"type":"ping"}"""))
        assertNull(RemoteBridgeProtocol.decode("""{"type":"ping","id":""}"""))
    }

    @Test
    fun bridgeUrlValidation() {
        assertTrue(RemoteBridgeWsClient.isValidBridgeUrl("ws://192.168.1.10:8765"))
        assertTrue(RemoteBridgeWsClient.isValidBridgeUrl("wss://bridge.example.com/ws"))
        assertFalse(RemoteBridgeWsClient.isValidBridgeUrl("http://example.com"))
        assertFalse(RemoteBridgeWsClient.isValidBridgeUrl("ws://"))
        assertFalse(RemoteBridgeWsClient.isValidBridgeUrl(""))
        assertFalse(RemoteBridgeWsClient.isValidBridgeUrl("example.com:8765"))
    }
}
