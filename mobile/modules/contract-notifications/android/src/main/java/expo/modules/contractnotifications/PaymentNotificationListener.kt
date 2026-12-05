package expo.modules.contractnotifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import java.util.UUID

class PaymentNotificationListener : NotificationListenerService() {
  override fun onListenerConnected() {
    super.onListenerConnected()
    PaymentBackground.schedule(this)
  }

  override fun onNotificationPosted(sbn: StatusBarNotification) {
    try {
      // Our own banners must never be captured as incoming payments.
      if (sbn.packageName == packageName) return
      val state = PaymentCaptureStore.state(this)
      val sources = state.optJSONArray("sources") ?: return
      if (!state.optBoolean("enabled") ||
        (0 until sources.length()).none { sources.getString(it) == sbn.packageName } ||
        (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
      val extras = sbn.notification.extras
      val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
      val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
        ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
      // The title is often a bank name, so prefer a complete, parseable body.
      val payment = PaymentParser.parse(body, sbn.postTime)
        ?: PaymentParser.parse("$title\n$body", sbn.postTime) ?: return
      val eventId = UUID.nameUUIDFromBytes("${sbn.packageName}|${sbn.key}|${sbn.postTime}".toByteArray(Charsets.UTF_8)).toString()
      if (PaymentCaptureStore.append(this, sbn.packageName, eventId, payment, sbn.postTime)) {
        PaymentBackground.schedule(this)
        PaymentCaptureStore.onPayment?.invoke()
      }
    } catch (_: Exception) {
      Log.w("PaymentCapture", "결제 알림을 기기에 보관하지 못했습니다.")
    }
  }
}
