import test from "node:test";
import assert from "node:assert/strict";
import { createHttpClient, ApiError } from "../src/services/http.ts";
import { fromServer, toServer } from "../src/services/contractsApi.ts";
import { validateContract } from "../src/model.ts";
import { createHighlightedDocumentApi } from "../src/services/highlightedDocumentApi.ts";
const fixture = () => ({
  id: "550e8400-e29b-41d4-a716-446655440000",
  title: "서버 계약",
  category: "FITNESS",
  providerName: "상대방",
  contractStartDate: "2026-11-01",
  contractEndDate: "2027-11-01",
  nextPaymentDate: "2026-12-01",
  cancellationDeadline: "2026-11-20",
  monthlyAmount: 50000,
  penaltyAmount: 12500,
  cancellationTerms: "원본 조건",
  plainSummary: "요약",
  status: "ACTIVE",
  sourceType: "MANUAL",
  amountVerified: true,
  currency: "KRW",
});
const response = (body, status = 200) =>
  new Response(status === 204 ? null : JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
const tokens = {
  accessToken: "old-access",
  refreshToken: "old-refresh",
  userId: "user-a",
  name: "test",
  email: "",
  provider: "KAKAO",
  expiresIn: 60,
  refreshExpiresIn: 600,
  tokenType: "Bearer",
};

test("authenticated PDF download refreshes an expired token and preserves PDF bytes", async () => {
  const calls = [];
  const bytes = new TextEncoder().encode("%PDF-1.7\ntest");
  const h = harness(async (url, options) => {
    calls.push({ url, headers: options.headers });
    if (url.endsWith("/auth/refresh")) return response({ ...tokens, accessToken: "new-access" });
    if (options.headers.Authorization === "Bearer old-access") return response({ message: "expired" }, 401);
    return new Response(bytes, { headers: { "Content-Type": "application/pdf" } });
  });
  const actual = await h.client.downloadPdf("/pdf");
  assert.deepEqual(actual, bytes);
  assert.equal(calls.length, 3);
  assert.equal(calls[0].headers.Accept, "application/pdf");
  assert.equal(calls[2].headers.Authorization, "Bearer new-access");
});

test("PDF errors remain actionable JSON errors and invalid PDF responses are refused", async () => {
  const missing = harness(async () => response({ message: "계약서를 다시 분석해 주세요." }, 404));
  await assert.rejects(missing.client.downloadPdf("/pdf"), /다시 분석/);
  const html = harness(async () => new Response("<html>wrong server</html>", { headers: { "Content-Type": "text/html" } }));
  await assert.rejects(html.client.downloadPdf("/pdf"), /PDF/);
  const corrupt = harness(async () => new Response("not a PDF", { headers: { "Content-Type": "application/pdf" } }));
  await assert.rejects(corrupt.client.downloadPdf("/pdf"), /올바르지/);
});

test("no highlighted document is represented by 204 and download uses the owned API path", async () => {
  const h = harness(async () => response(null, 204));
  assert.equal(await createHighlightedDocumentApi(h.client).latest("contract"), undefined);
  let path;
  const api = createHighlightedDocumentApi({ downloadPdf: async value => { path = value; } });
  await api.download("contract", { documentId: "doc", analysisId: "analysis", downloadPath: "https://untrusted.invalid" });
  assert.equal(path, "/contracts/contract/highlighted-document/doc/analysis/pdf");
});
function harness(fetcher) {
  let current = { ...tokens };
  let expired = 0;
  const client = createHttpClient(
    "http://test/api/aicontract",
    {
      get: async () => current,
      set: async (s) => {
        current = s;
      },
      expired: async () => {
        current = null;
        expired++;
      },
    },
    fetcher,
  );
  return {
    client,
    current: () => current,
    expired: () => expired,
    setCurrent: (s) => {
      current = s;
    },
  };
}
test("UUID and hidden PUT fields survive editing a title", () => {
  const original = fixture();
  const edit = fromServer(original);
  edit.title = "수정";
  const payload = toServer(edit);
  assert.equal(edit.id, original.id);
  assert.equal(payload.penaltyAmount, 12500);
  assert.equal(payload.nextPaymentDate, "2026-12-01");
  assert.equal(payload.cancellationDeadline, "2026-11-20");
  assert.equal(payload.title, "수정");
});
test("subscription payment and cancellation dates remain independent", () => {
  const original = { ...fixture(), category: "SUBSCRIPTION" };
  const edit = fromServer(original);
  assert.equal(edit.eventDate, "2026-12-01");
  edit.eventDate = "2026-12-15";
  const payload = toServer(edit);
  assert.equal(payload.nextPaymentDate, "2026-12-15");
  assert.equal(payload.cancellationDeadline, "2026-11-20");
});
test("unknown category is preserved through PUT", () => {
  const edit = fromServer({ ...fixture(), category: "INSURANCE" });
  assert.equal(toServer(edit).category, "INSURANCE");
});
test("explicitly clearing a server date sends null", () => {
  const edit = fromServer(fixture());
  edit.serverCancellationDeadline = "";
  assert.equal(toServer(edit).cancellationDeadline, null);
});
test("invalid separate cancellation date fails before API submission", () => {
  const edit = fromServer(fixture());
  edit.serverCancellationDeadline = "2026-02-30";
  assert.match(validateContract(edit), /해지/);
});
test("204 is accepted without JSON parsing", async () => {
  const h = harness(async () => response(null, 204));
  assert.equal(
    await h.client.request("/contracts/id", { method: "DELETE" }),
    undefined,
  );
});
test("queued payments cannot be sent as a different logged-in user", async () => {
  let requests = 0;
  const h = harness(async () => { requests++; return response({}); });
  await assert.rejects(h.client.request("/payment-detections", {
    method: "POST", body: "{}", expectedUserId: "another-user",
  }), /계정이 변경/);
  assert.equal(requests, 0);
});
test("validation errors use server field messages", async () => {
  const h = harness(async () =>
    response(
      {
        code: "VALIDATION_ERROR",
        message: "bad",
        fieldErrors: [
          { field: "monthlyAmount", message: "금액을 입력해 주세요." },
        ],
      },
      400,
    ),
  );
  await assert.rejects(
    h.client.request("/contracts"),
    (e) => e instanceof ApiError && e.message === "금액을 입력해 주세요.",
  );
});
test("concurrent unauthorized requests share one refresh and retry", async () => {
  let refreshes = 0;
  let oldRequests = 0;
  let newRequests = 0;
  const h = harness(async (url, options) => {
    if (url.endsWith("/auth/refresh")) {
      refreshes++;
      await new Promise((r) => setTimeout(r, 5));
      return response({
        ...tokens,
        accessToken: "new-access",
        refreshToken: "new-refresh",
      });
    }
    if (options.headers.Authorization === "Bearer old-access") {
      oldRequests++;
      return response({ message: "expired" }, 401);
    }
    newRequests++;
    return response({ ok: true });
  });
  await Promise.all([
    h.client.request("/contracts"),
    h.client.request("/dashboard"),
  ]);
  assert.equal(refreshes, 1);
  assert.equal(oldRequests, 2);
  assert.equal(newRequests, 2);
  assert.equal(h.current().refreshToken, "new-refresh");
});
test("rejected refresh signs out", async () => {
  const h = harness(async () => response({ message: "expired" }, 401));
  await assert.rejects(h.client.request("/contracts"));
  assert.equal(h.expired(), 1);
  assert.equal(h.current(), null);
});
test("temporary refresh network failure retains session", async () => {
  const h = harness(async (url) => {
    if (url.endsWith("/auth/refresh")) throw new TypeError("offline");
    return response({ message: "expired" }, 401);
  });
  await assert.rejects(h.client.request("/contracts"), (e) => e.status === 0);
  assert.equal(h.expired(), 0);
  assert.equal(h.current().refreshToken, "old-refresh");
});
test("a failed old refresh does not sign out a newer login", async () => {
  let h;
  h = harness(async (url) => {
    if (url.endsWith("/auth/refresh")) {
      h.setCurrent({
        ...tokens,
        userId: "user-b",
        accessToken: "other",
        refreshToken: "other-refresh",
      });
      return response({ message: "expired" }, 401);
    }
    return response({ message: "expired" }, 401);
  });
  await assert.rejects(h.client.request("/contracts"));
  assert.equal(h.expired(), 0);
  assert.equal(h.current().userId, "user-b");
});

test("an unauthorized mutation is never retried as another user", async () => {
  let calls = 0;
  let h;
  h = harness(async () => {
    calls++;
    h.setCurrent({
      ...tokens,
      userId: "user-b",
      accessToken: "another-access",
      refreshToken: "another-refresh",
    });
    return response({ message: "expired" }, 401);
  });
  await assert.rejects(
    h.client.request("/contracts", { method: "POST", body: "{}" }),
  );
  assert.equal(calls, 1);
  assert.equal(h.current().userId, "user-b");
  assert.equal(h.expired(), 0);
});
test("a non-subscription contract can omit an optional schedule", () => {
  const c = fromServer({
    ...fixture(),
    nextPaymentDate: null,
    cancellationDeadline: null,
    contractEndDate: null,
  });
  assert.equal(validateContract(c, false), "");
  assert.notEqual(validateContract({ ...c, category: "구독" }, true), "");
});
test("KRW amounts outside the backend 13 digit limit are rejected", () => {
  const c = fromServer(fixture());
  assert.notEqual(validateContract({ ...c, amount: 10000000000000 }), "");
});
test("the shipped app contains no sample data or authentication bypass", async () => {
  const { readdir, readFile } = await import("node:fs/promises");
  const { join } = await import("node:path");
  async function scan(directory) {
    for (const entry of await readdir(directory, { withFileTypes: true })) {
      const path = join(directory, entry.name);
      if (entry.isDirectory()) await scan(path);
      else if (/\.tsx?$/.test(path)) {
        const text = await readFile(path, "utf8");
        assert.ok(
          !/enterDemo|createDemoData|answerQuestion|데모|예시 계약|sample:/.test(
            text,
          ),
          path,
        );
      }
    }
  }
  await scan(new URL("../src/", import.meta.url).pathname);
});
