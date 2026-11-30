import { useState, type FormEvent } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { Icon } from '../components/icons';
import { Alert, Button, Field } from '../components/ui';
import { errorMessage } from '../lib/api';
import { useAuth } from '../lib/auth';

interface LoginLocationState {
  from?: string;
}

const demoAccounts = [
  { username: 'sysadmin', password: 'Demo@12345', label: 'System administrator' },
  { username: 'bankadmin', password: 'Demo@12345', label: 'Bank administrator' },
  { username: 'branchmanager', password: 'Demo@12345', label: 'Branch manager' },
  { username: 'officer', password: 'Demo@12345', label: 'Financial officer' },
  { username: 'auditor', password: 'Demo@12345', label: 'Auditor' },
  { username: 'alice', password: 'Demo@12345', label: 'Customer user' },
  { username: 'bob', password: 'Demo@12345', label: 'Customer user' },
];

export function Login() {
  const { login, isAuthenticated } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const state = location.state as LoginLocationState | null;
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (isAuthenticated) {
    const destination = state?.from && state.from.startsWith('/') ? state.from : '/dashboard';
    return <Navigate to={destination} replace />;
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    if (!username.trim() || !password) {
      setError('Enter both a username and password.');
      return;
    }
    setLoading(true);
    try {
      await login(username.trim(), password);
      const destination = state?.from && state.from.startsWith('/') ? state.from : '/dashboard';
      navigate(destination, { replace: true });
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="login-page">
      <div className="login-page__visual">
        <div className="login-visual__top">
          <span className="brand__mark">F</span>
          <div>
            <strong>FinCore</strong>
            <small>Financial Command Center</small>
          </div>
        </div>
        <div className="login-visual__content">
          <span className="eyebrow eyebrow--large">Secure access</span>
          <h2>The control room for modern financial operations.</h2>
          <p>Monitor liquidity, move funds, reconcile entries, and document review decisions.</p>
          <ul>
            <li><Icon name="shield" size={17} /> JWT-secured, role-aware sessions</li>
            <li><Icon name="ledger" size={17} /> Ledger-grade operational visibility</li>
            <li><Icon name="chart" size={17} /> Real-time analytics from the core API</li>
          </ul>
        </div>
        <div className="login-visual__footer">
          <span className="status-dot" /> Encrypted session channel
        </div>
      </div>

      <div className="login-page__form">
        <div className="login-form__inner">
          <span className="eyebrow">Welcome back</span>
          <h1>Sign in to FinCore</h1>
          <p className="login-form__intro">Use your organization credentials to continue.</p>

          {error && <Alert onClose={() => setError(null)}>{error}</Alert>}

          <form onSubmit={submit} className="login-form">
            <Field
              label="Username"
              value={username}
              onChange={(event) => setUsername(event.target.value)}
              autoComplete="username"
              placeholder="Enter your username"
            />
            <div className="password-field">
              <Field
                label="Password"
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                type={showPassword ? 'text' : 'password'}
                autoComplete="current-password"
                placeholder="Enter your password"
              />
              <button
                type="button"
                className="password-field__toggle"
                onClick={() => setShowPassword((visible) => !visible)}
                aria-label={showPassword ? 'Hide password' : 'Show password'}
              >
                <Icon name={showPassword ? 'eyeOff' : 'eye'} size={17} />
              </button>
            </div>
            <Button type="submit" loading={loading} className="login-form__submit" icon="shield">
              Sign in securely
            </Button>
          </form>

          <div className="demo-help">
            <div>
              <strong>Demo credentials</strong>
              <span>Select an account to populate the form.</span>
            </div>
            <div className="demo-help__accounts">
              {demoAccounts.map((account) => (
                <button
                  key={account.username}
                  type="button"
                  onClick={() => {
                    setUsername(account.username);
                    setPassword(account.password);
                    setError(null);
                  }}
                >
                  <span>
                    <strong>{account.username}</strong>
                    <small>{account.label}</small>
                  </span>
                  <code>{account.password}</code>
                </button>
              ))}
            </div>
          </div>

          <p className="login-form__footnote">
            Access is restricted to authorized personnel. Activity is logged for audit and compliance.
          </p>
        </div>
      </div>
    </div>
  );
}
