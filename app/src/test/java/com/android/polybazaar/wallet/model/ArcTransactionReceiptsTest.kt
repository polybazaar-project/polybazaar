// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.booking.model.EscrowConfig
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetSocketAddress
import java.net.UnknownHostException
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

// Robolectric for org.json, which is a stub in plain JVM unit tests.
@RunWith(AndroidJUnit4::class)
class ArcTransactionReceiptsTest {

  private val requests = mutableListOf<Pair<String, String>>()

  private fun receiptsAnswering(answer: String) =
      ArcTransactionReceipts(
          post = { url, body ->
            requests += url to body
            answer
          }
      )

  @Test
  fun asksArcsRpcForTheReceiptOfTheHash() = runTest {
    receiptsAnswering("""{"jsonrpc":"2.0","id":1,"result":null}""").status("0xabc")

    val (url, body) = requests.single()
    assertEquals(EscrowConfig.ARC_RPC_URL, url)
    val request = JSONObject(body)
    assertEquals("eth_getTransactionReceipt", request.getString("method"))
    assertEquals("0xabc", request.getJSONArray("params").getString(0))
  }

  @Test
  fun noReceiptYet_isPending() = runTest {
    val status = receiptsAnswering("""{"jsonrpc":"2.0","id":1,"result":null}""").status("0xabc")

    assertEquals(ReceiptStatus.PENDING, status.getOrThrow())
  }

  @Test
  fun aReceiptWithStatusOne_succeeded_andZero_reverted() = runTest {
    val mined = """{"jsonrpc":"2.0","id":1,"result":{"status":"0x1"}}"""
    val reverted = """{"jsonrpc":"2.0","id":1,"result":{"status":"0x0"}}"""

    assertEquals(ReceiptStatus.SUCCEEDED, receiptsAnswering(mined).status("0xabc").getOrThrow())
    assertEquals(ReceiptStatus.REVERTED, receiptsAnswering(reverted).status("0xabc").getOrThrow())
  }

  @Test
  fun anRpcError_isAFailure() = runTest {
    val answer = """{"jsonrpc":"2.0","id":1,"error":{"code":-32000,"message":"bad hash"}}"""

    val failure = receiptsAnswering(answer).status("0xabc").exceptionOrNull()

    assertTrue(failure is IOException)
    assertEquals("bad hash", failure?.message)
  }

  @Test
  fun offlineOrAnUnreadableAnswer_isAFailure_notACrash() = runTest {
    val offline = ArcTransactionReceipts(post = { _, _ -> throw UnknownHostException("offline") })

    assertTrue(offline.status("0xabc").exceptionOrNull() is UnknownHostException)
    assertTrue(receiptsAnswering("<html>busy</html>").status("0xabc").isFailure)
  }

  /**
   * A local HTTP server answering [code] and [answer] to any POST, recording the request in
   * [received]; [block] gets its URL. Stopped afterwards.
   */
  private fun withServer(
      code: Int,
      answer: String,
      received: MutableList<Pair<String?, String>> = mutableListOf(),
      block: (String) -> Unit,
  ) {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { exchange ->
      received +=
          exchange.requestHeaders.getFirst("Content-Type") to
              exchange.requestBody.bufferedReader().readText()
      val bytes = answer.toByteArray()
      exchange.sendResponseHeaders(code, bytes.size.toLong())
      exchange.responseBody.use { it.write(bytes) }
    }
    server.start()
    try {
      block("http://127.0.0.1:${server.address.port}/")
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun postJson_sendsTheBodyAsJson_andReturnsTheAnswer() {
    val received = mutableListOf<Pair<String?, String>>()
    withServer(200, """{"result":null}""", received) { url ->
      assertEquals("""{"result":null}""", ArcTransactionReceipts.postJson(url, """{"id":1}"""))
    }
    assertEquals(listOf("application/json" to """{"id":1}"""), received)
  }

  @Test
  fun postJson_anHttpError_throws() {
    withServer(503, "busy") { url ->
      assertThrows(IOException::class.java) { ArcTransactionReceipts.postJson(url, "{}") }
    }
  }
}
