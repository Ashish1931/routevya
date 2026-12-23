interface BrandLogoProps {
  variant?: 'dark' | 'light';
  showTagline?: boolean;
}

/**
 * Custom geometric Routevya mark: a stylized flowing highway curve
 * inside a rounded badge, paired with the Routevya display wordmark.
 */
export function BrandLogo({ variant = 'dark', showTagline = false }: BrandLogoProps) {
  const isLight = variant === 'light';

  return (
    <span className="inline-flex items-center gap-2.5 select-none">
      <svg
        width="34"
        height="34"
        viewBox="0 0 36 36"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        aria-hidden="true"
        className="shrink-0"
      >
        <rect
          width="36"
          height="36"
          rx="10"
          fill={isLight ? '#FFFFFF' : '#0F4C5C'}
        />
        <path
          d="M11 26C11 19.5 16.5 19.5 18 14.5C19.2 10.6 22.8 10 25 10"
          stroke={isLight ? '#0F4C5C' : '#FFFFFF'}
          strokeWidth="2.8"
          strokeLinecap="round"
        />
        <circle cx="11" cy="26" r="2.2" fill="#F59E0B" />
        <circle cx="25" cy="10" r="2.2" fill={isLight ? '#0F4C5C' : '#FFFFFF'} />
      </svg>
      <span className="flex flex-col leading-none">
        <span
          className={`font-display text-xl font-bold tracking-tight ${
            isLight ? 'text-white' : 'text-ink'
          }`}
        >
          Routevya
        </span>
        {showTagline && (
          <span
            className={`mt-0.5 text-[11px] font-medium ${
              isLight ? 'text-brand-100/90' : 'text-ink-muted'
            }`}
          >
            Every intercity route, made effortless.
          </span>
        )}
      </span>
    </span>
  );
}
