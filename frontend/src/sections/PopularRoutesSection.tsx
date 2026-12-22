import { Container } from '../components/common/Container';
import { SectionHeading } from '../components/common/SectionHeading';
import { RouteCard } from '../components/cards/RouteCard';
import { SAMPLE_ROUTES } from '../constants/routes';
import type { SampleRoute } from '../types/search';

interface PopularRoutesSectionProps {
  onSelectRoute: (route: SampleRoute) => void;
}

export function PopularRoutesSection({ onSelectRoute }: PopularRoutesSectionProps) {
  return (
    <section id="routes" className="scroll-mt-20 py-16 sm:py-20 lg:py-24">
      <Container>
        <div className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
          <SectionHeading
            eyebrow="Sample Corridors"
            title="Popular intercity routes"
            description="Illustrative corridors used to demonstrate Routevya's route discovery experience. Live schedules, fares, and operator availability will connect in Phase 3."
          />
          <p className="shrink-0 text-xs font-medium text-ink-muted">
            Select any card to pre-fill the search form
          </p>
        </div>

        <div className="mt-10 grid grid-cols-1 gap-6 sm:grid-cols-2 lg:grid-cols-4">
          {SAMPLE_ROUTES.map((route) => (
            <RouteCard key={route.id} route={route} onSelect={onSelectRoute} />
          ))}
        </div>
      </Container>
    </section>
  );
}
