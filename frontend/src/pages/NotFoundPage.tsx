import { Link } from 'react-router-dom';
import { BrandLogo } from '../components/common/BrandLogo';

export function NotFoundPage() {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center bg-canvas px-4">
      <div className="max-w-md rounded-2xl border border-line bg-white p-8 text-center shadow-[var(--shadow-card)]">
        <div className="flex justify-center">
          <BrandLogo variant="dark" />
        </div>
        <p className="mt-6 text-xs font-semibold uppercase tracking-[0.14em] text-brand-600">
          404 &middot; Route Not Found
        </p>
        <h1 className="mt-2 font-display text-2xl font-bold text-ink">Page not found</h1>
        <p className="mt-2 text-sm leading-6 text-ink-secondary">
          The page you requested does not exist yet in this Routevya preview.
        </p>
        <Link
          to="/"
          className="mt-6 inline-flex min-h-11 items-center justify-center rounded-xl bg-brand-600 px-5 text-sm font-semibold text-white transition hover:bg-brand-700"
        >
          Return to Homepage
        </Link>
      </div>
    </div>
  );
}
