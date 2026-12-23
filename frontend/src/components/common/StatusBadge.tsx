interface StatusBadgeProps {
  label: string;
  variant: 'ok' | 'warn' | 'error' | 'neutral' | 'brand' | 'sample';
}

const VARIANT_CLASSES: Record<StatusBadgeProps['variant'], string> = {
  ok: 'bg-emerald-50 text-emerald-700 ring-emerald-200',
  warn: 'bg-amber-50 text-amber-800 ring-amber-200',
  error: 'bg-rose-50 text-rose-700 ring-rose-200',
  neutral: 'bg-slate-100 text-slate-700 ring-slate-200',
  brand: 'bg-brand-50 text-brand-700 ring-brand-200',
  sample: 'bg-accent-50 text-accent-600 ring-accent-400/40',
};

export function StatusBadge({ label, variant }: StatusBadgeProps) {
  return (
    <span
      className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ring-1 ring-inset ${VARIANT_CLASSES[variant]}`}
    >
      {label}
    </span>
  );
}
