import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Icon } from '../components/icons';
import { Alert, Button, Card, KeyValue, PageHeader } from '../components/ui';
import { API_BASE_URL, errorMessage } from '../lib/api';
import { useAuth } from '../lib/auth';
import { useToast } from '../lib/toast';
import { formatDateTime } from '../lib/format';

const securityNotes = [
  {
    title: 'Role-aware access',
    text: 'Navigation and routes are restricted using the role returned by the authenticated session.',
    icon: 'shield' as const,
  },
  {
    title: 'Idempotent instructions',
    text: 'Transaction and payment forms generate a unique key for every submission to reduce duplicate processing.',
    icon: 'transactions' as const,
  },
  {
    title: 'Auditable control actions',
    text: 'Reconciliation adjustments, case decisions, and user administration are recorded in the audit trail.',
    icon: 'file' as const,
  },
  {
    title: 'Human review',
    text: 'Risk scores are decision support only. Qualified reviewers must assess and document every case.',
    icon: 'risk' as const,
  },
];

export function Settings() {
  const toast = useToast();
  const { user, isAuthenticated, logout, refresh } = useAuth();
  const [notice, setNotice] = useState<string | null>(null);

  async function verifySession() {
    setNotice(null);
    try {
      await refresh();
      const message = 'Session verified against the FinCore API.';
      setNotice(message);
      toast.success(message);
    } catch (caught) {
      const message = errorMessage(caught);
      setNotice(message);
      toast.error(message);
    }
  }

  return (
    <div className="page">
      <PageHeader
        eyebrow="Workspace preferences"
        title="Settings"
        description="Review the active session, API connection, and platform security posture."
        actions={
          <Button variant="secondary" icon="refresh" onClick={() => void verifySession()}>
            Verify session
          </Button>
        }
      />

      {notice && <Alert kind={notice.includes('verified') ? 'success' : 'error'} onClose={() => setNotice(null)}>{notice}</Alert>}

      <div className="two-column-grid">
        <Card title="Profile" subtitle="Identity associated with the current session">
          <div className="profile-hero">
            <span className="avatar avatar--large">{(user?.fullName || user?.username || 'FC')
              .split(/\s+/)
              .filter(Boolean)
              .slice(0, 2)
              .map((part) => part.charAt(0).toUpperCase())
              .join('')}</span>
            <div>
              <h3>{user?.fullName || user?.username || 'Financial user'}</h3>
              <p>{user?.email || 'No email available for this session'}</p>
            </div>
          </div>
          <div className="key-value-list">
            <KeyValue label="Username" value={user?.username || '—'} />
            <KeyValue label="Role" value={user?.role || '—'} />
            <KeyValue label="Session status" value={isAuthenticated ? 'Active' : 'Not authenticated'} />
          </div>
          <div className="settings-actions">
            <Button variant="danger" icon="logout" onClick={logout}>Sign out</Button>
            <Link to="/dashboard" className="button button--ghost">Return to dashboard</Link>
          </div>
        </Card>

        <Card title="Environment" subtitle="Connection details for this workspace">
          <div className="key-value-list">
            <KeyValue label="API base URL" value={<span className="mono">{API_BASE_URL}</span>} />
            <KeyValue label="Client" value="FinCore React Console" />
            <KeyValue label="Theme" value="Navy and gold" />
            <KeyValue label="Data mode" value="Sandbox · synthetic data" />
          </div>
          <div className="settings-note">
            <Icon name="shield" size={18} />
            <span>
              This deployment is a controlled sandbox. No live banking, payment network, or production customer
              data is connected.
            </span>
          </div>
          <div className="key-value-list">
            <KeyValue label="Last verified" value={formatDateTime(new Date().toISOString())} />
          </div>
        </Card>
      </div>

      <Card title="Security posture" subtitle="Controls built into the operating model">
        <div className="security-grid">
          {securityNotes.map((note) => (
            <article key={note.title} className="security-card">
              <span className="security-card__icon"><Icon name={note.icon} size={20} /></span>
              <h3>{note.title}</h3>
              <p>{note.text}</p>
            </article>
          ))}
        </div>
      </Card>
    </div>
  );
}
