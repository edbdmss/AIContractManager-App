package expo.modules.contractnotifications

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** App-private, excluded from Android backup. Stores parsed fields, never notification text. */
object PaymentCaptureStore {
  @Volatile var onPayment: (() -> Unit)? = null
  private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "payment-capture.json"))
  private fun read(context: Context): JSONObject {
    val storage = file(context)
    return if (storage.baseFile.exists()) JSONObject(String(storage.readFully(), Charsets.UTF_8)) else JSONObject()
  }
  private fun write(context: Context, data: JSONObject) {
    val storage = file(context)
    val stream = storage.startWrite()
    try { stream.write(data.toString().toByteArray(Charsets.UTF_8)); storage.finishWrite(stream) }
    catch (error: Exception) { storage.failWrite(stream); throw error }
  }
  private fun strings(array: JSONArray): List<String> = (0 until array.length()).map { array.getString(it) }

  @Synchronized fun setOwner(context: Context, owner: String?) {
    val data = read(context)
    if (data.optString("owner") == (owner ?: "")) return
    PaymentBackground.cancel(context)
    PaymentBackgroundSession.clear(context)
    PaymentNotifications.clear(context)
    write(context, JSONObject().put("owner", owner ?: "").put("enabled", false))
  }

  @Synchronized fun forOwner(context: Context, owner: String, action: () -> Boolean): Boolean {
    if (owner.isEmpty() || read(context).optString("owner") != owner) return false
    return action()
  }

  @Synchronized fun configure(context: Context, owner: String, enabled: Boolean, sources: List<String>) {
    val data = read(context)
    check(data.optString("owner") == owner && owner.isNotEmpty()) { "로그인 상태를 다시 확인해 주세요." }
    require(!enabled || sources.isNotEmpty()) { "알림을 읽을 카드·결제 앱을 먼저 선택해 주세요." }
    data.put("enabled", enabled).put("sources", JSONArray(sources.distinct()))
    val queue = data.optJSONArray("pending") ?: JSONArray()
    val remaining = JSONArray()
    if (enabled) for (i in 0 until queue.length()) {
      val item = queue.getJSONObject(i)
      if (item.getString("sourcePackage") in sources) remaining.put(item)
    }
    data.put("pending", remaining)
    if (!enabled) {
      data.put("proposals", JSONArray()).put("backgroundError", "")
      PaymentBackground.cancel(context)
      PaymentBackgroundSession.clear(context)
    }
    write(context, data)
  }

  @Synchronized fun state(context: Context): JSONObject = read(context)

  @Synchronized fun pending(context: Context, owner: String): List<Map<String, Any>> {
    val data = read(context)
    if (data.optString("owner") != owner) return emptyList()
    val queue = data.optJSONArray("pending") ?: JSONArray()
    return (0 until queue.length()).map { index ->
      val item = queue.getJSONObject(index)
      mapOf("eventId" to item.getString("eventId"), "merchantName" to item.getString("merchantName"),
        "amount" to item.getLong("amount"), "paidDate" to item.getString("paidDate"),
        "sourcePackage" to item.getString("sourcePackage"), "parserVersion" to "android-v1")
    }
  }

  @Synchronized fun append(context: Context, source: String, eventId: String, payment: ParsedPayment, receivedAt: Long = System.currentTimeMillis()): Boolean {
    val data = read(context)
    if (!data.optBoolean("enabled") || data.optString("owner").isEmpty() ||
      source !in strings(data.optJSONArray("sources") ?: JSONArray())) return false
    val seen = strings(data.optJSONArray("seen") ?: JSONArray())
    val queue = data.optJSONArray("pending") ?: JSONArray()
    if (eventId in seen || (0 until queue.length()).any { queue.getJSONObject(it).getString("eventId") == eventId }) return false
    // Keep existing events rather than silently dropping an older unsent payment.
    check(queue.length() < 500) { "미전송 결제가 많아요. 앱을 열어 전송해 주세요." }
    queue.put(JSONObject().put("eventId", eventId).put("merchantName", payment.merchantName)
      .put("amount", payment.amount).put("paidDate", payment.paidDate).put("sourcePackage", source)
      .put("receivedAt", receivedAt))
    data.put("pending", queue)
    write(context, data)
    return true
  }

  @Synchronized fun backgroundError(context: Context, owner: String, message: String) {
    val data = read(context)
    if (data.optString("owner") != owner) return
    data.put("backgroundError", message)
    write(context, data)
  }

  @Synchronized fun proposals(context: Context, owner: String): List<JSONObject> {
    val data = read(context)
    if (data.optString("owner") != owner || !data.optBoolean("enabled")) return emptyList()
    val list = data.optJSONArray("proposals") ?: JSONArray()
    return (0 until list.length()).map { list.getJSONObject(it) }
  }

  @Synchronized fun finishProposal(context: Context, owner: String, id: String) {
    val data = read(context)
    if (data.optString("owner") != owner) return
    data.put("proposals", JSONArray(proposals(context, owner).filter { it.getString("id") != id }))
    write(context, data)
  }

  @Synchronized fun acknowledge(context: Context, owner: String, eventId: String) {
    complete(context, owner, eventId, null, "")
  }

  @Synchronized fun complete(context: Context, owner: String, eventId: String, suggestionId: String?, merchant: String) {
    val data = read(context)
    if (data.optString("owner") != owner || !data.optBoolean("enabled")) return
    val queue = data.optJSONArray("pending") ?: JSONArray()
    val index = (0 until queue.length()).firstOrNull { queue.getJSONObject(it).getString("eventId") == eventId } ?: return
    // Anchor the banner to the notification receipt, not the HTTP response.
    val receivedAt = queue.getJSONObject(index).optLong("receivedAt", System.currentTimeMillis())
    val remaining = JSONArray()
    for (i in 0 until queue.length()) if (queue.getJSONObject(i).getString("eventId") != eventId) remaining.put(queue.getJSONObject(i))
    val seen = (strings(data.optJSONArray("seen") ?: JSONArray()) + eventId).distinct().takeLast(1000)
    data.put("pending", remaining).put("seen", JSONArray(seen))
    if (suggestionId != null) {
      java.util.UUID.fromString(suggestionId)
      val proposals = data.optJSONArray("proposals") ?: JSONArray()
      if ((0 until proposals.length()).none { proposals.getJSONObject(it).getString("id") == suggestionId })
        proposals.put(JSONObject().put("id", suggestionId).put("merchantName", merchant)
          .put("dueAt", receivedAt + 15000))
      data.put("proposals", proposals)
    }
    write(context, data)
  }
}
