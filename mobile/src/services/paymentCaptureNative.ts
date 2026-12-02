import { Platform } from "react-native";
import { requireOptionalNativeModule, NativeModule } from "expo";

export interface CapturedPayment {
  eventId: string;
  merchantName: string;
  amount: number;
  paidDate: string;
  sourcePackage: string;
  parserVersion: string;
}
export interface CaptureStatus {
  permissionGranted: boolean;
  enabled: boolean;
  sources: string[];
  pendingCount: number;
  notificationPermissionGranted?: boolean;
  suggestionChannelHighImportance?: boolean;
}
export interface SourceApp { packageName: string; label: string }
declare class CaptureNative extends NativeModule<{ onPaymentDetected: () => void }> {
  setOwner(owner: string | null): Promise<void>;
  getStatus(): Promise<CaptureStatus>;
  getSourceApps(): Promise<SourceApp[]>;
  configure(owner: string, enabled: boolean, sources: string[]): Promise<void>;
  openSettings(): Promise<void>;
  openNotificationSettings(): Promise<void>;
  showSuggestionNotification(owner: string, suggestionId: string, merchantName: string): Promise<boolean>;
  getPending(owner: string): Promise<CapturedPayment[]>;
  acknowledge(owner: string, eventId: string): Promise<void>;
}
export const paymentCapture = Platform.OS === "android"
  ? requireOptionalNativeModule<CaptureNative>("ContractNotifications") : null;
export const notificationDisplayAvailable = !!paymentCapture &&
  typeof paymentCapture.showSuggestionNotification === "function";
