import React, { useEffect, useState } from "react";
import { ActivityIndicator, Platform, Switch, Text, View } from "react-native";
import { router } from "expo-router";
import { usePaymentCapture } from "../state/PaymentCaptureProvider";
import { Button, Card, Empty, Page, colors, styles } from "../components/ui";
import { errorText } from "../services/http";

export default function PaymentNotificationApps() {
  const capture = usePaymentCapture();
  const { loadSourceApps } = capture;
  const [draft, setDraft] = useState<string[] | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);
  const selected = (draft ?? capture.status.sources)
    .filter(name => capture.sourceApps.some(app => app.packageName === name));

  useEffect(() => {
    let active = true;
    loadSourceApps()
      .catch(failure => { if (active) setError(errorText(failure)); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [loadSourceApps, attempt]);

  const save = async () => {
    if (busy) return;
    setBusy(true); setError("");
    try {
      await capture.configure(capture.status.enabled && selected.length > 0, selected);
      router.back();
    } catch (failure) { setError(errorText(failure)); }
    finally { setBusy(false); }
  };

  return <Page title="알림을 읽을 앱 선택" back footer={
    capture.available && !loading ? <Button label={busy ? "저장하는 중…" : "선택 완료"}
      disabled={busy || !!error} onPress={() => void save()} /> : undefined
  }>
    <Text style={[styles.text, { marginTop: 14, marginBottom: 10 }]}>구독 결제 알림이 오는 앱을 선택해 주세요.</Text>
    <Text style={[styles.muted, { marginBottom: 20 }]}>설치된 구독 서비스와 카드·간편결제 앱만 표시해요. 선택 완료를 누르면 선택한 앱만 반영돼요.</Text>
    {Platform.OS !== "android" || !capture.available ? <Empty text="이 기능이 포함된 안드로이드 앱에서 설정해 주세요." /> : loading ? (
      <ActivityIndicator color={colors.accent} style={{ marginTop: 30 }} />
    ) : error ? <View style={{ gap: 12 }}>
      <Text accessibilityRole="alert" style={styles.error}>{error}</Text>
      <Button secondary label="다시 불러오기" onPress={() => {
        setError(""); setLoading(true); setAttempt(value => value + 1);
      }} />
    </View> : capture.sourceApps.length ? <>
      <Text style={[styles.muted, { marginBottom: 10 }]}>{selected.length}개 선택</Text>
      <Card style={{ paddingVertical: 0 }}>
        {capture.sourceApps.map((app, index) => <View key={app.packageName} style={[styles.between, {
          minHeight: 68, gap: 16, borderTopWidth: index ? 1 : 0, borderTopColor: colors.line,
        }]}>
          <Text style={[styles.text, { flex: 1 }]}>{app.label}</Text>
          <Switch accessibilityLabel={`${app.label} 결제 알림 감지`} disabled={busy}
            trackColor={{ false: "#ccd3c5", true: colors.accent }} thumbColor="#fff"
            value={selected.includes(app.packageName)} onValueChange={value => setDraft(value
              ? [...selected, app.packageName] : selected.filter(name => name !== app.packageName))} />
        </View>)}
      </Card>
      {!selected.length && <Text style={[styles.muted, { marginTop: 16 }]}>모두 해제하면 결제 알림 자동 감지도 꺼져요.</Text>}
    </> : <Empty text="설치된 구독·결제 관련 앱이 없어요.\n결제 알림을 받을 앱을 설치한 뒤 다시 확인해 주세요." />}
  </Page>;
}
