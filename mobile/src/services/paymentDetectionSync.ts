import type { HttpClient } from "./http";
import type { CapturedPayment } from "./paymentCaptureNative";

interface PaymentQueue {
  getPending(owner: string): Promise<CapturedPayment[]>;
  acknowledge(owner: string, eventId: string): Promise<void>;
}

export async function syncPaymentDetections(
  client: HttpClient,
  queue: PaymentQueue,
  owner: string,
  userId: string,
  isCurrent: () => boolean,
  onSuggestion?: (suggestionId: string, merchantName: string) => Promise<void>,
): Promise<number> {
  let sent = 0;
  const pending = await queue.getPending(owner);
  for (const payment of pending) {
    if (!isCurrent()) break;
    // Explicit fields: neither notification text nor card digits leave the device.
    const result = await client.request<{ suggestionId: string | null; duplicate: boolean }>("/payment-detections", {
      method: "POST",
      expectedUserId: userId,
      body: JSON.stringify({
        eventId: payment.eventId,
        merchantName: payment.merchantName,
        amount: payment.amount,
        paidDate: payment.paidDate,
        sourcePackage: payment.sourcePackage,
        parserVersion: payment.parserVersion,
      }),
    });
    if (!isCurrent()) break;
    // A failed request stays queued. Retrying the same eventId is idempotent on the server.
    await queue.acknowledge(owner, payment.eventId);
    sent++;
    if (isCurrent() && result?.suggestionId && !result.duplicate && onSuggestion)
      await onSuggestion(result.suggestionId, payment.merchantName);
  }
  return sent;
}
