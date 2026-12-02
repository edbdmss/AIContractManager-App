import React, { createContext, useCallback, useContext, useEffect, useState } from "react";
import { AppState, PermissionsAndroid, Platform } from "react-native";
import { useAuth, API_URL } from "../auth/AuthContext";
import { useApp } from "./AppStore";
import { paymentCapture, notificationDisplayAvailable, backgroundCaptureAvailable, type CaptureStatus, type SourceApp } from "../services/paymentCaptureNative";
import { syncPaymentDetections } from "../services/paymentDetectionSync";
import { errorText, type Tokens } from "../services/http";
import { filterPaymentSourceApps } from "../services/paymentSourceApps";

const initial: CaptureStatus = { enabled: false, permissionGranted: false, sources: [], pendingCount: 0 };
interface CaptureContext {
  available: boolean;
  notificationDisplayAvailable: boolean;
  status: CaptureStatus;
  busy: boolean;
  error: string;
  sourceApps: SourceApp[];
  loadSourceApps(): Promise<SourceApp[]>;
  configure(enabled: boolean, sources: string[]): Promise<void>;
  openSettings(): Promise<void>;
  requestNotificationPermission(): Promise<void>;
  retry(): void;
}
const Context = createContext<CaptureContext | null>(null);

export function PaymentCaptureProvider({ children }: { children: React.ReactNode }) {
  const { ready, session, client } = useAuth();
  const { refresh } = useApp();
  const userId = session?.userId;
  const owner = userId ? `${API_URL}|${userId}` : null;
  const [status, setStatus] = useState(initial);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [sourceApps, setSourceApps] = useState<SourceApp[]>([]);
  const [attempt, setAttempt] = useState(0);
  const retry = useCallback(() => setAttempt(value => value + 1), []);
  const loadSourceApps = useCallback(async () => {
    if (!paymentCapture) return [];
    const [installed, current] = await Promise.all([
      paymentCapture.getSourceApps(), paymentCapture.getStatus(),
    ]);
    const apps = filterPaymentSourceApps(installed);
    setSourceApps(apps);
    setStatus(current);
    return apps;
  }, []);

  useEffect(() => {
    const native = paymentCapture;
    if (!ready || !native) return;
    let stopped = false;
    let running = false;
    const bannerTimers = new Set<ReturnType<typeof setTimeout>>();
    const sync = async () => {
      if (stopped || running || AppState.currentState !== "active") return;
      running = true;
      try {
        await native.setOwner(owner);
        if (stopped) return;
        const current = await native.getStatus();
        if (stopped) return;
        setStatus(current);
        if (owner && userId && current.enabled && current.permissionGranted) {
          setBusy(true);
          if (backgroundCaptureAvailable) {
            if (!current.backgroundConfigured) {
              const tokens = await client.request<Tokens>("/payment-detections/background-session", {
                method: "POST", expectedUserId: userId,
              });
              if (stopped) {
                await client.publicRequest("/auth/logout", { method: "POST", body: JSON.stringify({ refreshToken: tokens.refreshToken }) });
                return;
              }
              await native.configureBackground(owner, API_URL, JSON.stringify(tokens));
            } else await native.syncBackground();
            if (!stopped) await refresh();
          } else {
            const sent = await syncPaymentDetections(client, native, owner, userId, () => !stopped,
              async (suggestionId, merchantName) => {
                if (!stopped && notificationDisplayAvailable) {
                  const bannerTimer = setTimeout(() => {
                    bannerTimers.delete(bannerTimer);
                    if (stopped) return;
                    void (async () => {
                      const preference = await client.request<{ enabled: boolean }>("/notifications/preferences", { expectedUserId: userId });
                      if (!stopped && preference.enabled)
                        await native.showSuggestionNotification(owner, suggestionId, merchantName);
                    })().catch(failure => { if (!stopped) setError(errorText(failure)); });
                  }, 10000);
                  bannerTimers.add(bannerTimer);
                }
              });
            if (sent && !stopped) await refresh();
          }
        }
        if (!stopped) {
          const updated = await native.getStatus();
          setStatus(updated);
          setError(updated.backgroundError || "");
        }
      } catch (failure) {
        if (!stopped) setError(errorText(failure));
      } finally {
        running = false;
        if (!stopped) setBusy(false);
      }
    };
    void sync();
    const event = native.addListener("onPaymentDetected", () => void sync());
    const foreground = AppState.addEventListener("change", state => { if (state === "active") void sync(); });
    const timer = setInterval(() => void sync(), 30000);
    return () => {
      stopped = true;
      for (const bannerTimer of bannerTimers) clearTimeout(bannerTimer);
      event.remove();
      foreground.remove();
      clearInterval(timer);
    };
  }, [ready, client, owner, userId, refresh, attempt]);

  const configure = async (enabled: boolean, sources: string[]) => {
    if (!paymentCapture || !owner) throw new Error("로그인한 안드로이드 앱에서 설정해 주세요.");
    await paymentCapture.setOwner(owner);
    await paymentCapture.configure(owner, enabled, sources);
    setStatus(await paymentCapture.getStatus());
    retry();
  };
  return <Context.Provider value={{
    available: !!paymentCapture, notificationDisplayAvailable, status, busy, error, sourceApps, retry, configure, loadSourceApps,
    openSettings: async () => { if (paymentCapture) await paymentCapture.openSettings(); },
    requestNotificationPermission: async () => {
      if (!paymentCapture || !notificationDisplayAvailable)
        throw new Error("상단 알림 기능이 포함된 앱을 다시 빌드·설치해 주세요.");
      if (Platform.OS === "android" && Number(Platform.Version) >= 33 && !status.notificationPermissionGranted) {
        const result = await PermissionsAndroid.request(PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS);
        if (result === PermissionsAndroid.RESULTS.NEVER_ASK_AGAIN) await paymentCapture.openNotificationSettings();
      } else await paymentCapture.openNotificationSettings();
      setStatus(await paymentCapture.getStatus());
      retry();
    },
  }}>{children}</Context.Provider>;
}

export function usePaymentCapture() {
  const value = useContext(Context);
  if (!value) throw new Error("PaymentCaptureProvider missing");
  return value;
}
