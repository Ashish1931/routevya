interface SectionHeadingProps {
  eyebrow?: string;
  title: string;
  description?: string;
  align?: 'left' | 'center';
}

export function SectionHeading({
  eyebrow,
  title,
  description,
  align = 'left',
}: SectionHeadingProps) {
  const alignClass = align === 'center' ? 'mx-auto text-center max-w-2xl' : 'max-w-2xl';

  return (
    <div className={alignClass}>
      {eyebrow && (
        <p className="text-xs font-semibold uppercase tracking-[0.14em] text-brand-600">
          {eyebrow}
        </p>
      )}
      <h2 className="mt-2.5 text-2xl font-bold tracking-tight text-ink sm:text-3xl lg:text-[2.15rem] lg:leading-tight">
        {title}
      </h2>
      {description && (
        <p className="mt-3 text-base leading-7 text-ink-secondary">{description}</p>
      )}
    </div>
  );
}
