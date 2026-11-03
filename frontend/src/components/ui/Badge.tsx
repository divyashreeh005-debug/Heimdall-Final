import { ReactNode } from "react";

interface BadgeProps {
  children: ReactNode;
  tone?: "neutral" | "success" | "danger" | "warning";
}

const tones: Record<NonNullable<BadgeProps["tone"]>, string> = {
  neutral: "border-slate-700 bg-slate-900 text-slate-300",
  success: "border-emerald-800 bg-emerald-950/40 text-emerald-300",
  danger: "border-rose-900 bg-rose-950/40 text-rose-300",
  warning: "border-amber-800 bg-amber-950/30 text-amber-200"
};

export function Badge({ children, tone = "neutral" }: BadgeProps) {
  return (
    <span className={`inline-flex items-center border px-2 py-1 font-mono text-[11px] font-medium leading-none ${tones[tone]}`}>
      {children}
    </span>
  );
}
