import { Card } from "../components/ui/Card";
import { Badge } from "../components/ui/Badge";

interface RoadmapPhase {
  id: string;
  title: string;
  status: "COMPLETED" | "PLANNED";
  tone: "success" | "neutral";
  body: string;
  milestones: string[];
}

const phases: RoadmapPhase[] = [
  {
    id: "0",
    title: "Phase 0 / Foundation",
    status: "COMPLETED",
    tone: "success",
    body: "Project structure, Spring Boot API, React console, PostgreSQL, Flyway, health/readiness, and full test suite.",
    milestones: [
      "Repository layout & containerization",
      "Flyway baseline schema V1",
      "Actuator & system readiness endpoints"
    ]
  },
  {
    id: "1",
    title: "Phase 1 / Reliable Ingestion",
    status: "COMPLETED",
    tone: "success",
    body: "GitHub App authentication, webhook signature validation, pull request retrieval, and asynchronous review jobs.",
    milestones: [
      "Webhook HMAC-SHA256 signature verification",
      "Pull request diff retrieval and storage",
      "Asynchronous review job queue"
    ]
  },
  {
    id: "2",
    title: "Phase 2 / Review Pipeline",
    status: "COMPLETED",
    tone: "success",
    body: "Repository context retrieval, skill-guided specialized agents, local LM Studio inference, and review results console.",
    milestones: [
      "Repository Context Engine (budget & line extraction)",
      "Specialized BugDetectionAgent & SecurityReviewAgent",
      "OpenAI-compatible LM Studio inference integration",
      "Review Results API & Console display"
    ]
  },
  {
    id: "3",
    title: "Phase 3 / Verification and Risk Engine",
    status: "COMPLETED",
    tone: "success",
    body: "Independent evidence verification guard, verification audit history, deterministic MERGE/REVIEW/BLOCK scoring, and security hardening.",
    milestones: [
      "Evidence Verification Guard (source match & line-range)",
      "Finding verification persistence & audit log history",
      "Deterministic Risk Engine (MERGE / REVIEW / BLOCK)",
      "Risk explainability timeline & production authorization"
    ]
  },
  {
    id: "4",
    title: "Phase 4 / Evaluation",
    status: "PLANNED",
    tone: "neutral",
    body: "Labelled dataset and empirical comparison of baseline, skill-guided, and verified review conditions.",
    milestones: [
      "Standardized evaluation benchmarks",
      "Unsupported finding rate metrics",
      "Verification loss measurement"
    ]
  },
  {
    id: "5",
    title: "Phase 5 / Hardening & Production Operations",
    status: "PLANNED",
    tone: "neutral",
    body: "Comprehensive secret management, agent sandboxing, end-to-end integration tests, and production deployment documentation.",
    milestones: [
      "GitHub Checks publishing (read-only PR status)",
      "Sandboxed agent execution containers",
      "Automated merging remains strictly out of scope"
    ]
  }
];

export function RoadmapPage() {
  return (
    <div className="space-y-6">
      <header>
        <p className="font-mono text-xs uppercase tracking-[0.22em] text-slate-500">Planning & Delivery</p>
        <h2 className="mt-2 text-3xl font-semibold text-white">Delivery roadmap</h2>
        <p className="mt-1 text-sm text-slate-400">
          Tracking delivered architectural capabilities across milestones. Phases 0 through 3 are fully implemented in the codebase.
        </p>
      </header>
      <div className="grid gap-4">
        {phases.map((phase) => (
          <Card
            key={phase.id}
            title={phase.title}
            action={<Badge tone={phase.tone}>{phase.status}</Badge>}
          >
            <p className="text-sm text-slate-300">{phase.body}</p>
            <ul className="mt-3 space-y-1 border-t border-slate-800/60 pt-3">
              {phase.milestones.map((m) => (
                <li key={m} className="font-mono text-xs text-slate-400 flex items-center gap-2">
                  <span className="text-accent">▪</span>
                  <span>{m}</span>
                </li>
              ))}
            </ul>
          </Card>
        ))}
      </div>
    </div>
  );
}
