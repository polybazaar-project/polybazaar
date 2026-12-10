// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import com.android.polybazaar.booking.model.EscrowConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Where a sent transaction is, as its receipt says. */
enum class ReceiptStatus {
  /** No receipt yet: not mined. */
  PENDING,

  /** Mined and applied. */
  SUCCEEDED,

  /** Mined, but reverted: it changed nothing onchain. */
  REVERTED,
}

/** Reads the receipts of transactions the user's wallet sent. */
fun interface TransactionReceipts {
  /** Where the transaction [hash] is, or a failure when the chain can't be read (offline). */
  suspend fun status(hash: String): Result<ReceiptStatus>
}

/**
 * Reads receipts from Arc testnet's public RPC with `eth_getTransactionReceipt` (#559). The app has
 * no HTTP library, and this is a single JSON-RPC call, so it uses `HttpURLConnection` and
 * `org.json`, both part of Android.
 *
 * @param post sends a JSON body to [rpcUrl] and returns the response's body; replaced in tests.
 * @param io where the blocking call runs.
 */
class ArcTransactionReceipts(
    private val rpcUrl: String = EscrowConfig.ARC_RPC_URL,
    private val post: (url: String, body: String) -> String = ::postJson,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : TransactionReceipts {

  override suspend fun status(hash: String): Result<ReceiptStatus> =
      withContext(io) {
        try {
          val request =
              JSONObject()
                  .put("jsonrpc", "2.0")
                  .put("id", 1)
                  .put("method", "eth_getTransactionReceipt")
                  .put("params", JSONArray().put(hash))
          Result.success(statusOf(JSONObject(post(rpcUrl, request.toString()))))
        } catch (e: Exception) {
          if (e is CancellationException) throw e
          Result.failure(e)
        }
      }

  internal companion object {
    private const val TIMEOUT_MS = 10_000

    /**
     * The status in a JSON-RPC answer: a null `result` means no receipt yet, and its `status` is
     * "0x1" when applied, "0x0" when reverted.
     *
     * @throws IOException when the node answered with an error.
     */
    fun statusOf(answer: JSONObject): ReceiptStatus {
      answer.optJSONObject("error")?.let { throw IOException(it.optString("message")) }
      val receipt = answer.optJSONObject("result") ?: return ReceiptStatus.PENDING
      return if (receipt.optString("status") == "0x1") ReceiptStatus.SUCCEEDED
      else ReceiptStatus.REVERTED
    }

    /** POSTs [body] as JSON to [url]; throws an IOException on anything but HTTP 200. */
    fun postJson(url: String, body: String): String {
      val connection = URL(url).openConnection() as HttpURLConnection
      try {
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { it.write(body.toByteArray()) }
        if (connection.responseCode != HttpURLConnection.HTTP_OK) {
          throw IOException("RPC answered HTTP ${connection.responseCode}")
        }
        return connection.inputStream.bufferedReader().use { it.readText() }
      } finally {
        connection.disconnect()
      }
    }
  }
}
