import heroExpresswayImg from '../assets/hero-expressway.jpg';
import { Container } from '../components/common/Container';
import { BusSearchForm } from '../components/forms/BusSearchForm';
import type { SearchFormValues } from '../types/search';

interface HeroSectionProps {
  searchValues: SearchFormValues;
  onSearchChange: (next: SearchFormValues) => void;
  searchResetSignal?: number;
}

export function HeroSection({
  searchValues,
  onSearchChange,
  searchResetSignal = 0,
}: HeroSectionProps) {
  return (
    <section className="relative overflow-hidden bg-brand-900">
      <img
        src={heroExpresswayImg}
        alt="Modern touring coach curving along a misty Western Ghats expressway at golden hour"
        className="absolute inset-0 h-full w-full object-cover object-[70%_center] sm:object-center"
      />
      <div
        aria-hidden="true"
        className="absolute inset-0 bg-gradient-to-r from-brand-900/92 via-brand-900/72 to-brand-900/28"
      />
      <div
        aria-hidden="true"
        className="absolute inset-0 bg-gradient-to-t from-brand-900/80 via-transparent to-brand-900/35"
      />

      <Container className="relative z-10 pb-12 pt-14 sm:pb-16 sm:pt-20 lg:pb-20 lg:pt-24">
        <div className="max-w-2xl">
          <p className="inline-flex items-center rounded-full border border-white/25 bg-white/10 px-3.5 py-1 text-xs font-semibold tracking-wide text-amber-200 backdrop-blur-xs">
            Intercity Bus Travel &middot; Open Agentic Web
          </p>
          <h1 className="mt-5 font-display text-3xl font-extrabold tracking-tight text-white sm:text-5xl lg:text-[3.4rem] lg:leading-[1.08]">
            Your journey starts with the right route.
          </h1>
          <p className="mt-4 max-w-xl text-base leading-7 text-slate-100/90 sm:text-lg">
            Every intercity route, made effortless. Routevya is designed to help travelers
            discover routes, compare buses clearly, and prepare bookings with confidence.
          </p>
        </div>

        <div className="mt-8 sm:mt-10 lg:mt-12">
          <BusSearchForm
            values={searchValues}
            onChange={onSearchChange}
            resetSignal={searchResetSignal}
          />
        </div>
      </Container>
    </section>
  );
}
