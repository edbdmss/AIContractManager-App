package expo.modules.contractnotifications

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Settings
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

class ContractNotificationsModule : Module() {
  private val context get() = requireNotNull(appContext.reactContext)
  private val observer: () -> Unit = { sendEvent("onPaymentDetected", emptyMap<String, Any>()) }

  private fun granted(): Boolean = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
    ?.split(":")?.mapNotNull { ComponentName.unflattenFromString(it) }
    ?.contains(ComponentName(context, PaymentNotificationListener::class.java)) == true

  private fun sourceApps(): List<Map<String, String>> {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val manager = context.packageManager
    val apps = manager.queryIntentActivities(intent, 0).map {
      mapOf("packageName" to it.activityInfo.packageName, "label" to it.loadLabel(manager).toString())
    }.filter { it["packageName"] != context.packageName }.distinctBy { it["packageName"] }
      .sortedBy { it["label"] }
    return if ((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0)
      listOf(mapOf("packageName" to "com.android.shell", "label" to "테스트 알림 (개발용)")) + apps else apps
  }

  override fun definition() = ModuleDefinition {
    Name("ContractNotifications")
    Events("onPaymentDetected")
    OnCreate { PaymentCaptureStore.onPayment = observer }
    OnDestroy { if (PaymentCaptureStore.onPayment === observer) PaymentCaptureStore.onPayment = null }
    AsyncFunction("setOwner") { owner: String? -> PaymentCaptureStore.setOwner(context, owner) }
    AsyncFunction("getStatus") {
      val data = PaymentCaptureStore.state(context)
      val sources = data.optJSONArray("sources")
      mapOf("permissionGranted" to granted(), "enabled" to data.optBoolean("enabled"),
        "sources" to if (sources == null) emptyList<String>() else (0 until sources.length()).map { sources.getString(it) },
        "pendingCount" to (data.optJSONArray("pending")?.length() ?: 0),
        "backgroundConfigured" to PaymentBackground.configured(context, data.optString("owner")),
        "backgroundError" to data.optString("backgroundError")) + PaymentNotifications.status(context)
    }
    AsyncFunction("getSourceApps") { sourceApps() }
    AsyncFunction("configure") { owner: String, enabled: Boolean, sources: List<String> ->
      val available = sourceApps().mapNotNull { it["packageName"] }.toSet()
      require(!enabled || sources.all { it in available }) { "선택한 결제 앱을 기기에서 찾을 수 없어요." }
      PaymentCaptureStore.configure(context, owner, enabled, sources.filter { it in available })
    }
    AsyncFunction("openSettings") {
      context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    AsyncFunction("openNotificationSettings") { PaymentNotifications.openSettings(context) }
    AsyncFunction("showSuggestionNotification") { owner: String, suggestionId: String, merchantName: String ->
      PaymentNotifications.showSuggestion(context, owner, suggestionId, merchantName)
    }
    AsyncFunction("configureBackground") { owner: String, apiUrl: String, tokensJson: String ->
      PaymentBackgroundSession.install(context, owner, apiUrl, org.json.JSONObject(tokensJson))
      PaymentBackground.schedule(context)
    }
    AsyncFunction("syncBackground") { PaymentBackground.schedule(context) }
    AsyncFunction("getPending") { owner: String -> PaymentCaptureStore.pending(context, owner) }
    AsyncFunction("acknowledge") { owner: String, eventId: String -> PaymentCaptureStore.acknowledge(context, owner, eventId) }
  }
}
