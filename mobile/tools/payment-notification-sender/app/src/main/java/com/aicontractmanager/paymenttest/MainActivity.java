package com.aicontractmanager.paymenttest;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        PaymentReceiver.createChannel(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);
        TextView title = new TextView(this);
        title.setText("결제 알림 테스트");
        title.setTextSize(24);
        layout.addView(title);
        TextView guide = new TextView(this);
        guide.setText("실제 결제 없이 카드 승인 알림을 보내는 시연용 앱입니다.\n\n① 알림 표시 권한을 허용합니다.\n② 계약의 모든것 → 마이페이지 → 알림을 읽을 앱에서 이 앱을 선택합니다.\n③ 계약의 모든것을 열어두고 README의 명령으로 결제 알림 2건을 보냅니다.\n\n팝업이 안 보이면 아래 채널 설정에서 ‘화면에 팝업 표시’를 확인해 주세요. 반복 시연 시 Android 알림 쿨다운의 영향도 받을 수 있습니다.\n");
        title.setPadding(0, 0, 0, padding);
        guide.setTextSize(16);
        layout.addView(guide);
        Button permission = new Button(this);
        permission.setText("알림 표시 허용하기");
        permission.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
            else openChannel();
        });
        layout.addView(permission);
        Button settings = new Button(this);
        settings.setText("결제 헤드업 알림 설정");
        settings.setOnClickListener(v -> openChannel());
        layout.addView(settings);
        setContentView(layout);
    }
    private void openChannel() {
        startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
            .putExtra(Settings.EXTRA_CHANNEL_ID, PaymentReceiver.CHANNEL));
    }
}
