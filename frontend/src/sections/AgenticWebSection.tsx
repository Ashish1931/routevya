import { CheckCircle2, Clock3, Globe } from 'lucide-react';
import { Container } from '../components/common/Container';
import { StatusBadge } from '../components/common/StatusBadge';

export function AgenticWebSection() {
  return (
    <section id="agentic-web" className="scroll-mt-20 pb-16 sm:pb-20 lg:pb-24">
      <Container>
        <div className="overflow-hidden rounded-3xl border border-brand-800 bg-brand-900 text-white">
          <div className="grid gap-10 p-6 sm:p-10 lg:grid-cols-[1.2fr_0.8fr] lg:items-center lg:p-14">
            <div>
              <div className="inline-flex items-center gap-2 rounded-full border border-white/15 bg-white/10 px-3 py-1 text-xs font-semibold text-amber-200">
                <Globe className="h-3.5 w-3.5" aria-hidden="true" />
                Open Agentic Web Vision
              </div>
              <h2 className="mt-4 font-display text-2xl font-bold tracking-tight text-white sm:text-3xl lg:text-4xl">
                Built for travelers first&mdash;and ready for the agentic web.
              </h2>
              <p className="mt-4 max-w-2xl text-sm leading-7 text-brand-100/90 sm:text-base">
                Routevya is being architected so that both people and user-authorized AI
                assistants can eventually discover routes, compare options, and prepare booking
                drafts using standard open web interfaces—while always keeping final decisions
                and backend validation strictly under human control.
              </p>
              <p className="mt-4 text-xs leading-5 text-brand-100/75">
                Transparency note: Agentic web discovery and AI assistant workflows are{' '}
                <strong className="font-semibold text-white">planned for Phase 5</strong> and
                are not active in this Phase 2 homepage preview.
              </p>
            </div>

            <div className="rounded-2xl border border-white/15 bg-brand-800/70 p-6">
              <p className="text-xs font-semibold uppercase tracking-[0.14em] text-brand-100/80">
                Roadmap Status
              </p>
              <ul className="mt-5 space-y-4 text-sm">
                <li className="flex items-start justify-between gap-3">
                  <span className="flex items-center gap-2.5 text-white">
                    <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-400" aria-hidden="true" />
                    Foundation &amp; Health API
                  </span>
                  <StatusBadge label="Phase 1" variant="ok" />
                </li>
                <li className="flex items-start justify-between gap-3">
                  <span className="flex items-center gap-2.5 text-white">
                    <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-400" aria-hidden="true" />
                    Design System &amp; Homepage
                  </span>
                  <StatusBadge label="Phase 2" variant="brand" />
                </li>
                <li className="flex items-start justify-between gap-3">
                  <span className="flex items-center gap-2.5 text-brand-100/90">
                    <Clock3 className="h-4 w-4 shrink-0 text-amber-300" aria-hidden="true" />
                    Bus Search, Seats &amp; Drafts
                  </span>
                  <StatusBadge label="Planned" variant="sample" />
                </li>
                <li className="flex items-start justify-between gap-3">
                  <span className="flex items-center gap-2.5 text-brand-100/90">
                    <Clock3 className="h-4 w-4 shrink-0 text-amber-300" aria-hidden="true" />
                    Agent Discovery &amp; Tools
                  </span>
                  <StatusBadge label="Planned" variant="sample" />
                </li>
              </ul>
            </div>
          </div>
        </div>
      </Container>
    </section>
  );
}
