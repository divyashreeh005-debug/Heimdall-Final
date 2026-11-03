import { Card } from "../components/ui/Card";
import { Shield, Database, KeyRound, Cpu } from "lucide-react";

export function PrivacyPage() {
  return (
    <div className="space-y-7">
      <header className="max-w-3xl">
        <p className="font-mono text-[11px] uppercase tracking-[0.18em] text-slate-500">Governance / Legal</p>
        <h2 className="mt-3 text-3xl font-semibold tracking-tight text-white">Privacy policy</h2>
        <p className="mt-3 text-sm leading-6 text-slate-400">
          This pre-release policy describes the categories of information HEIMDALL is designed to process. It is not a substitute for a deployment-specific data inventory or legal review.
        </p>
        <p className="mt-3 font-mono text-xs text-amber-300">Draft for pre-release review. Effective date and operator contact details must be added before public launch.</p>
      </header>

      <div className="grid gap-4">
        <Card title="Information processed" action={<Database className="h-4 w-4 text-slate-400" />}>
          <div className="space-y-3 text-sm leading-6 text-slate-300">
            <p>Depending on enabled features and configuration, HEIMDALL may process GitHub account and installation identifiers, repository names, pull request metadata, commit identifiers, changed file paths, code diffs, review findings, verification results, risk assessments, and operational logs.</p>
            <p>The exact information collected must be confirmed against the deployed GitHub App permissions, backend configuration, database schema, and logging configuration.</p>
          </div>
        </Card>

        <Card title="Purpose and retention" action={<Shield className="h-4 w-4 text-slate-400" />}>
          <div className="space-y-3 text-sm leading-6 text-slate-300">
            <p>Information is intended to support pull request analysis, evidence verification, risk assessment, troubleshooting, and audit history.</p>
            <p>Retention periods, deletion procedures, backups, and any organization-specific retention controls have not yet been finalized in this pre-release build. Do not connect repositories containing information you are not authorized to process.</p>
          </div>
        </Card>

        <Card title="GitHub access and credentials" action={<KeyRound className="h-4 w-4 text-slate-400" />}>
          <div className="space-y-3 text-sm leading-6 text-slate-300">
            <p>GitHub access is mediated by a GitHub App installation and its granted permissions. Administrators should review the permissions displayed by GitHub before installing the app and may remove the installation through GitHub.</p>
            <p>Never place private keys, API tokens, webhook secrets, or other credentials in frontend source code, public repositories, screenshots, or client-side environment variables.</p>
          </div>
        </Card>

        <Card title="AI processing and external services" action={<Cpu className="h-4 w-4 text-slate-400" />}>
          <div className="space-y-3 text-sm leading-6 text-slate-300">
            <p>Review analysis may send selected repository context to the configured model runtime. A local LM Studio deployment and a hosted model endpoint have different data-handling characteristics.</p>
            <p>Before production use, the operator must document the configured model provider, processing location, provider retention and training terms, network destinations, and whether prompts or outputs leave the operator-controlled environment.</p>
          </div>
        </Card>
      </div>
    </div>
  );
}
