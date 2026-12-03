import { useEffect, useMemo, useState, useRef } from "react";
import { connectGitHub, disconnectGitHubInstallation, fetchGitHubInstallations, fetchInstallationRepositories, fetchPullRequests, fetchPullRequestFiles, startReview, type GitHubInstallation, type GitHubRepository, type GitHubPullRequest, type GitHubPullRequestFile } from "../api/client";
import { useNavigate } from "react-router-dom";

const GITHUB_CALLBACK_ERRORS: Record<string, string> = {
  pending_approval: "The installation is waiting for approval by an organization owner. Connect again once it has been approved.",
  invalid_state: "The connection request expired or was already used. Select Connect GitHub to start again.",
  session_expired: "Your HEIMDALL session ended while connecting. Select Connect GitHub to try again.",
  access_denied: "The GitHub account you authorized cannot access that installation.",
  already_linked: "That personal GitHub account is already connected to another HEIMDALL user. Click Connect GitHub and switch to a different GitHub account.",
  missing_parameters: "GitHub did not return everything needed to finish connecting. Confirm that user authorization during installation is enabled on the GitHub App, then try again.",
  not_configured: "GitHub App credentials are not fully configured on the server.",
  unsupported_action: "GitHub returned an installation action HEIMDALL does not support.",
  failed: "Connecting GitHub failed. Please try again.",
};

