export interface SearchFormValues {
  origin: string;
  destination: string;
  journeyDate: string;
}

export interface SampleRoute {
  id: string;
  origin: string;
  destination: string;
  corridorLabel: string;
  summary: string;
  approximateDistanceKm: number;
  imageSrc: string;
  imageAlt: string;
}
