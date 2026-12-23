import { useEffect, useState, type FormEvent } from 'react';
import { ArrowLeftRight, Calendar, Info, MapPin, Search } from 'lucide-react';
import { Link } from 'react-router-dom';
import { Button } from '../common/Button';
import { SAMPLE_CITIES } from '../../constants/routes';
import type { SearchFormValues } from '../../types/search';

interface BusSearchFormProps {
  values: SearchFormValues;
  onChange: (next: SearchFormValues) => void;
  resetSignal?: number;
}

interface FormErrors {
  origin?: string;
  destination?: string;
  journeyDate?: string;
}

function getTodayIso(): string {
  const now = new Date();
  const offsetMs = now.getTimezoneOffset() * 60_000;
  return new Date(now.getTime() - offsetMs).toISOString().slice(0, 10);
}

export function BusSearchForm({ values, onChange, resetSignal = 0 }: BusSearchFormProps) {
  const [errors, setErrors] = useState<FormErrors>({});
  const [submittedPreview, setSubmittedPreview] = useState<SearchFormValues | null>(null);

  useEffect(() => {
    if (resetSignal > 0) {
      setErrors({});
      setSubmittedPreview(null);
    }
  }, [resetSignal]);

  const today = getTodayIso();

  const validate = (current: SearchFormValues): FormErrors => {
    const nextErrors: FormErrors = {};
    const origin = current.origin.trim();
    const destination = current.destination.trim();

    if (!origin) {
      nextErrors.origin = 'Enter a departure city.';
    }
    if (!destination) {
      nextErrors.destination = 'Enter a destination city.';
    } else if (origin && origin.toLowerCase() === destination.toLowerCase()) {
      nextErrors.destination = 'Destination must be different from departure city.';
    }
    if (!current.journeyDate) {
      nextErrors.journeyDate = 'Select a journey date.';
    } else if (current.journeyDate < today) {
      nextErrors.journeyDate = 'Journey date cannot be in the past.';
    }
    return nextErrors;
  };

  const handleSwap = () => {
    onChange({
      ...values,
      origin: values.destination,
      destination: values.origin,
    });
    setErrors({});
    setSubmittedPreview(null);
  };

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const nextErrors = validate(values);
    setErrors(nextErrors);

    if (Object.keys(nextErrors).length > 0) {
      setSubmittedPreview(null);
      return;
    }

    setSubmittedPreview({
      origin: values.origin.trim(),
      destination: values.destination.trim(),
      journeyDate: values.journeyDate,
    });
  };

  const updateField = (field: keyof SearchFormValues, value: string) => {
    onChange({ ...values, [field]: value });
    if (errors[field]) {
      setErrors((prev) => ({ ...prev, [field]: undefined }));
    }
    if (submittedPreview) {
      setSubmittedPreview(null);
    }
  };

  return (
    <div id="search" className="scroll-mt-24">
      <form
        onSubmit={handleSubmit}
        noValidate
        className="rounded-2xl border border-white/60 bg-white p-4 shadow-[var(--shadow-search)] sm:p-5 lg:p-6"
        aria-label="Search intercity buses"
      >
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
          <p className="text-xs font-semibold uppercase tracking-[0.12em] text-ink-muted">
            Plan your journey
          </p>
          <span className="inline-flex items-center gap-1.5 rounded-full bg-accent-50 px-2.5 py-1 text-xs font-medium text-accent-600 ring-1 ring-inset ring-accent-400/35">
            <Info className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
            Search preview &middot; live buses coming in Phase 3
          </span>
        </div>

        <div className="grid grid-cols-1 gap-3 lg:grid-cols-[1fr_auto_1fr_0.9fr_auto] lg:items-start">
          {/* Origin */}
          <div>
            <label
              htmlFor="search-origin"
              className="mb-1.5 block text-xs font-semibold text-ink-secondary"
            >
              From
            </label>
            <div className="relative">
              <MapPin
                className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-brand-600"
                aria-hidden="true"
              />
              <input
                id="search-origin"
                name="origin"
                type="text"
                list="routevya-cities"
                value={values.origin}
                onChange={(e) => updateField('origin', e.target.value)}
                placeholder="e.g., Pune"
                aria-invalid={Boolean(errors.origin)}
                aria-describedby={errors.origin ? 'origin-error' : undefined}
                className={`min-h-12 w-full rounded-xl border bg-canvas/60 pl-10 pr-3.5 text-sm font-medium text-ink placeholder:text-ink-muted/80 focus:bg-white focus:outline-none focus:ring-2 ${
                  errors.origin
                    ? 'border-rose-400 focus:border-rose-500 focus:ring-rose-200'
                    : 'border-line-strong focus:border-brand-500 focus:ring-brand-100'
                }`}
              />
            </div>
            {errors.origin && (
              <p id="origin-error" role="alert" className="mt-1.5 text-xs font-medium text-rose-700">
                {errors.origin}
              </p>
            )}
          </div>

          {/* Swap Button */}
          <div className="flex justify-center lg:pt-6">
            <button
              type="button"
              onClick={handleSwap}
              aria-label="Swap departure and destination cities"
              title="Swap cities"
              className="inline-flex h-11 w-11 cursor-pointer items-center justify-center rounded-full border border-line-strong bg-white text-brand-700 shadow-xs transition hover:border-brand-500 hover:bg-brand-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-500 lg:h-12 lg:w-12"
            >
              <ArrowLeftRight className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>

          {/* Destination */}
          <div>
            <label
              htmlFor="search-destination"
              className="mb-1.5 block text-xs font-semibold text-ink-secondary"
            >
              To
            </label>
            <div className="relative">
              <MapPin
                className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-accent-500"
                aria-hidden="true"
              />
              <input
                id="search-destination"
                name="destination"
                type="text"
                list="routevya-cities"
                value={values.destination}
                onChange={(e) => updateField('destination', e.target.value)}
                placeholder="e.g., Mumbai"
                aria-invalid={Boolean(errors.destination)}
                aria-describedby={errors.destination ? 'destination-error' : undefined}
                className={`min-h-12 w-full rounded-xl border bg-canvas/60 pl-10 pr-3.5 text-sm font-medium text-ink placeholder:text-ink-muted/80 focus:bg-white focus:outline-none focus:ring-2 ${
                  errors.destination
                    ? 'border-rose-400 focus:border-rose-500 focus:ring-rose-200'
                    : 'border-line-strong focus:border-brand-500 focus:ring-brand-100'
                }`}
              />
            </div>
            {errors.destination && (
              <p
                id="destination-error"
                role="alert"
                className="mt-1.5 text-xs font-medium text-rose-700"
              >
                {errors.destination}
              </p>
            )}
          </div>

          {/* Journey Date */}
          <div>
            <label
              htmlFor="search-date"
              className="mb-1.5 block text-xs font-semibold text-ink-secondary"
            >
              Journey date
            </label>
            <div className="relative">
              <Calendar
                className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-brand-600"
                aria-hidden="true"
              />
              <input
                id="search-date"
                name="journeyDate"
                type="date"
                min={today}
                value={values.journeyDate}
                onChange={(e) => updateField('journeyDate', e.target.value)}
                aria-invalid={Boolean(errors.journeyDate)}
                aria-describedby={errors.journeyDate ? 'date-error' : undefined}
                className={`min-h-12 w-full rounded-xl border bg-canvas/60 pl-10 pr-3 text-sm font-medium text-ink focus:bg-white focus:outline-none focus:ring-2 ${
                  errors.journeyDate
                    ? 'border-rose-400 focus:border-rose-500 focus:ring-rose-200'
                    : 'border-line-strong focus:border-brand-500 focus:ring-brand-100'
                }`}
              />
            </div>
            {errors.journeyDate && (
              <p id="date-error" role="alert" className="mt-1.5 text-xs font-medium text-rose-700">
                {errors.journeyDate}
              </p>
            )}
          </div>

          {/* Submit */}
          <div className="lg:pt-6">
            <Button type="submit" size="lg" className="min-h-12 w-full whitespace-nowrap lg:w-auto">
              <Search className="h-4 w-4" aria-hidden="true" />
              Search Buses
            </Button>
          </div>
        </div>

        <datalist id="routevya-cities">
          {SAMPLE_CITIES.map((city) => (
            <option key={city} value={city} />
          ))}
        </datalist>

        {submittedPreview && (
          <div
            role="status"
            aria-live="polite"
            className="mt-4 flex flex-col gap-2 rounded-xl border border-brand-200 bg-brand-50 px-4 py-3.5 text-sm text-brand-900 sm:flex-row sm:items-center sm:justify-between"
          >
            <div>
              <p className="font-semibold">
                Preview captured: {submittedPreview.origin} &rarr; {submittedPreview.destination}{' '}
                on {submittedPreview.journeyDate}
              </p>
              <p className="mt-0.5 text-xs leading-5 text-brand-800">
                Live bus schedules, fares, and seat inventory are not connected yet in Phase 2.
                Real database-backed search APIs will be added in Phase 3—no placeholder prices
                or fake departures are shown.
              </p>
            </div>
            <Link
              to="/status"
              className="shrink-0 text-xs font-semibold text-brand-700 underline underline-offset-4 hover:text-brand-900"
            >
              View API status
            </Link>
          </div>
        )}
      </form>
    </div>
  );
}