export function GitHubWorkspacePage() {
  const [installations, setInstallations] = useState<GitHubInstallation[]>([]);
  const [installationId, setInstallationId] = useState<number | null>(null);
  const [repositories, setRepositories] = useState<GitHubRepository[]>([]);
  const [repository, setRepository] = useState<GitHubRepository | null>(null);
  const [pullRequests, setPullRequests] = useState<GitHubPullRequest[]>([]);
  const [pullRequest, setPullRequest] = useState<GitHubPullRequest | null>(null);
  const [files, setFiles] = useState<GitHubPullRequestFile[]>([]);
  const [selected, setSelected] = useState<string[]>([]);
  const [selectedAgents, setSelectedAgents] = useState<string[]>(["BUG", "SECURITY", "TEST_ADEQUACY", "IMPACT"]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const navigate = useNavigate();
  const [owner, repoName] = useMemo(() => repository?.fullName.split("/") ?? ["", ""], [repository]);

  async function loadInstallations(preserveSelection = true) {
    setBusy(true); setError("");
    try {
      const rows = await fetchGitHubInstallations();
      setInstallations(rows);
      if (!preserveSelection || !installationId || !rows.some(r => r.id === installationId)) {
        setInstallationId(rows.length ? rows[0].id : null);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "Unable to load GitHub installations");
    } finally {
      setBusy(false);
    }
  }

  const hasHandledCallback = useRef(false);

  useEffect(() => {
    if (hasHandledCallback.current) return;
    hasHandledCallback.current = true;

    const params = new URLSearchParams(window.location.search);
    const callbackError = params.get("github_error");

    if (params.get("connected") === "true") {
      window.history.replaceState({}, "", window.location.pathname);
      setNotice("GitHub installation connected. Repository access has been refreshed.");
      void loadInstallations();
    } else if (callbackError) {
      window.history.replaceState({}, "", window.location.pathname);
      setError(GITHUB_CALLBACK_ERRORS[callbackError] ?? GITHUB_CALLBACK_ERRORS.failed);
    }

    void loadInstallations();
  }, []);

  useEffect(() => {
    if (!installationId) { setRepositories([]); return; }
    setBusy(true);
    fetchInstallationRepositories(installationId)
      .then(setRepositories)
      .catch(e => setError(e.message || "Unable to load repositories"))
      .finally(() => setBusy(false));
  }, [installationId]);

  async function chooseRepository(fullName: string) {
    setError("");
    const next = repositories.find(r => r.fullName === fullName) ?? null;
    setRepository(next);
    setPullRequest(null);
    setFiles([]);
    setSelected([]);
    if (!next || !installationId) return;
    const [ownerName, name] = next.fullName.split("/");
    setBusy(true);
    try {
      setPullRequests(await fetchPullRequests(ownerName, name, installationId));
    } catch (e) {
      setError(e instanceof Error ? e.message : "Unable to load pull requests");
    } finally {
      setBusy(false);
    }
  }

  async function choosePullRequest(number: number) {
    setError("");
    const next = pullRequests.find(pr => pr.number === number) ?? null;
    setPullRequest(next);
    setSelected([]);
    if (!next || !repository || !installationId) return;
    setBusy(true);
    try {
      setFiles(await fetchPullRequestFiles(owner, repoName, number, installationId));
    } catch (e) {
      setError(e instanceof Error ? e.message : "Unable to load changed files");
    } finally {
      setBusy(false);
    }
  }

  async function handleConnect() {
    setBusy(true); setError("");
    try {
      const result = await connectGitHub();
      window.location.assign(result.installUrl);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Unable to start GitHub connection");
      setBusy(false);
    }
  }

  async function handleDisconnect() {
    if (!installationId) return;
    setBusy(true); setError(""); setNotice("");
    try {
      await disconnectGitHubInstallation(installationId);
      setInstallationId(null);
      setRepositories([]);
      setRepository(null);
      setPullRequests([]);
      setPullRequest(null);
      setFiles([]);
      setSelected([]);
      await loadInstallations(false);
      setNotice("GitHub installation disconnected. Select Connect GitHub to link another GitHub account.");
    } catch (e) {
      setError(e instanceof Error ? e.message : "Unable to disconnect GitHub installation");
      setBusy(false);
    }
  }

  async function handleReview() {
    if (!repository || !pullRequest || !installationId || selected.length === 0) return;
    setBusy(true); setError("");
    try {
      const job = await startReview({
        installationId,
        owner,
        repo: repoName,
        prNumber: pullRequest.number,
        selectedFiles: selected,
        selectedAgents,
      });
      navigate(`/jobs/${job.id}`);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Unable to start review");
    } finally {
      setBusy(false);
    }
  }

  const toggle = (path: string) => setSelected(current =>
    current.includes(path) ? current.filter(p => p !== path) : [...current, path]);

  const toggleAgent = (agentType: string) => setSelectedAgents(prev =>
    prev.includes(agentType) ? prev.filter(a => a !== agentType) : [...prev, agentType]);

  return <section className="space-y-6">
    <header className="flex flex-wrap items-end justify-between gap-3">
      <div>
        <p className="font-mono text-xs uppercase tracking-widest text-accent">GitHub integration</p>
        <h1 className="mt-2 text-2xl font-semibold text-white">Repositories and pull requests</h1>
        <p className="mt-1 text-sm text-slate-400">Choose a repository, inspect its changed files and start an evidence-based review.</p>
      </div>
      <button onClick={handleConnect} disabled={busy} className="border border-accent bg-accent px-4 py-2 text-sm font-semibold text-ink-950 disabled:opacity-50">Connect GitHub</button>
    </header>

    {notice && <p role="status" className="border border-emerald-900 bg-emerald-950/20 p-3 text-sm text-emerald-200">{notice}</p>}
    {error && <p role="alert" className="border border-red-900 bg-red-950/30 p-3 text-sm text-red-300">{error}</p>}

    <div className="grid gap-4 lg:grid-cols-3">
      <section className="border border-slate-800 bg-ink-900 p-4">
        <h2 className="mb-3 text-sm font-semibold text-white">1. Installation</h2>
        <select aria-label="GitHub installation" value={installationId ?? ""} onChange={e => { setInstallationId(Number(e.target.value)); setRepository(null); setPullRequest(null); }} className="w-full border border-slate-700 bg-ink-950 p-2 text-sm text-slate-200">
          <option value="">Select installation</option>
          {installations.map(i => <option key={i.id} value={i.id}>{i.accountLogin} ({i.accountType})</option>)}
        </select>
        <div className="mt-2 flex items-center justify-between gap-2">
          <p className="text-xs text-slate-500">{installations.length} connected installation(s)</p>
          {installationId && (
            <button
              type="button"
              onClick={() => void handleDisconnect()}
              disabled={busy}
              className="text-xs text-rose-400 hover:text-rose-300 underline disabled:opacity-50"
            >
              Disconnect
            </button>
          )}
        </div>
      </section>
      <section className="border border-slate-800 bg-ink-900 p-4">
        <h2 className="mb-3 text-sm font-semibold text-white">2. Repository</h2>
        <select aria-label="Repository" value={repository?.fullName ?? ""} onChange={e => void chooseRepository(e.target.value)} className="w-full border border-slate-700 bg-ink-950 p-2 text-sm text-slate-200">
          <option value="">Select repository</option>
          {repositories.map(r => <option key={r.id} value={r.fullName}>{r.fullName}</option>)}
        </select>
        <p className="mt-2 text-xs text-slate-500">{repositories.length} accessible repository(s)</p>
      </section>
      <section className="border border-slate-800 bg-ink-900 p-4">
        <h2 className="mb-3 text-sm font-semibold text-white">3. Pull request</h2>
        <select aria-label="Pull request" value={pullRequest?.number ?? ""} onChange={e => void choosePullRequest(Number(e.target.value))} disabled={!repository} className="w-full border border-slate-700 bg-ink-950 p-2 text-sm text-slate-200">
          <option value="">Select open pull request</option>
          {pullRequests.map(pr => <option key={pr.id} value={pr.number}>#{pr.number} {pr.title}</option>)}
        </select>
        <p className="mt-2 text-xs text-slate-500">{pullRequests.length} open pull request(s)</p>
      </section>
    </div>

    {pullRequest && (
      <section className="border border-slate-800 bg-ink-900 p-4">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h2 className="font-semibold text-white">Changed files</h2>
            <p className="mt-1 text-xs text-slate-400">PR #{pullRequest.number} · {pullRequest.authorLogin} · {pullRequest.headRef} → {pullRequest.baseRef}</p>
          </div>
          <div className="flex gap-2">
            <button onClick={() => setSelected(files.map(f => f.filename))} className="border border-slate-700 px-3 py-2 text-xs text-slate-300">Select all</button>
            <button onClick={() => setSelected([])} className="border border-slate-700 px-3 py-2 text-xs text-slate-300">Clear</button>
          </div>
        </div>
        <div className="mt-4 divide-y divide-slate-800">
          {files.map(file => (
            <label key={file.filename} className="flex cursor-pointer items-start gap-3 py-3 text-sm">
              <input type="checkbox" checked={selected.includes(file.filename)} onChange={() => toggle(file.filename)} className="mt-1 accent-teal-500" />
              <span className="min-w-0 flex-1">
                <span className="block break-all text-slate-200">{file.filename}</span>
                <span className="mt-1 block text-xs text-slate-500">{file.status} · +{file.additions} / -{file.deletions}</span>
              </span>
            </label>
          ))}
        </div>
        <div className="mt-4 flex flex-wrap items-center gap-6 border-t border-slate-800 pt-4">
          <p className="text-xs text-slate-400 font-semibold uppercase tracking-wider">Review Agents:</p>
          <label className="flex items-center gap-2 text-sm text-slate-300 cursor-pointer">
            <input type="checkbox" checked={selectedAgents.includes("BUG")} onChange={() => toggleAgent("BUG")} className="accent-teal-500" />
            Bug Detection Agent
          </label>
          <label className="flex items-center gap-2 text-sm text-slate-300 cursor-pointer">
            <input type="checkbox" checked={selectedAgents.includes("SECURITY")} onChange={() => toggleAgent("SECURITY")} className="accent-teal-500" />
            Security Review Agent
          </label>
          <label className="flex items-center gap-2 text-sm text-slate-300 cursor-pointer">
            <input type="checkbox" checked={selectedAgents.includes("TEST_ADEQUACY")} onChange={() => toggleAgent("TEST_ADEQUACY")} className="accent-teal-500" />
            Test Adequacy Agent
          </label>
          <label className="flex items-center gap-2 text-sm text-slate-300 cursor-pointer">
            <input type="checkbox" checked={selectedAgents.includes("IMPACT")} onChange={() => toggleAgent("IMPACT")} className="accent-teal-500" />
            Impact Analysis Agent
          </label>
        </div>
        <div className="mt-4 flex items-center justify-between border-t border-slate-800 pt-4">
          <p className="text-xs text-slate-400">{selected.length} of {files.length} files selected</p>
          <button disabled={busy || selected.length === 0 || selectedAgents.length === 0} onClick={() => void handleReview()} className="border border-accent bg-accent px-4 py-2 text-sm font-semibold text-ink-950 disabled:opacity-40">Start review</button>
        </div>
      </section>
    )}

    {busy && <p role="status" className="text-xs text-slate-500">Loading GitHub data…</p>}
    {!busy && installations.length === 0 && <div className="border border-slate-800 bg-ink-900 p-6 text-sm text-slate-400">No connected GitHub installations yet. Connect GitHub to begin.</div>}
  </section>;
}