import { Compass, Layers, ShieldCheck, Sparkles, type LucideIcon } from 'lucide-react';
import { Container } from '../components/common/Container';
import { SectionHeading } from '../components/common/SectionHeading';
import { WHY_ROUTEVYA_ITEMS, type FeatureItem } from '../constants/navigation';

const ICON_MAP: Record<FeatureItem['icon'], LucideIcon> = {
  compass: Compass,
  layers: Layers,
  shield: ShieldCheck,
  sparkles: Sparkles,
};

export function WhyRoutevyaSection() {
  return (
    <section className="border-y border-line bg-white py-16 sm:py-20 lg:py-24">
      <Container>
        <SectionHeading
          eyebrow="Why Routevya"
          title="Designed for calm, transparent bus planning"
          description="Built with reliability and clarity ahead of hype—no inflated claims, hidden steps, or fabricated availability."
          align="center"
        />

        <div className="mt-12 grid grid-cols-1 gap-6 sm:grid-cols-2 lg:grid-cols-4">
          {WHY_ROUTEVYA_ITEMS.map((item) => {
            const Icon = ICON_MAP[item.icon];
            return (
              <div
                key={item.id}
                className="rounded-2xl border border-line bg-canvas/70 p-6 transition-colors hover:border-brand-200 hover:bg-brand-50/40"
              >
                <div className="inline-flex h-11 w-11 items-center justify-center rounded-xl bg-brand-50 text-brand-700 ring-1 ring-inset ring-brand-200/80">
                  <Icon className="h-5 w-5" aria-hidden="true" />
                </div>
                <h3 className="mt-4 font-display text-base font-bold text-ink">{item.title}</h3>
                <p className="mt-2 text-sm leading-6 text-ink-secondary">{item.description}</p>
              </div>
            );
          })}
        </div>
      </Container>
    </section>
  );
}
