import { useCallback, useEffect, useState } from 'react';
import { ArrowLeft } from 'lucide-react';
import { Link } from 'react-router-dom';
import { fetchSystemHealth } from '../services/healthService';
import { BrandLogo } from '../components/common/BrandLogo';
import { Container } from '../components/common/Container';
import { StatusBadge } from '../components/common/StatusBadge';
import type { HealthResponse } from '../types/health';

type LoadState = 'loading' | 'ready' | 'error';

export function FoundationStatusPage() {
  const [state, setState] = useState<LoadState>('loading');
  const [health, setHealth] = useState<HealthResponse | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const checkHealth = useCallback(async () => {
    setState('loading');
    setErrorMessage(null);
    try {
      const data = await fetchSystemHealth();
      setHealth(data);
      setState('ready');
    } catch (error) {
      setHealth(null);
      setErrorMessage(
        error instanceof Error ? error.message : 'Unable to reach the backend API.'
      );
      setState('error');
    }
  }, []);

  useEffect(() => {
    void checkHealth();
  }, [checkHealth]);

  const apiBadge =
    state === 'loading'
      ? { label: 'Checking', variant: 'neutral' as const }
      : state === 'error'
        ? { label: 'Offline', variant: 'error' as const }
        : health?.status === 'UP'
          ? { label: 'Connected', variant: 'ok' as const }
          : { label: 'Degraded', variant: 'warn' as const };

  const dbBadge =
    state === 'loading'
      ? { label: 'Checking', variant: 'neutral' as const }
      : health?.database.status === 'UP'
        ? { label: `UP (${health.database.product})`, variant: 'ok' as const }
        : { label: 'DOWN', variant: 'error' as const };

  return (
    <div className="min-h-screen bg-canvas">
      <header className="border-b border-line bg-white">
        <Container className="flex h-16 items-center justify-between gap-4">
          <Link to="/" aria-label="Routevya Home">
            <BrandLogo variant="dark" />
          </Link>
          <Link
            to="/"
            className="inline-flex items-center gap-1.5 rounded-lg px-3 py-2 text-sm font-medium text-ink-secondary transition-colors hover:bg-brand-50 hover:text-brand-700"
          >
            <ArrowLeft className="h-4 w-4" aria-hidden="true" />
            Back to Home
          </Link>
        </Container>
      </header>

      <main className="py-10 sm:py-14">
        <Container className="max-w-4xl">
          <section className="rounded-2xl border border-line bg-white p-6 shadow-[var(--shadow-card)] sm:p-8">
            <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
              <div>
                <h1 className="font-display text-2xl font-bold tracking-tight text-ink">
                  System Health Status
                </h1>
                <p className="mt-2 max-w-2xl text-sm leading-6 text-ink-secondary">
                  Diagnostic view preserved from Phase 1 to verify live communication between
                  Routevya Web, the Spring Boot API, and MySQL 8.4.
                </p>
              </div>
              <button
                type="button"
                onClick={() => void checkHealth()}
                disabled={state === 'loading'}
                className="inline-flex shrink-0 cursor-pointer items-center justify-center rounded-xl bg-brand-600 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-brand-700 disabled:cursor-not-allowed disabled:opacity-60"
              >
                {state === 'loading' ? 'Checking...' : 'Refresh Health'}
              </button>
            </div>

            <div className="mt-8 grid gap-4 sm:grid-cols-3">
              <div className="rounded-xl border border-line bg-canvas p-4">
                <p className="text-xs font-semibold uppercase tracking-wide text-ink-muted">
                  Frontend
                </p>
                <div className="mt-2 flex items-center justify-between gap-2">
                  <span className="text-sm font-semibold text-ink">React + Vite</span>
                  <StatusBadge label="Running" variant="ok" />
                </div>
              </div>

              <div className="rounded-xl border border-line bg-canvas p-4">
                <p className="text-xs font-semibold uppercase tracking-wide text-ink-muted">
                  Backend API
                </p>
                <div className="mt-2 flex items-center justify-between gap-2">
                  <span className="text-sm font-semibold text-ink">Spring Boot</span>
                  <StatusBadge label={apiBadge.label} variant={apiBadge.variant} />
                </div>
              </div>

              <div className="rounded-xl border border-line bg-canvas p-4">
                <p className="text-xs font-semibold uppercase tracking-wide text-ink-muted">
                  Database
                </p>
                <div className="mt-2 flex items-center justify-between gap-2">
                  <span className="text-sm font-semibold text-ink">MySQL 8.4</span>
                  <StatusBadge label={dbBadge.label} variant={dbBadge.variant} />
                </div>
              </div>
            </div>

            {errorMessage && (
              <div
                role="alert"
                className="mt-6 rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-800"
              >
                <p className="font-medium">Could not reach GET /api/v1/health</p>
                <p className="mt-1">{errorMessage}</p>
              </div>
            )}

            {health && (
              <div className="mt-6 rounded-xl border border-line bg-canvas p-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="text-xs font-semibold uppercase tracking-wide text-ink-muted">
                    Live Health Payload
                  </p>
                  <StatusBadge
                    label={`Data Mode: ${health.dataMode}`}
                    variant={health.dataMode === 'SAMPLE' ? 'sample' : 'neutral'}
                  />
                </div>
                <pre className="mt-3 overflow-x-auto text-xs leading-5 text-ink-secondary">
                  {JSON.stringify(health, null, 2)}
                </pre>
              </div>
            )}
          </section>
        </Container>
      </main>
    </div>
  );
}
