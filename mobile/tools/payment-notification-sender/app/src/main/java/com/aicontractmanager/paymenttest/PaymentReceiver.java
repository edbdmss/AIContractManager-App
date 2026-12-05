package com.aicontractmanager.paymenttest;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

public class PaymentReceiver extends BroadcastReceiver {
    static final String CHANNEL = "demo_card_payments_v1";
    private static final String GROUP = "demo_card_payments";
    static void createChannel(Context context) {
        NotificationChannel channel = new NotificationChannel(CHANNEL, "카드 결제", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("실제 결제 없이 알림 수집과 반복 결제 감지를 테스트합니다.");
        channel.enableVibration(true);
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }
    @Override public void onReceive(Context context, Intent intent) {
        if (!"com.aicontractmanager.paymenttest.POST_PAYMENT".equals(intent.getAction())) return;
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            setResultCode(1);
            setResultData("알림 테스트 앱에서 알림 표시 권한을 허용해 주세요.");
            return;
        }
        String merchant = intent.getStringExtra("merchant");
        String date = intent.getStringExtra("paid_date");
        if (merchant == null || merchant.trim().isEmpty() || merchant.length() > 80 || merchant.contains("/") || merchant.contains("\n") || date == null || !date.matches("\\d{4}-\\d{2}-\\d{2}")) {
            setResultCode(2);
            setResultData("merchant와 paid_date(YYYY-MM-DD)가 필요합니다.");
            return;
        }
        createChannel(context);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (intent.getBooleanExtra("reset", false)) manager.cancelAll();
        // Explicit grouping keeps Android's auto-grouping from silencing the second child.
        Notification summary = new Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_payment)
            .setContentTitle("카드 결제")
            .setContentText(merchant.trim() + " · 7,590원")
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build();
        manager.notify("payment-summary", 0, summary);
        String text = "승인 7,590원 / " + merchant.trim() + " / 카드(1202) / " + date + " 13:31";
        Notification notification = new Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_payment)
            .setContentTitle("카드 결제")
            .setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setGroup(GROUP)
            .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
            .setDefaults(Notification.DEFAULT_ALL)
            .setOnlyAlertOnce(false)
            .setAutoCancel(true)
            .build();
        manager.notify("payment-" + System.nanoTime(), 1, notification);
        setResultCode(0);
        setResultData("시연용 카드 결제 알림 전송 완료");
    }
}
