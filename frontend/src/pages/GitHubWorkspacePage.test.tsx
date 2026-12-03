import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { BrowserRouter } from "react-router-dom";
import { GitHubWorkspacePage } from "./GitHubWorkspacePage";
import * as api from "../api/client";
import type { ReviewJob } from "../api/types";

vi.mock("../api/client", () => ({
  connectGitHub: vi.fn(),
  disconnectGitHubInstallation: vi.fn(),
  fetchGitHubInstallations: vi.fn(),
  fetchInstallationRepositories: vi.fn(),
  fetchPullRequests: vi.fn(),
  fetchPullRequestFiles: vi.fn(),
  startReview: vi.fn(),
}));

const installations = [{ id: 41, accountLogin: "engineering", accountType: "Organization", targetType: "Organization", repositorySelection: "selected" }];
const repositories = [{ id: 7, name: "service", fullName: "engineering/service", ownerLogin: "engineering", description: null, htmlUrl: null, defaultBranch: "main", privateRepository: true, fork: false }];
const pullRequests = [{ id: 91, number: 12, title: "Fix request validation", state: "open", authorLogin: "dev-a", htmlUrl: "https://github.com/engineering/service/pull/12", baseRef: "main", headRef: "fix-validation", headSha: "a".repeat(40), updatedAt: null, additions: 8, deletions: 2, changedFiles: 2 }];
const files = [
  { filename: "src/Request.java", previousFilename: null, status: "modified", additions: 5, deletions: 1, changes: 6, sha: "b".repeat(40), patch: "@@" },
  { filename: "src/RequestTest.java", previousFilename: null, status: "added", additions: 3, deletions: 0, changes: 3, sha: "c".repeat(40), patch: "@@" },
];

function renderPage() {
  return render(<BrowserRouter><GitHubWorkspacePage /></BrowserRouter>);
}

beforeEach(() => {
  vi.mocked(api.fetchGitHubInstallations).mockResolvedValue(installations);
  vi.mocked(api.fetchInstallationRepositories).mockResolvedValue(repositories);
  vi.mocked(api.fetchPullRequests).mockResolvedValue(pullRequests);
  vi.mocked(api.fetchPullRequestFiles).mockResolvedValue(files);
  vi.mocked(api.startReview).mockResolvedValue({ id: "job-123" } as ReviewJob);
});

afterEach(() => vi.clearAllMocks());

describe("GitHubWorkspacePage", () => {
  it("shows an empty state when no GitHub installation is connected", async () => {
    vi.mocked(api.fetchGitHubInstallations).mockResolvedValueOnce([]);
    renderPage();
    expect(await screen.findByText(/No connected GitHub installations yet/i)).toBeInTheDocument();
  });

  it("loads installation, repository, PR and changed files and submits selected files", async () => {
    const navigateSpy = vi.spyOn(window.history, "pushState");
    renderPage();

    await waitFor(() => expect(api.fetchInstallationRepositories).toHaveBeenCalledWith(41));
    fireEvent.change(screen.getByLabelText("Repository"), { target: { value: "engineering/service" } });
    await screen.findByText(/Fix request validation/);
    fireEvent.change(screen.getByLabelText("Pull request"), { target: { value: "12" } });
    await screen.findByText("src/Request.java");

    fireEvent.click(screen.getByLabelText(/src\/Request\.java/i));
    fireEvent.click(screen.getByRole("button", { name: "Start review" }));

    await waitFor(() => expect(api.startReview).toHaveBeenCalledWith(expect.objectContaining({
      installationId: 41,
      owner: "engineering",
      repo: "service",
      prNumber: 12,
      selectedFiles: ["src/Request.java"],
    })));
    navigateSpy.mockRestore();
  });

  it("disconnects the active installation when Disconnect is clicked", async () => {
    vi.mocked(api.disconnectGitHubInstallation).mockResolvedValueOnce(undefined);
    vi.mocked(api.fetchGitHubInstallations)
      .mockResolvedValueOnce(installations)
      .mockResolvedValueOnce([]);
    renderPage();

    const disconnectBtn = await screen.findByRole("button", { name: "Disconnect" });
    fireEvent.click(disconnectBtn);

    await waitFor(() => expect(api.disconnectGitHubInstallation).toHaveBeenCalledWith(41));
    expect(await screen.findByText(/GitHub installation disconnected/i)).toBeInTheDocument();
  });
});
