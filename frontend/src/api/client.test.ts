import { afterEach, describe, expect, it, vi } from "vitest";
import { fetchCurrentUser, fetchReviewJobs, loginUser, resetCsrfToken, setUnauthorizedHandler, startReview } from "./client";
import { fetchSystemHealth } from "./client";
import { ApiClientError } from "./types";

describe("api client", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("returns parsed health payloads", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({
          application: "HEIMDALL",
          version: "0.0.1-SNAPSHOT",
          phase: "0",
          status: "UP",
          timestamp: "2026-01-01T00:00:00Z",
          checks: [],
          upcomingCapabilities: []
        })
      })
    );

    const health = await fetchSystemHealth();
    expect(health.application).toBe("HEIMDALL");
    expect(health.status).toBe("UP");
  });

  it("throws when the backend returns an error status", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: false,
        status: 503,
        json: async () => ({})
      })
    );

    await expect(fetchSystemHealth()).rejects.toBeInstanceOf(ApiClientError);
  });

  describe("error contract and session handling", () => {
    const json = (status: number, body: unknown) => ({ ok: status >= 200 && status < 300, status, json: async () => body, text: async () => "" });
    const csrfOk = (token = "tok-1") => ({ ok: true, status: 200, text: async () => token, json: async () => ({}) });

    afterEach(() => {
      setUnauthorizedHandler(null);
      resetCsrfToken();
    });

    it("surfaces the backend message and field errors", async () => {
      vi.stubGlobal("fetch", vi.fn()
        .mockResolvedValueOnce(csrfOk())
        .mockResolvedValueOnce(json(400, { error: "VALIDATION_FAILED", message: "Please correct the highlighted fields", fieldErrors: { email: "Must be a valid email address" } })));
      const failure = await loginUser({ email: "x", password: "y" }).catch((e: unknown) => e);
      expect(failure).toBeInstanceOf(ApiClientError);
      const error = failure as ApiClientError;
      expect(error.status).toBe(400);
      expect(error.code).toBe("VALIDATION_FAILED");
      expect(error.fieldErrors.email).toBe("Must be a valid email address");
    });

    it("sends the CSRF token on state-changing calls and the session cookie on all calls", async () => {
      const fetchMock = vi.fn()
        .mockResolvedValueOnce(csrfOk("abc"))
        .mockResolvedValueOnce(json(202, { id: "job-1" }));
      vi.stubGlobal("fetch", fetchMock);
      await startReview({ installationId: 1, owner: "o", repo: "r", prNumber: 2, selectedFiles: ["a.ts"] });
      const [, init] = fetchMock.mock.calls[1];
      expect(init.credentials).toBe("include");
      expect(init.method).toBe("POST");
      expect(init.headers["X-XSRF-TOKEN"]).toBe("abc");
      expect(JSON.parse(init.body)).toMatchObject({ owner: "o", prNumber: 2 });
    });

    it("refreshes the CSRF token once and retries when the backend reports CSRF_INVALID", async () => {
      const fetchMock = vi.fn()
        .mockResolvedValueOnce(csrfOk("stale"))
        .mockResolvedValueOnce(json(403, { error: "CSRF_INVALID", message: "token expired" }))
        .mockResolvedValueOnce(csrfOk("fresh"))
        .mockResolvedValueOnce(json(200, { userId: "u1" }));
      vi.stubGlobal("fetch", fetchMock);
      await expect(loginUser({ email: "a@b.co", password: "x" })).resolves.toMatchObject({ userId: "u1" });
      expect(fetchMock.mock.calls[3][1].headers["X-XSRF-TOKEN"]).toBe("fresh");
    });

    it("notifies the auth layer when a data call returns 401", async () => {
      const handler = vi.fn();
      setUnauthorizedHandler(handler);
      vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(401, { error: "UNAUTHORIZED", message: "Authentication required." })));
      await expect(fetchReviewJobs()).rejects.toMatchObject({ status: 401 });
      expect(handler).toHaveBeenCalledTimes(1);
    });

    it("does not treat the session probe or a failed sign-in as an expired session", async () => {
      const handler = vi.fn();
      setUnauthorizedHandler(handler);
      vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(401, { error: "UNAUTHORIZED", message: "Invalid email or password" })));
      await expect(fetchCurrentUser()).rejects.toMatchObject({ status: 401 });
      expect(handler).not.toHaveBeenCalled();
    });

    it("reports an unreachable backend as a network error", async () => {
      vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));
      await expect(fetchReviewJobs()).rejects.toMatchObject({ status: 0, code: "NETWORK_ERROR" });
    });
  });
});
