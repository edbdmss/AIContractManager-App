package expo.modules.contractnotifications

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.work.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.max

/** One uploader for both foreground and background. Work inputs contain identifiers only. */
object PaymentBackground {
  private const val TAG = "contract-payment-background"
  private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
  private fun work(context: Context) = WorkManager.getInstance(context)
  fun allowed(context: Context, owner: String, generation: String): Boolean {
    val state = PaymentCaptureStore.state(context)
    val listener = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
      ?.split(":")?.mapNotNull { ComponentName.unflattenFromString(it) }
      ?.contains(ComponentName(context, PaymentNotificationListener::class.java)) == true
    return state.optString("owner") == owner && state.optBoolean("enabled") && listener &&
      PaymentBackgroundSession.read(context)?.optString("generation") == generation
  }
  fun configured(context: Context, owner: String): Boolean = try {
    PaymentBackgroundSession.read(context)?.optString("owner") == owner && owner.isNotEmpty()
  } catch (_: Exception) {
    PaymentBackgroundSession.clear(context)
    false
  }

  fun cancel(context: Context) { work(context).cancelAllWorkByTag(TAG) }
  fun schedule(context: Context, upload: Boolean = true) {
    val session = PaymentBackgroundSession.read(context) ?: return
    val owner = session.getString("owner")
    val generation = session.getString("generation")
    if (!allowed(context, owner, generation)) return
    val input = Data.Builder().putString("owner", owner).putString("generation", generation).build()
    if (upload && PaymentCaptureStore.pending(context, owner).isNotEmpty()) {
      val builder = OneTimeWorkRequest.Builder(PaymentUploadWorker::class.java)
        .setInputData(input).addTag(TAG).setConstraints(network)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
      if (Build.VERSION.SDK_INT >= 31) builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
      work(context).enqueueUniqueWork("payment-upload-$generation", ExistingWorkPolicy.APPEND_OR_REPLACE, builder.build())
    }
    for (proposal in PaymentCaptureStore.proposals(context, owner)) {
      val id = proposal.getString("id")
      val data = Data.Builder().putString("owner", owner).putString("generation", generation).putString("suggestionId", id).build()
      val delay = max(0L, proposal.getLong("dueAt") - System.currentTimeMillis())
      val request = OneTimeWorkRequest.Builder(PaymentSuggestionWorker::class.java).setInputData(data)
        .setInitialDelay(delay, TimeUnit.MILLISECONDS).setConstraints(network).addTag(TAG)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
      work(context).enqueueUniqueWork("payment-suggestion-$generation-$id", ExistingWorkPolicy.KEEP, request)
    }
  }

  // The background session has its own refresh chain; it never rotates the foreground login.
  @Synchronized fun request(context: Context, owner: String, generation: String, path: String, body: JSONObject? = null): JSONObject {
    check(allowed(context, owner, generation)) { "결제 감지 연결이 변경됐어요." }
    var session = requireNotNull(PaymentBackgroundSession.read(context))
    try { return PaymentBackgroundHttp.send(session.getString("apiUrl"), path, session.getString("accessToken"), body) }
    catch (failure: PaymentHttpException) { if (failure.status != 401) throw failure }
    check(allowed(context, owner, generation)) { "결제 감지 연결이 변경됐어요." }
    val updated = try {
      PaymentBackgroundHttp.send(session.getString("apiUrl"), "/auth/refresh", null,
        JSONObject().put("refreshToken", session.getString("refreshToken")))
    } catch (failure: PaymentHttpException) {
      if (failure.status == 401 || failure.status == 403) {
        PaymentCaptureStore.forOwner(context, owner) {
          if (PaymentBackgroundSession.read(context)?.optString("generation") == generation) PaymentBackgroundSession.clear(context)
          true
        }
      }
      throw failure
    }
    if (!PaymentBackgroundSession.replace(context, generation, updated)) {
      PaymentBackgroundSession.revoke(context, session.getString("apiUrl"), updated.getString("refreshToken"))
      error("결제 감지 연결이 변경됐어요.")
    }
    check(allowed(context, owner, generation)) { "결제 감지 연결이 변경됐어요." }
    session = requireNotNull(PaymentBackgroundSession.read(context))
    return PaymentBackgroundHttp.send(session.getString("apiUrl"), path, session.getString("accessToken"), body)
  }
}

class PaymentUploadWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
  override fun doWork(): Result {
    val owner = inputData.getString("owner") ?: return Result.failure()
    val generation = inputData.getString("generation") ?: return Result.failure()
    try {
      if (!PaymentBackground.allowed(applicationContext, owner, generation)) return Result.success()
      for (payment in PaymentCaptureStore.pending(applicationContext, owner)) {
        if (isStopped || !PaymentBackground.allowed(applicationContext, owner, generation)) return Result.success()
        // The queue contains only parsed fields. Neither raw text nor card digits are uploaded.
        val result = PaymentBackground.request(applicationContext, owner, generation, "/payment-detections", JSONObject(payment))
        if (!PaymentBackground.allowed(applicationContext, owner, generation)) return Result.success()
        val suggestion = if (!result.optBoolean("duplicate") && !result.isNull("suggestionId")) result.optString("suggestionId").takeIf { it.isNotEmpty() } else null
        PaymentCaptureStore.complete(applicationContext, owner, payment.getValue("eventId").toString(),
          suggestion, payment.getValue("merchantName").toString())
        PaymentBackground.schedule(applicationContext, upload = false)
      }
      PaymentCaptureStore.backgroundError(applicationContext, owner, "")
      PaymentCaptureStore.onPayment?.invoke()
      return Result.success()
    } catch (failure: Exception) {
      if (!PaymentBackground.allowed(applicationContext, owner, generation)) {
        if (failure is PaymentHttpException) PaymentCaptureStore.backgroundError(applicationContext, owner, failure.message.orEmpty())
        return Result.success()
      }
      PaymentCaptureStore.backgroundError(applicationContext, owner,
        if (failure is PaymentHttpException) failure.message.orEmpty() else "백그라운드 전송을 기다리고 있어요. 네트워크 연결 후 다시 시도해요.")
      return if (failure is PaymentHttpException && failure.status in 400..499 && failure.status != 429) Result.failure() else Result.retry()
    }
  }
}

class PaymentSuggestionWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
  override fun doWork(): Result {
    val owner = inputData.getString("owner") ?: return Result.failure()
    val generation = inputData.getString("generation") ?: return Result.failure()
    val id = inputData.getString("suggestionId") ?: return Result.failure()
    try {
      if (!PaymentBackground.allowed(applicationContext, owner, generation)) return Result.success()
      val proposal = PaymentCaptureStore.proposals(applicationContext, owner).firstOrNull { it.getString("id") == id } ?: return Result.success()
      val preference = PaymentBackground.request(applicationContext, owner, generation, "/notifications/preferences")
      if (isStopped || !PaymentBackground.allowed(applicationContext, owner, generation)) return Result.success()
      if (preference.optBoolean("enabled")) PaymentNotifications.showSuggestion(applicationContext, owner, id, proposal.getString("merchantName"))
      PaymentCaptureStore.finishProposal(applicationContext, owner, id)
      return Result.success()
    } catch (failure: Exception) {
      return if (failure is PaymentHttpException && failure.status in 400..499 && failure.status != 429) Result.failure() else Result.retry()
    }
  }
}
