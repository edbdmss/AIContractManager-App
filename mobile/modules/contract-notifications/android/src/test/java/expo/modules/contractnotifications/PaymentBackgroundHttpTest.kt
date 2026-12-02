package expo.modules.contractnotifications

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class PaymentBackgroundHttpTest {
  private fun respond(status: Int, body: String, headers: String = "", action: (String, () -> String) -> Unit) {
    val server = ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
    val executor = Executors.newSingleThreadExecutor()
    val request = executor.submit<String> {
      server.accept().use { socket ->
        socket.soTimeout = 5000
        val reader = socket.getInputStream().bufferedReader()
        val lines = mutableListOf<String>()
        while (true) { val line = reader.readLine() ?: break; if (line.isEmpty()) break; lines.add(line) }
        val length = lines.firstOrNull { it.startsWith("Content-Length:", true) }?.substringAfter(':')?.trim()?.toInt() ?: 0
        val chars = CharArray(length)
        var offset = 0
        while (offset < length) { val read = reader.read(chars, offset, length - offset); if (read < 0) break; offset += read }
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val prefix = "HTTP/1.1 $status Test\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n$headers\r\n"
        socket.getOutputStream().apply { write(prefix.toByteArray()); write(bytes); flush() }
        lines.joinToString("\n") + "\n\n" + String(chars)
      }
    }
    try { action("http://127.0.0.1:${server.localPort}") { request.get(5, TimeUnit.SECONDS) } }
    finally { server.close(); executor.shutdownNow() }
  }

  @Test fun sendsAuthenticatedJsonAndReadsTheSuggestionResponse() {
    respond(200, "{\"suggestionId\":\"new-proposal\",\"duplicate\":false}") { url, request ->
      val result = PaymentBackgroundHttp.send(url, "/payment-detections", "test-access",
        JSONObject().put("eventId", "stable-id").put("amount", 5390))
      val captured = request()
      assertTrue(captured.startsWith("POST /payment-detections "))
      assertTrue(captured.contains("Authorization: Bearer test-access", true))
      assertEquals("stable-id", JSONObject(captured.substringAfter("\n\n")).getString("eventId"))
      assertEquals("new-proposal", result.getString("suggestionId"))
    }
  }

  @Test fun rejectsRedirectsInsteadOfSendingTheAuthorizationHeaderToAnotherHost() {
    respond(302, "", "Location: http://127.0.0.1:1/never-follow\r\n") { url, _ ->
      try {
        PaymentBackgroundHttp.send(url, "/redirect", "secret-test-token")
        fail("redirect must be rejected")
      } catch (failure: PaymentHttpException) { assertEquals(302, failure.status) }
    }
  }

  @Test fun reportsExpiredCredentialsWithoutExposingTheServersResponseBody() {
    respond(401, "private-debug-data") { url, _ ->
      try {
        PaymentBackgroundHttp.send(url, "/private", "old-token")
        fail("401 must be reported")
      } catch (failure: PaymentHttpException) {
        assertEquals(401, failure.status)
        assertFalse(failure.message.orEmpty().contains("private-debug-data"))
      }
    }
  }
}
