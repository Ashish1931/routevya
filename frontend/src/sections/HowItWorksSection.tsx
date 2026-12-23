import { Container } from '../components/common/Container';
import { SectionHeading } from '../components/common/SectionHeading';
import { HOW_IT_WORKS_STEPS } from '../constants/navigation';

export function HowItWorksSection() {
  return (
    <section id="how-it-works" className="scroll-mt-20 py-16 sm:py-20 lg:py-24">
      <Container>
        <SectionHeading
          eyebrow="How It Works"
          title="Three clear steps from route idea to booking draft"
          description="Live search, seat selection, and backend booking drafts are scheduled for Phases 3 and 4. Here is the flow Routevya is designed around."
        />

        <div className="mt-12 grid grid-cols-1 gap-6 md:grid-cols-3">
          {HOW_IT_WORKS_STEPS.map((step) => (
            <div
              key={step.number}
              className="relative rounded-2xl border border-line bg-white p-6 shadow-[var(--shadow-card)] sm:p-7"
            >
              <span className="font-display text-3xl font-extrabold tracking-tight text-brand-200">
                {step.number}
              </span>
              <h3 className="mt-4 font-display text-lg font-bold text-ink">{step.title}</h3>
              <p className="mt-2 text-sm leading-6 text-ink-secondary">{step.description}</p>
            </div>
          ))}
        </div>
      </Container>
    </section>
  );
}
