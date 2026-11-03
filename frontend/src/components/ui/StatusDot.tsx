import { ComponentStatus } from "../../api/types";

export function StatusDot({ status }: { status: ComponentStatus }) {
  const color = status === "UP" ? "bg-emerald-400" : "bg-rose-400";
  return <span className={`inline-block h-2.5 w-2.5 rounded-full ${color}`} aria-hidden="true" />;
}
