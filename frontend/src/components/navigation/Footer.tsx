import { Link } from 'react-router-dom';
import { BrandLogo } from '../common/BrandLogo';
import { Container } from '../common/Container';

export function Footer() {
  return (
    <footer id="footer" className="border-t border-brand-800 bg-brand-900 text-brand-100">
      <Container className="py-12 sm:py-16">
        <div className="grid gap-10 md:grid-cols-2 lg:grid-cols-4">
          <div className="lg:col-span-2">
            <BrandLogo variant="light" showTagline />
            <p className="mt-4 max-w-md text-sm leading-6 text-brand-100/80">
              Routevya is an independent intercity bus travel platform in active development,
              designed to serve both travelers and future Open Agentic Web interactions with
              clear, validated travel information.
            </p>
            <p className="mt-4 inline-flex items-center rounded-full border border-brand-700 bg-brand-800/70 px-3 py-1 text-xs font-medium text-brand-100/90">
              Preview build &middot; Sample routes only, no live bookings yet
            </p>
          </div>

          <div>
            <h3 className="text-xs font-semibold uppercase tracking-[0.14em] text-white">
              Explore
            </h3>
            <ul className="mt-4 space-y-2.5 text-sm">
              <li>
                <a href="#top" className="text-brand-100/80 transition-colors hover:text-white">
                  Home
                </a>
              </li>
              <li>
                <a href="#routes" className="text-brand-100/80 transition-colors hover:text-white">
                  Popular Routes
                </a>
              </li>
              <li>
                <a href="#how-it-works" className="text-brand-100/80 transition-colors hover:text-white">
                  How It Works
                </a>
              </li>
              <li>
                <a href="#agentic-web" className="text-brand-100/80 transition-colors hover:text-white">
                  Open Agentic Web
                </a>
              </li>
              <li>
                <Link to="/status" className="text-brand-100/80 transition-colors hover:text-white">
                  System Status
                </Link>
              </li>
            </ul>
          </div>

          <div>
            <h3 className="text-xs font-semibold uppercase tracking-[0.14em] text-white">
              Project Info
            </h3>
            <ul className="mt-4 space-y-2.5 text-sm text-brand-100/80">
              <li>
                <a
                  href="https://github.com/Ashish1931/routevya"
                  target="_blank"
                  rel="noreferrer"
                  className="transition-colors hover:text-white"
                >
                  Source Repository
                </a>
              </li>
              <li>Contact details: to be published</li>
              <li>Privacy Policy: not yet finalized</li>
              <li>Terms of Service: not yet finalized</li>
            </ul>
          </div>
        </div>

        <div className="mt-10 flex flex-col gap-3 border-t border-brand-800 pt-6 text-xs text-brand-100/70 sm:flex-row sm:items-center sm:justify-between">
          <p>&copy; 2026 Routevya. Open-source under the MIT License.</p>
          <p>Independent travel platform &middot; Not affiliated with any third-party bus operator.</p>
        </div>
      </Container>
    </footer>
  );
}
