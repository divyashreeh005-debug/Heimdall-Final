import { render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router-dom";
import { JobsPage } from "./JobsPage";
import * as client from "../api/client";

describe("JobsPage", () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("renders honest empty states when no jobs or repos exist", async () => {
    vi.spyOn(client, "fetchReviewJobs").mockResolvedValue([]);
    vi.spyOn(client, "fetchConnectedRepositories").mockResolvedValue([]);

    render(
      <MemoryRouter>
        <JobsPage />
      </MemoryRouter>
    );

    expect(await screen.findByText("No repositories connected")).toBeInTheDocument();
    expect(screen.getByText("No review jobs recorded")).toBeInTheDocument();
  });

  it("renders real jobs and repositories from API", async () => {
    vi.spyOn(client, "fetchConnectedRepositories").mockResolvedValue([
      {
        id: "repo-1",
        githubRepoId: 101,
        fullName: "acme/backend",
        defaultBranch: "main",
        installationId: 555,
        createdAt: "2026-01-01T00:00:00Z"
      }
    ]);
    vi.spyOn(client, "fetchReviewJobs").mockResolvedValue([
      {
        id: "job-1",
        repositoryFullName: "acme/backend",
        prNumber: 42,
        headSha: "abc123456789",
        baseSha: "def987654321",
        triggerEvent: "opened",
        status: "COMPLETED",
        attemptCount: 1,
        errorMessage: null,
        diffSizeBytes: 2048,
        diffTruncated: false,
        createdAt: "2026-01-01T00:00:00Z",
        completedAt: "2026-01-01T00:01:00Z"
      }
    ]);

    render(
      <MemoryRouter>
        <JobsPage />
      </MemoryRouter>
    );

    expect(await screen.findByText("acme/backend")).toBeInTheDocument();
    expect(screen.getByText("acme/backend #42")).toBeInTheDocument();
    expect(screen.getByText("COMPLETED")).toBeInTheDocument();
    expect(screen.getByText(/2.0 KB/i)).toBeInTheDocument();
  });

  it("renders error state when backend cannot be reached", async () => {
    vi.spyOn(client, "fetchReviewJobs").mockRejectedValue(new Error("Connection refused"));
    vi.spyOn(client, "fetchConnectedRepositories").mockRejectedValue(new Error("Connection refused"));

    render(
      <MemoryRouter>
        <JobsPage />
      </MemoryRouter>
    );

    expect(await screen.findByText("Failed to load jobs")).toBeInTheDocument();
    expect(screen.getByText(/Unable to load review jobs/i)).toBeInTheDocument();
  });
});
