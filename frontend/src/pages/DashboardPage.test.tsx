import { render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router-dom";
import { DashboardPage } from "./DashboardPage";
import * as client from "../api/client";

describe("DashboardPage", () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("renders live health data from the API", async () => {
    vi.spyOn(client, "fetchSystemHealth").mockResolvedValue({
      application: "HEIMDALL",
      version: "0.0.1-SNAPSHOT",
      phase: "0",
      status: "UP",
      timestamp: "2026-01-01T00:00:00Z",
      checks: [{ name: "database", status: "UP", detail: "Connected" }],
      upcomingCapabilities: [
        {
          id: "github-ingestion",
          title: "GitHub App",
          phase: "1",
          status: "not_implemented",
          description: "Not built yet"
        }
      ]
    });
    vi.spyOn(client, "fetchSystemReadiness").mockResolvedValue({
      status: "UP",
      timestamp: "2026-01-01T00:00:00Z",
      checks: [{ name: "database", status: "UP", detail: "Connected" }]
    });

    render(
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>
    );

    expect(await screen.findByText("HEIMDALL")).toBeInTheDocument();
    expect(screen.getByText("Connected")).toBeInTheDocument();
    expect(screen.getByText("not implemented")).toBeInTheDocument();
  });

  it("renders an error state when the backend cannot be reached", async () => {
    vi.spyOn(client, "fetchSystemHealth").mockRejectedValue(new Error("network"));
    vi.spyOn(client, "fetchSystemReadiness").mockRejectedValue(new Error("network"));

    render(
      <MemoryRouter>
        <DashboardPage />
      </MemoryRouter>
    );

    expect(await screen.findByText(/Unable to reach the HEIMDALL backend/i)).toBeInTheDocument();
  });
});
