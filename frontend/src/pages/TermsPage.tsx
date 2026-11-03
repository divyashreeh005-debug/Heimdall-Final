import { Card } from "../components/ui/Card";
import { FileCheck, AlertTriangle, Scale } from "lucide-react";

export function TermsPage() {
  return (
    <div className="space-y-7">
      <header className="max-w-3xl">
        <p className="font-mono text-[11px] uppercase tracking-[0.18em] text-slate-500">Governance / Legal</p>
        <h2 className="mt-3 text-3xl font-semibold tracking-tight text-white">Terms and conditions</h2>
        <p className="mt-3 text-sm leading-6 text-slate-400">
          These preliminary terms describe important limits of the HEIMDALL pre-release software. They require review and completion by the software operator before public or commercial use.
        </p>
        <p className="mt-3 font-mono text-xs text-amber-300">Draft for pre-release review. Operator identity, contact details, governing law, and effective date are not yet specified.</p>
      </header>

      <div className="grid gap-4">
        <Card title="Purpose and scope" action={<FileCheck className="h-4 w-4 text-slate-400" />}>
          <div className="space-y-3 text-sm leading-6 text-slate-300">
            <p>HEIMDALL is intended to assist engineering teams with pull request analysis, potential defect identification, evidence verification, and risk assessment.</p>
            <p>Users must have authorization to access and submit any repository, code, or other information processed by the service. Users are responsible for complying with applicable licenses, confidentiality obligations, and organizational policies.</p>
          </div>
        </Card>

        <Card title="Review recommendations are advisory" action={<AlertTriangle className="h-4 w-4 text-amber-300" />}>
          <div className="space-y-3 text-sm leading-6 text-slate-300">
            <p>HEIMDALL output may be incomplete, inaccurate, or unavailable. A finding, verification result, or MERGE, REVIEW, or BLOCK recommendation is not a guarantee of software correctness, security, or operational safety.</p>
            <p>Qualified maintainers must independently inspect changes, run appropriate tests, and make merge and release decisions. HEIMDALL does not replace engineering judgment or required security review.</p>
          </div>
        </Card>

        <Card title="Availability, changes, and liability" action={<Scale className="h-4 w-4 text-slate-400" />}>
          <div className="space-y-3 text-sm leading-6 text-slate-300">
            <p>This pre-release software may change, be interrupted, or contain defects. No service-level commitment, warranty, or compliance certification is represented by this page.</p>
            <p>Any final warranty exclusions, liability limits, dispute process, governing law, and acceptable-use terms must be drafted for the actual operator and reviewed by qualified counsel before launch.</p>
          </div>
        </Card>
      </div>
    </div>
  );
}
