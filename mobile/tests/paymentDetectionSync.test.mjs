import test from "node:test";
import assert from "node:assert/strict";
import { syncPaymentDetections } from "../src/services/paymentDetectionSync.ts";

const event = {
  eventId: "550e8400-e29b-41d4-a716-446655440000", merchantName: "카카오",
  amount: 5390, paidDate: "2026-11-18", sourcePackage: "card.app", parserVersion: "android-v1",
};
test("payment sync sends parsed fields only and acknowledges after success", async () => {
  const calls = [];
  const client = { request: async (path, options) => { calls.push({ path, options }); return {}; } };
  const queue = {
    getPending: async () => [{ ...event, text: "private notification", cardNumber: "1202" }],
    acknowledge: async (owner, id) => { assert.equal(calls.length, 1); calls.push({ owner, id }); },
  };
  assert.equal(await syncPaymentDetections(client, queue, "api|user", "user", () => true), 1);
  assert.equal(calls[0].path, "/payment-detections");
  assert.equal(calls[0].options.expectedUserId, "user");
  assert.deepEqual(JSON.parse(calls[0].options.body), event);
  assert.equal(calls[1].id, event.eventId);
});
test("failed upload stays queued and retries with the original eventId", async () => {
  const sent = [];
  let acknowledged = 0;
  const queue = { getPending: async () => [event], acknowledge: async () => { acknowledged++; } };
  const failing = { request: async (_path, options) => { sent.push(JSON.parse(options.body).eventId); throw new Error("offline"); } };
  await assert.rejects(syncPaymentDetections(failing, queue, "owner", "user", () => true), /offline/);
  assert.equal(acknowledged, 0);
  const retry = { request: async (_path, options) => { sent.push(JSON.parse(options.body).eventId); return { duplicate: true }; } };
  assert.equal(await syncPaymentDetections(retry, queue, "owner", "user", () => true), 1);
  assert.deepEqual(sent, [event.eventId, event.eventId]);
  assert.equal(acknowledged, 1);
});
test("logout or account change stops a queued batch", async () => {
  let sent = 0;
  const queue = { getPending: async () => [event], acknowledge: async () => assert.fail("must not acknowledge") };
  const client = { request: async () => { sent++; } };
  assert.equal(await syncPaymentDetections(client, queue, "owner", "user", () => false), 0);
  assert.equal(sent, 0);
});
