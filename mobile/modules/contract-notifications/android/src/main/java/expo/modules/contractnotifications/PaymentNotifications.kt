package expo.modules.contractnotifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.util.UUID

object PaymentNotifications {
  private const val SUGGESTIONS = "contract_suggestions_v1"
  private const val TEST_PAYMENTS = "contract_test_payments_v1"
  private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

  private fun ensureChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    manager(context).createNotificationChannel(NotificationChannel(SUGGESTIONS, "정기 결제 등록 제안", NotificationManager.IMPORTANCE_HIGH).apply {
      description = "반복 결제가 감지됐을 때 구독 등록을 제안해요."
      enableVibration(true)
    })
    // Only genuine proposals should appear as this app's notifications.
    if (manager(context).getNotificationChannel(TEST_PAYMENTS) != null)
      manager(context).deleteNotificationChannel(TEST_PAYMENTS)
  }

  private fun allowed(context: Context): Boolean = manager(context).areNotificationsEnabled() &&
    (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

  fun status(context: Context): Map<String, Boolean> {
    ensureChannels(context)
    fun high(channel: String): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
      (manager(context).getNotificationChannel(channel)?.importance ?: 0) >= NotificationManager.IMPORTANCE_HIGH
    return mapOf("notificationPermissionGranted" to allowed(context),
      "suggestionChannelHighImportance" to high(SUGGESTIONS))
  }

  fun openSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
      Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }

  fun clear(context: Context) {
    for (item in manager(context).activeNotifications) {
      val ours = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
        item.notification.channelId in setOf(SUGGESTIONS, TEST_PAYMENTS)
      else item.tag?.startsWith("contract-") == true
      if (ours) manager(context).cancel(item.tag, item.id)
    }
  }

  fun showSuggestion(context: Context, owner: String, suggestionId: String, merchant: String): Boolean {
    val id = try { UUID.fromString(suggestionId).toString() } catch (_: IllegalArgumentException) { return false }
    return PaymentCaptureStore.forOwner(context, owner) {
      post(context, SUGGESTIONS, "contract-suggestion-$id", "정기 결제 등록 제안",
        "${merchant.take(200)}의 반복 결제가 발견됐어요. 구독으로 등록하시겠어요?",
        "contractmanager://notifications")
    }
  }

  private fun post(context: Context, channel: String, tag: String, title: String, text: String, link: String): Boolean {
    ensureChannels(context)
    if (!allowed(context)) return false
    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(context, channel) else Notification.Builder(context)
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(context.packageName)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val pending = PendingIntent.getActivity(context, tag.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    builder.setContentIntent(pending)
    val notification = builder.setSmallIcon(R.drawable.ic_contract_notification)
      .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
      .setAutoCancel(true).setOnlyAlertOnce(true)
      .setCategory(Notification.CATEGORY_RECOMMENDATION).setVisibility(Notification.VISIBILITY_PRIVATE)
      .setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL).build()
    return try { manager(context).notify(tag, 1, notification); true } catch (_: SecurityException) { false }
  }
}
