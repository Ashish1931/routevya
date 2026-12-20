import { useCallback, useEffect, useState } from 'react';
import { fetchSystemHealth } from '../services/healthService';
import { StatusBadge } from '../components/StatusBadge';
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

  const appTitle = import.meta.env.VITE_APP_TITLE || 'Intercity Bus Booking Platform';

  return (
    <div className="min-h-screen bg-slate-50">
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex max-w-4xl items-center justify-between px-4 py-4 sm:px-6">
          <div>
            <p className="text-sm font-semibold tracking-tight text-slate-900">{appTitle}</p>
            <p className="text-xs text-slate-500">Phase 1 &mdash; Foundation Environment</p>
          </div>
          <StatusBadge label="Working Brand Pending" variant="neutral" />
        </div>
      </header>

      <main className="mx-auto max-w-4xl px-4 py-10 sm:px-6">
        <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-xs sm:p-8">
          <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
            <div>
              <h1 className="text-2xl font-semibold tracking-tight text-slate-900">
                Platform Foundation Ready
              </h1>
              <p className="mt-2 max-w-2xl text-sm leading-6 text-slate-600">
                This temporary Phase 1 status view verifies live communication between the
                React frontend, the Spring Boot API, and MySQL 8.4 before Phase 2 visual
                design and public branding are applied.
              </p>
            </div>
            <button
              type="button"
              onClick={() => void checkHealth()}
              disabled={state === 'loading'}
              className="inline-flex shrink-0 items-center justify-center rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white transition hover:bg-slate-800 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {state === 'loading' ? 'Checking...' : 'Refresh Health'}
            </button>
          </div>

          <div className="mt-8 grid gap-4 sm:grid-cols-3">
            <div className="rounded-lg border border-slate-200 bg-slate-50 p-4">
              <p className="text-xs font-medium uppercase tracking-wide text-slate-500">
                Frontend
              </p>
              <div className="mt-2 flex items-center justify-between gap-2">
                <span className="text-sm font-semibold text-slate-900">React + Vite</span>
                <StatusBadge label="Running" variant="ok" />
              </div>
            </div>

            <div className="rounded-lg border border-slate-200 bg-slate-50 p-4">
              <p className="text-xs font-medium uppercase tracking-wide text-slate-500">
                Backend API
              </p>
              <div className="mt-2 flex items-center justify-between gap-2">
                <span className="text-sm font-semibold text-slate-900">Spring Boot</span>
                <StatusBadge label={apiBadge.label} variant={apiBadge.variant} />
              </div>
            </div>

            <div className="rounded-lg border border-slate-200 bg-slate-50 p-4">
              <p className="text-xs font-medium uppercase tracking-wide text-slate-500">
                Database
              </p>
              <div className="mt-2 flex items-center justify-between gap-2">
                <span className="text-sm font-semibold text-slate-900">MySQL 8.4</span>
                <StatusBadge label={dbBadge.label} variant={dbBadge.variant} />
              </div>
            </div>
          </div>

          {errorMessage && (
            <div
              role="alert"
              className="mt-6 rounded-lg border border-rose-200 bg-rose-50 p-4 text-sm text-rose-800"
            >
              <p className="font-medium">Could not reach GET /api/v1/health</p>
              <p className="mt-1">{errorMessage}</p>
            </div>
          )}

          {health && (
            <div className="mt-6 rounded-lg border border-slate-200 bg-slate-50 p-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <p className="text-xs font-medium uppercase tracking-wide text-slate-500">
                  Live Health Payload
                </p>
                <StatusBadge
                  label={`Data Mode: ${health.dataMode}`}
                  variant={health.dataMode === 'SAMPLE' ? 'warn' : 'neutral'}
                />
              </div>
              <pre className="mt-3 overflow-x-auto text-xs leading-5 text-slate-700">
                {JSON.stringify(health, null, 2)}
              </pre>
            </div>
          )}
        </section>
      </main>
    </div>
  );
}
