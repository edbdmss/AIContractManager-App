import React, { useState } from "react";
import { Platform, Switch, Text, View } from "react-native";
import { router } from "expo-router";
import { usePaymentCapture } from "../state/PaymentCaptureProvider";
import { Button, Card, colors, styles } from "./ui";
import { errorText } from "../services/http";
import { backgroundCaptureAvailable } from "../services/paymentCaptureNative";

export function PaymentCaptureCard() {
  const capture = usePaymentCapture();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  if (Platform.OS !== "android") return null;
  const run = async (action: () => Promise<void>) => {
    if (busy) return;
    setBusy(true); setError("");
    try { await action(); } catch (failure) { setError(errorText(failure)); }
    finally { setBusy(false); }
  };
  return <Card style={{ marginTop: 18, gap: 12 }}>
    <View style={styles.between}>
      <Text style={styles.h3}>결제 알림 자동 감지</Text>
      <Switch accessibilityLabel="결제 알림 자동 감지" disabled={!capture.available || busy || capture.busy}
        value={capture.status.enabled} trackColor={{ false: "#ccd3c5", true: colors.accent }} thumbColor="#fff"
        onValueChange={value => void run(async () => {
          await capture.configure(value, capture.status.sources);
          if (value && !capture.status.permissionGranted) await capture.openSettings();
        })} />
    </View>
    {!capture.available ? <Text style={styles.muted}>이 기능이 포함된 새 안드로이드 앱을 빌드·설치해 주세요.</Text> : <>
      <Text style={styles.muted}>선택한 앱의 결제 알림에서 상호명·금액·결제일만 추출해요. 카드 번호와 알림 원문은 전송하지 않아요.</Text>
      <Text style={styles.muted}>{backgroundCaptureAvailable
        ? "홈화면에서도 감지한 결제를 전송하고 등록 제안을 알려드려요. 감지를 끄거나 로그아웃하면 미전송 정보는 삭제돼요."
        : "앱이 닫혀 있을 때 감지한 결제는 앱을 다시 열면 전송해요. 감지를 끄거나 로그아웃하면 미전송 정보는 삭제돼요."}</Text>
      <Button secondary disabled={busy} label={`알림을 읽을 앱 선택 (${capture.status.sources.length}개)`}
        onPress={() => router.push("/payment-notification-apps")} />
      <Button secondary label={capture.status.permissionGranted ? "알림 접근 권한 설정 열기" : "알림 접근 권한 허용하기"}
        onPress={() => void run(capture.openSettings)} />
      {capture.notificationDisplayAvailable ? <>
        <Button secondary disabled={busy} label={capture.status.notificationPermissionGranted ? "상단 알림 설정 열기" : "상단 알림 허용하기"}
          onPress={() => void run(capture.requestNotificationPermission)} />
        <Text style={styles.muted}>등록 제안이 생기면 상단 알림으로 알려드려요. 마이페이지의 ‘알림 수신 설정’도 켜 주세요.</Text>
        {!!capture.status.notificationPermissionGranted && !capture.status.suggestionChannelHighImportance &&
          <Text style={styles.muted}>상단 배너가 보이지 않으면 알림 설정에서 ‘정기 결제 등록 제안’의 팝업 표시를 켜 주세요.</Text>}
        {!capture.status.notificationPermissionGranted && <Text style={styles.muted}>알림을 읽는 권한과 별도로, 우리 앱의 알림 표시 권한이 필요해요.</Text>}
      </> : <Text style={styles.muted}>상단 알림을 사용하려면 업데이트된 앱을 다시 빌드·설치해 주세요.</Text>}
      <Text style={styles.muted}>{capture.busy ? "감지한 결제를 전송하고 있어요." :
        `미전송 결제 ${capture.status.pendingCount}건 · 알림 접근 ${capture.status.permissionGranted ? "허용됨" : "허용 필요"}`}</Text>
      {!!capture.error && <Button secondary label="미전송 결제 다시 보내기" onPress={capture.retry} disabled={capture.busy} />}
    </>}
    {!!(error || capture.error) && <Text accessibilityRole="alert" style={styles.error}>{error || capture.error}</Text>}
  </Card>;
}
