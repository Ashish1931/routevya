export interface NavLinkItem {
  label: string;
  href: string;
}

export const NAV_LINKS: readonly NavLinkItem[] = [
  { label: 'Home', href: '#top' },
  { label: 'Popular Routes', href: '#routes' },
  { label: 'How It Works', href: '#how-it-works' },
  { label: 'About', href: '#agentic-web' },
  { label: 'Contact', href: '#footer' },
];

export interface FeatureItem {
  id: string;
  title: string;
  description: string;
  icon: 'compass' | 'layers' | 'shield' | 'sparkles';
}

export const WHY_ROUTEVYA_ITEMS: readonly FeatureItem[] = [
  {
    id: 'discovery',
    title: 'Clear route discovery',
    description:
      'Designed to help travelers find practical intercity corridors quickly without clutter or distracting banners.',
    icon: 'compass',
  },
  {
    id: 'comparison',
    title: 'Side-by-side comparison',
    description:
      'Upcoming search views will let you compare bus types, timings, amenities, and seat availability transparently.',
    icon: 'layers',
  },
  {
    id: 'preparation',
    title: 'Thoughtful booking drafts',
    description:
      'Review seats, passenger details, and fare breakdowns as a draft before any final confirmation step.',
    icon: 'shield',
  },
  {
    id: 'open-web',
    title: 'Built for the open web',
    description:
      'Architected around reliable APIs so both people and future web agents can interact safely with explicit consent.',
    icon: 'sparkles',
  },
];

export interface StepItem {
  number: string;
  title: string;
  description: string;
}

export const HOW_IT_WORKS_STEPS: readonly StepItem[] = [
  {
    number: '01',
    title: 'Search your route',
    description: 'Choose your departure city, destination, and journey date in a clean, focused search panel.',
  },
  {
    number: '02',
    title: 'Explore available buses',
    description: 'Once live inventory is connected in Phase 3, compare schedules, bus types, and seat maps.',
  },
  {
    number: '03',
    title: 'Prepare your booking',
    description: 'Select seats and review passenger details as a booking draft before confirming any reservation.',
  },
];
