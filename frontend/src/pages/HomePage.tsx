import { useState } from 'react';
import { SiteLayout } from '../components/layout/SiteLayout';
import { HeroSection } from '../sections/HeroSection';
import { PopularRoutesSection } from '../sections/PopularRoutesSection';
import { WhyRoutevyaSection } from '../sections/WhyRoutevyaSection';
import { HowItWorksSection } from '../sections/HowItWorksSection';
import { AgenticWebSection } from '../sections/AgenticWebSection';
import type { SampleRoute, SearchFormValues } from '../types/search';

function getTomorrowIso(): string {
  const date = new Date();
  date.setDate(date.getDate() + 1);
  const offsetMs = date.getTimezoneOffset() * 60_000;
  return new Date(date.getTime() - offsetMs).toISOString().slice(0, 10);
}

export function HomePage() {
  const [searchValues, setSearchValues] = useState<SearchFormValues>({
    origin: 'Pune',
    destination: 'Mumbai',
    journeyDate: getTomorrowIso(),
  });
  const [searchResetSignal, setSearchResetSignal] = useState(0);

  const handleSelectRoute = (route: SampleRoute) => {
    setSearchValues((prev) => ({
      ...prev,
      origin: route.origin,
      destination: route.destination,
    }));
    setSearchResetSignal((count) => count + 1);

    const target = document.getElementById('search');
    if (target) {
      target.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }
  };

  return (
    <SiteLayout>
      <HeroSection
        searchValues={searchValues}
        onSearchChange={setSearchValues}
        searchResetSignal={searchResetSignal}
      />
      <PopularRoutesSection onSelectRoute={handleSelectRoute} />
      <WhyRoutevyaSection />
      <HowItWorksSection />
      <AgenticWebSection />
    </SiteLayout>
  );
}
