import React, { createContext, useCallback, useContext, useEffect, useState } from "react";
import { AppState } from "react-native";
import { useAuth, API_URL } from "../auth/AuthContext";
import { useApp } from "./AppStore";
import { paymentCapture, type CaptureStatus, type SourceApp } from "../services/paymentCaptureNative";
import { syncPaymentDetections } from "../services/paymentDetectionSync";
import { errorText } from "../services/http";
import { filterPaymentSourceApps } from "../services/paymentSourceApps";

const initial: CaptureStatus = { enabled: false, permissionGranted: false, sources: [], pendingCount: 0 };
interface CaptureContext {
  available: boolean;
  status: CaptureStatus;
  busy: boolean;
  error: string;
  sourceApps: SourceApp[];
  loadSourceApps(): Promise<SourceApp[]>;
  configure(enabled: boolean, sources: string[]): Promise<void>;
  openSettings(): Promise<void>;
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
          const sent = await syncPaymentDetections(client, native, owner, userId, () => !stopped);
          if (sent && !stopped) await refresh();
        }
        if (!stopped) { setStatus(await native.getStatus()); setError(""); }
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
    return () => { stopped = true; event.remove(); foreground.remove(); clearInterval(timer); };
  }, [ready, client, owner, userId, refresh, attempt]);

  const configure = async (enabled: boolean, sources: string[]) => {
    if (!paymentCapture || !owner) throw new Error("로그인한 안드로이드 앱에서 설정해 주세요.");
    await paymentCapture.setOwner(owner);
    await paymentCapture.configure(owner, enabled, sources);
    setStatus(await paymentCapture.getStatus());
    retry();
  };
  return <Context.Provider value={{
    available: !!paymentCapture, status, busy, error, sourceApps, retry, configure, loadSourceApps,
    openSettings: async () => { if (paymentCapture) await paymentCapture.openSettings(); },
  }}>{children}</Context.Provider>;
}

export function usePaymentCapture() {
  const value = useContext(Context);
  if (!value) throw new Error("PaymentCaptureProvider missing");
  return value;
}
