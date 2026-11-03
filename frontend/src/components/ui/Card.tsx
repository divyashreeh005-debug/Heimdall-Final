import { ReactNode } from "react";

interface CardProps {
  title: string;
  action?: ReactNode;
  children: ReactNode;
}

export function Card({ title, action, children }: CardProps) {
  return (
    <section className="border border-slate-800 bg-ink-900 p-5 md:p-6">
      <div className="mb-5 flex items-center justify-between gap-3 border-b border-slate-800 pb-3">
        <h2 className="text-xs font-semibold uppercase tracking-[0.15em] text-slate-400">{title}</h2>
        {action}
      </div>
      {children}
    </section>
  );
}
