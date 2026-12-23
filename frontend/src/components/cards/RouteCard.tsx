import { ArrowRight } from 'lucide-react';
import { StatusBadge } from '../common/StatusBadge';
import type { SampleRoute } from '../../types/search';

interface RouteCardProps {
  route: SampleRoute;
  onSelect: (route: SampleRoute) => void;
}

export function RouteCard({ route, onSelect }: RouteCardProps) {
  return (
    <article className="group flex flex-col overflow-hidden rounded-2xl border border-line bg-white shadow-[var(--shadow-card)] transition-all duration-200 hover:-translate-y-0.5 hover:border-brand-200">
      <div className="relative aspect-[4/3] overflow-hidden bg-brand-900">
        <img
          src={route.imageSrc}
          alt={route.imageAlt}
          loading="lazy"
          className="h-full w-full object-cover transition-transform duration-500 group-hover:scale-[1.03]"
        />
        <div className="absolute inset-0 bg-gradient-to-t from-brand-900/55 via-transparent to-transparent" />
        <div className="absolute left-3 top-3">
          <StatusBadge label="Sample route" variant="sample" />
        </div>
        <span className="absolute bottom-3 left-3 rounded-full bg-brand-900/80 px-2.5 py-1 text-xs font-medium text-white ring-1 ring-inset ring-white/20 backdrop-blur-xs">
          {route.corridorLabel}
        </span>
      </div>

      <div className="flex flex-1 flex-col p-5">
        <div className="flex items-center gap-2 font-display text-lg font-bold tracking-tight text-ink">
          <span>{route.origin}</span>
          <ArrowRight className="h-4 w-4 shrink-0 text-brand-600" aria-hidden="true" />
          <span>{route.destination}</span>
        </div>

        <p className="mt-2 flex-1 text-sm leading-6 text-ink-secondary">{route.summary}</p>

        <div className="mt-4 flex items-center justify-between gap-3 border-t border-line pt-4">
          <span className="text-xs font-medium text-ink-muted">
            ~{route.approximateDistanceKm} km &middot; no live fare
          </span>
          <button
            type="button"
            onClick={() => onSelect(route)}
            className="inline-flex cursor-pointer items-center gap-1.5 rounded-lg px-2.5 py-1.5 text-xs font-semibold text-brand-700 transition-colors hover:bg-brand-50 hover:text-brand-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500"
          >
            Fill search
            <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
        </div>
      </div>
    </article>
  );
}
