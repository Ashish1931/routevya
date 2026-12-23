import puneMumbaiImg from '../assets/route-pune-mumbai.jpg';
import mumbaiPuneImg from '../assets/route-mumbai-pune.jpg';
import puneGoaImg from '../assets/route-pune-goa.jpg';
import puneBengaluruImg from '../assets/route-pune-bengaluru.jpg';
import type { SampleRoute } from '../types/search';

export const SAMPLE_CITIES: readonly string[] = [
  'Pune',
  'Mumbai',
  'Goa',
  'Bengaluru',
  'Nashik',
  'Kolhapur',
  'Hyderabad',
  'Satara',
];

/**
 * Illustrative demonstration corridors only.
 * Live bus schedules, operators, fares, and seat availability are NOT connected in Phase 2.
 */
export const SAMPLE_ROUTES: readonly SampleRoute[] = [
  {
    id: 'pune-mumbai',
    origin: 'Pune',
    destination: 'Mumbai',
    corridorLabel: 'Expressway Corridor',
    summary: 'Scenic Western Ghats highway corridor connecting Maharashtra’s tech and financial hubs.',
    approximateDistanceKm: 150,
    imageSrc: puneMumbaiImg,
    imageAlt: 'Misty expressway winding through green Western Ghats hills at morning light',
  },
  {
    id: 'mumbai-pune',
    origin: 'Mumbai',
    destination: 'Pune',
    corridorLabel: 'Return Corridor',
    summary: 'Popular return intercity stretch ideal for weekend getaways and weekday commutes.',
    approximateDistanceKm: 150,
    imageSrc: mumbaiPuneImg,
    imageAlt: 'Mumbai coastal skyline glowing gently across a calm bay at dusk',
  },
  {
    id: 'pune-goa',
    origin: 'Pune',
    destination: 'Goa',
    corridorLabel: 'Coastal Corridor',
    summary: 'Overnight and scenic route linking the Deccan plateau to Goa’s palm-lined coast.',
    approximateDistanceKm: 450,
    imageSrc: puneGoaImg,
    imageAlt: 'Palm-lined coastal highway overlooking calm turquoise sea in Goa',
  },
  {
    id: 'pune-bengaluru',
    origin: 'Pune',
    destination: 'Bengaluru',
    corridorLabel: 'Southern Highway',
    summary: 'Long-distance corridor across Maharashtra and Karnataka connecting major IT cities.',
    approximateDistanceKm: 840,
    imageSrc: puneBengaluruImg,
    imageAlt: 'Wide interstate highway crossing Deccan plateau hills toward a sunrise horizon',
  },
];
