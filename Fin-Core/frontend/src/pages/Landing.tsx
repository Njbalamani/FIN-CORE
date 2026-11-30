import { Link } from 'react-router-dom';
import { Icon, type IconName } from '../components/icons';
import { useAuth } from '../lib/auth';

const capabilities: Array<{ icon: IconName; title: string; text: string }> = [
  {
    icon: 'transactions',
    title: 'Transaction command center',
    text: 'Deposit, withdrawal, and transfer workflows with idempotency protection and clear status tracking.',
  },
  {
    icon: 'ledger',
    title: 'Double-entry confidence',
    text: 'Chart of accounts, trial balance, and posting visibility in one operational view.',
  },
  {
    icon: 'reconciliation',
    title: 'Reconciliation workspace',
    text: 'Resolve unmatched entries with auditable adjustments and a complete review trail.',
  },
  {
    icon: 'risk',
    title: 'Human-led risk review',
    text: 'Risk indicators and case queues designed for qualified analysts to assess and document.',
  },
];

const workflow = [
  { step: '01', title: 'Authenticate securely', text: 'Role-aware access with JWT session handling.' },
  { step: '02', title: 'Move money precisely', text: 'Validated actions with idempotency keys.' },
  { step: '03', title: 'Balance the books', text: 'Ledger, reconciliation, and reporting in sync.' },
];

export function Landing() {
  const { isAuthenticated } = useAuth();
  const primaryHref = isAuthenticated ? '/dashboard' : '/login';

  return (
    <div className="landing">
      <header className="landing-nav">
        <Link to="/" className="brand">
          <span className="brand__mark">F</span>
          <span>
            <strong>FinCore</strong>
            <small>Financial Command</small>
          </span>
        </Link>
        <nav className="landing-nav__links">
          <a href="#platform">Platform</a>
          <a href="#capabilities">Capabilities</a>
          <a href="#workflow">Workflow</a>
        </nav>
        <div className="landing-nav__actions">
          <Link to={primaryHref} className="button button--ghost button--sm">
            {isAuthenticated ? 'Open console' : 'Sign in'}
          </Link>
          <Link to={primaryHref} className="button button--primary button--sm">
            Enter FinCore <Icon name="chevron" size={14} />
          </Link>
        </div>
      </header>

      <main>
        <section className="landing-hero" id="platform">
          <div className="landing-hero__copy">
            <span className="eyebrow eyebrow--large">Institutional financial operations</span>
            <h1>
              Command every movement of capital with <span>precision.</span>
            </h1>
            <p>
              FinCore unifies accounts, payments, ledger activity, reconciliation, and risk operations in a
              single premium control plane built for modern financial teams.
            </p>
            <div className="landing-hero__actions">
              <Link to={primaryHref} className="button button--primary button--lg">
                {isAuthenticated ? 'Open dashboard' : 'Access the console'}
                <Icon name="chevron" size={16} />
              </Link>
              <a href="#capabilities" className="button button--secondary button--lg">
                Explore platform
              </a>
            </div>
            <div className="landing-hero__proof">
              <div>
                <strong>24/7</strong>
                <span>Operational visibility</span>
              </div>
              <div>
                <strong>100%</strong>
                <span>Ledger traceability</span>
              </div>
              <div>
                <strong>RBAC</strong>
                <span>Role-based access</span>
              </div>
            </div>
          </div>

          <div className="hero-panel" aria-hidden="true">
            <div className="hero-panel__glow" />
            <div className="hero-panel__header">
              <div>
                <span>Live portfolio</span>
                <strong>Financial position</strong>
              </div>
              <span className="badge badge--success">Synced</span>
            </div>
            <div className="hero-panel__value">$12,486,290.44</div>
            <div className="hero-panel__delta">
              <Icon name="arrowUp" size={15} /> 8.24% against prior period
            </div>
            <div className="hero-bars">
              {[38, 52, 44, 68, 57, 81, 73, 92, 71, 86, 96, 88].map((height, index) => (
                <span key={index} style={{ height: `${height}%` }} />
              ))}
            </div>
            <div className="hero-panel__rows">
              <div>
                <span className="hero-panel__icon hero-panel__icon--gold"><Icon name="arrowDown" size={15} /></span>
                <span>Inbound settlement</span>
                <strong>+$248,900</strong>
              </div>
              <div>
                <span className="hero-panel__icon hero-panel__icon--blue"><Icon name="transactions" size={15} /></span>
                <span>Transfer batch</span>
                <strong>-$86,420</strong>
              </div>
              <div>
                <span className="hero-panel__icon hero-panel__icon--green"><Icon name="check" size={15} /></span>
                <span>Ledger verification</span>
                <strong>Balanced</strong>
              </div>
            </div>
          </div>
        </section>

        <section className="landing-strip" id="capabilities">
          <div>
            <span className="eyebrow">Built for control</span>
            <h2>One platform across the full financial lifecycle.</h2>
          </div>
          <div className="landing-strip__grid">
            {capabilities.map((item) => (
              <article key={item.title} className="capability-card">
                <span className="capability-card__icon"><Icon name={item.icon} size={22} /></span>
                <h3>{item.title}</h3>
                <p>{item.text}</p>
              </article>
            ))}
          </div>
        </section>

        <section className="landing-workflow" id="workflow">
          <div className="landing-workflow__intro">
            <span className="eyebrow">Operating model</span>
            <h2>From instruction to assurance.</h2>
            <p>Every action is permission-aware, traceable, and ready for review.</p>
          </div>
          <div className="landing-workflow__steps">
            {workflow.map((item) => (
              <div key={item.step} className="workflow-step">
                <span>{item.step}</span>
                <h3>{item.title}</h3>
                <p>{item.text}</p>
              </div>
            ))}
          </div>
        </section>

        <section className="landing-cta">
          <div>
            <h2>Ready to enter your financial command center?</h2>
            <p>Sign in to review accounts, post transactions, and reconcile the ledger.</p>
          </div>
          <Link to={primaryHref} className="button button--primary button--lg">
            Continue to FinCore <Icon name="chevron" size={16} />
          </Link>
        </section>
      </main>

      <footer className="landing-footer">
        <span>© {new Date().getFullYear()} FinCore. Financial operations platform.</span>
        <span>Secure by design. Built for review.</span>
      </footer>
    </div>
  );
}
