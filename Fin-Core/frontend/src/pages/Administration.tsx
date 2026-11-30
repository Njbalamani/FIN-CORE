import { useMemo, useState, type FormEvent } from 'react';
import {
  Alert,
  Badge,
  Button,
  Card,
  EmptyState,
  Field,
  PageHeader,
  SelectField,
  StatCard,
  StatusBadge,
  Table,
  type Column,
} from '../components/ui';
import { api, errorMessage } from '../lib/api';
import { displayValue, formatDateTime, formatNumber } from '../lib/format';
import { useToast } from '../lib/toast';
import { useApi } from '../lib/useApi';

interface UserRecord {
  id: string | number;
  username: string;
  email?: string;
  fullName?: string;
  role: string;
  enabled?: boolean;
  locked?: boolean;
  failedLoginAttempts?: number;
  lastLoginAt?: string;
}

interface AuditRecord {
  id: string | number;
  actor?: string;
  action?: string;
  entityType?: string;
  entityId?: string;
  details?: unknown;
  outcome?: string;
  timestamp?: string;
}

interface IntegritySnapshot {
  postedTransactions?: number;
  balanced?: number;
  imbalanced?: number;
  integrityOk?: boolean;
}

interface LedgerBalance {
  reference?: string;
  netAmount?: number;
}

const roleOptions = [
  'SUPER_ADMIN',
  'BANK_ADMIN',
  'BRANCH_MANAGER',
  'FINANCIAL_OFFICER',
  'AUDITOR',
  'CUSTOMER',
];

export function Administration() {
  const toast = useToast();
  const users = useApi<UserRecord[]>('/api/admin/users');
  const audit = useApi<AuditRecord[]>('/api/admin/audit');
  const integrity = useApi<IntegritySnapshot>('/api/admin/integrity');
  const balances = useApi<LedgerBalance[]>('/api/admin/ledger-balances');
  const [username, setUsername] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [fullName, setFullName] = useState('');
  const [role, setRole] = useState('FINANCIAL_OFFICER');
  const [creating, setCreating] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);
  const [createSuccess, setCreateSuccess] = useState<string | null>(null);
  const [userSearch, setUserSearch] = useState('');
  const [auditSearch, setAuditSearch] = useState('');
  const [roleFilter, setRoleFilter] = useState('all');
  const [unlockingId, setUnlockingId] = useState<string | number | null>(null);

  const filteredUsers = useMemo(() => {
    const query = userSearch.trim().toLowerCase();
    return (users.data ?? []).filter((user) => {
      const matches = !query || [user.username, user.email, user.fullName, user.role]
        .some((value) => (value ?? '').toLowerCase().includes(query));
      return matches && (roleFilter === 'all' || user.role === roleFilter);
    });
  }, [users.data, userSearch, roleFilter]);

  const filteredAudit = useMemo(() => {
    const query = auditSearch.trim().toLowerCase();
    return (audit.data ?? []).filter((entry) =>
      !query || [entry.actor, entry.action, entry.entityType, entry.entityId, entry.outcome]
        .some((value) => (value ?? '').toLowerCase().includes(query)));
  }, [audit.data, auditSearch]);

  const userRoles = useMemo(
    () => Array.from(new Set((users.data ?? []).map((user) => user.role))).sort(),
    [users.data],
  );

  const userColumns: Column<UserRecord>[] = [
    {
      key: 'username',
      label: 'User',
      render: (row) => (
        <span className="stacked-cell">
          <strong>{row.username}</strong>
          <small>{row.email || 'No email on file'}</small>
        </span>
      ),
    },
    { key: 'fullName', label: 'Full name', render: (row) => row.fullName || '—' },
    { key: 'role', label: 'Role', render: (row) => <Badge tone="info">{row.role}</Badge> },
    {
      key: 'status',
      label: 'Status',
      render: (row) => (
        <Badge tone={row.enabled && !row.locked ? 'success' : 'danger'}>
          {row.locked ? 'Locked' : row.enabled ? 'Enabled' : 'Disabled'}
        </Badge>
      ),
    },
    {
      key: 'lastLoginAt',
      label: 'Last login',
      render: (row) => <span className="muted">{formatDateTime(row.lastLoginAt)}</span>,
    },
    {
      key: 'actions',
      label: 'Action',
      render: (row) => row.locked ? (
        <Button
          variant="ghost"
          size="sm"
          icon="shield"
          loading={unlockingId === row.id}
          onClick={() => unlockUser(row)}
        >
          Unlock
        </Button>
      ) : <span className="muted">—</span>,
    },
  ];

  const auditColumns: Column<AuditRecord>[] = [
    { key: 'timestamp', label: 'Time', render: (row) => <span className="muted">{formatDateTime(row.timestamp)}</span> },
    { key: 'actor', label: 'Actor', render: (row) => row.actor || 'system' },
    { key: 'action', label: 'Action', render: (row) => <Badge tone="gold">{row.action || 'Audit event'}</Badge> },
    {
      key: 'entity',
      label: 'Entity',
      render: (row) => (
        <span className="stacked-cell">
          <span>{row.entityType || '—'}</span>
          <small className="mono">{row.entityId || ''}</small>
        </span>
      ),
    },
    { key: 'outcome', label: 'Outcome', render: (row) => <StatusBadge status={row.outcome} /> },
    {
      key: 'details',
      label: 'Details',
      render: (row) => <span className="audit-details">{displayValue(row.details)}</span>,
    },
  ];

  const balanceColumns: Column<LedgerBalance>[] = [
    { key: 'reference', label: 'Reference', render: (row) => <span className="mono">{row.reference || '—'}</span> },
    {
      key: 'netAmount',
      label: 'Net amount',
      align: 'right',
      render: (row) => <strong>{formatNumber(row.netAmount)}</strong>,
    },
  ];

  async function createUser(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setCreateError(null);
    setCreateSuccess(null);
    if (password.length < 10) {
      setCreateError('Use a password with at least 10 characters.');
      return;
    }
    setCreating(true);
    try {
      const result = await api.post<UserRecord>('/api/admin/users', {
        username: username.trim(),
        email: email.trim(),
        password,
        fullName: fullName.trim(),
        role,
      });
      const message = `${result.username} created with ${result.role} access.`;
      setCreateSuccess(message);
      toast.success(message);
      setUsername('');
      setEmail('');
      setPassword('');
      setFullName('');
      users.refresh();
      audit.refresh();
    } catch (caught) {
      const message = errorMessage(caught);
      setCreateError(message);
      toast.error(message);
    } finally {
      setCreating(false);
    }
  }

  async function unlockUser(user: UserRecord) {
    setUnlockingId(user.id);
    try {
      const result = await api.post<UserRecord>(`/api/admin/users/${encodeURIComponent(String(user.id))}/unlock`);
      const message = `${result.username} unlocked. Failed login attempts reset.`;
      toast.success(message);
      users.refresh();
      audit.refresh();
    } catch (caught) {
      toast.error(errorMessage(caught));
    } finally {
      setUnlockingId(null);
    }
  }

  return (
    <div className="page">
      <PageHeader
        eyebrow="Governance"
        title="Administration"
        description="Manage platform users, review the audit trail, and verify ledger integrity."
        actions={
          <Button
            variant="secondary"
            icon="refresh"
            onClick={() => {
              users.refresh();
              audit.refresh();
              integrity.refresh();
              balances.refresh();
            }}
          >
            Refresh all
          </Button>
        }
      />

      {(users.error || audit.error || integrity.error || balances.error) && (
        <Alert
          onClose={() => {
            users.refresh();
            audit.refresh();
            integrity.refresh();
            balances.refresh();
          }}
        >
          {errorMessage(users.error ?? audit.error ?? integrity.error ?? balances.error)}
        </Alert>
      )}

      <div className="stat-grid stat-grid--three">
        <StatCard label="Platform users" value={formatNumber(users.data?.length ?? 0)} icon="admin" tone="gold" />
        <StatCard label="Audit events" value={formatNumber(audit.data?.length ?? 0)} icon="file" tone="blue" />
        <StatCard
          label="Integrity status"
          value={integrity.data?.integrityOk ? 'Verified' : 'Review'}
          caption={`${formatNumber(integrity.data?.imbalanced ?? 0)} imbalanced postings`}
          icon="shield"
          tone={integrity.data?.integrityOk ? 'success' : 'danger'}
        />
      </div>

      <Card title="Create user" subtitle="New accounts are created with role-based access and an audit record">
        {createError && <Alert onClose={() => setCreateError(null)}>{createError}</Alert>}
        {createSuccess && <Alert kind="success" onClose={() => setCreateSuccess(null)}>{createSuccess}</Alert>}
        <form className="form-grid form-grid--six" onSubmit={createUser}>
          <Field label="Username" value={username} onChange={(event) => setUsername(event.target.value)} placeholder="Required" required />
          <Field label="Email" type="email" value={email} onChange={(event) => setEmail(event.target.value)} placeholder="name@organization.com" required />
          <Field label="Full name" value={fullName} onChange={(event) => setFullName(event.target.value)} placeholder="Required" required />
          <SelectField label="Role" value={role} onChange={(event) => setRole(event.target.value)}>
            {roleOptions.map((option) => <option key={option} value={option}>{option}</option>)}
          </SelectField>
          <Field
            label="Temporary password"
            type="password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            placeholder="Minimum 10 characters"
            minLength={10}
            required
          />
          <div className="form-grid__actions">
            <Button type="submit" loading={creating} icon="plus">Create user</Button>
          </div>
        </form>
      </Card>

      <Card
        title="User directory"
        subtitle="Platform identities and their active access state"
        actions={
          <div className="toolbar">
            <div className="search-box">
              <span className="search-box__icon">⌕</span>
              <input value={userSearch} onChange={(event) => setUserSearch(event.target.value)} placeholder="Search users" aria-label="Search users" />
            </div>
            <select value={roleFilter} onChange={(event) => setRoleFilter(event.target.value)} aria-label="Filter by role">
              <option value="all">All roles</option>
              {userRoles.map((value) => <option key={value} value={value}>{value}</option>)}
            </select>
          </div>
        }
      >
        <Table
          columns={userColumns}
          data={filteredUsers}
          rowKey={(row) => row.id}
          loading={users.loading}
          empty={<EmptyState title="No users found" description="Create a platform user to begin." />}
        />
      </Card>

      <div className="two-column-grid two-column-grid--wide-left">
        <Card
          title="Audit trail"
          subtitle="Recent actions recorded across the platform"
          actions={
            <div className="search-box">
              <span className="search-box__icon">⌕</span>
              <input value={auditSearch} onChange={(event) => setAuditSearch(event.target.value)} placeholder="Search audit events" aria-label="Search audit events" />
            </div>
          }
        >
          <Table
            columns={auditColumns}
            data={filteredAudit}
            rowKey={(row) => row.id}
            loading={audit.loading}
            empty={<EmptyState title="No audit events" description="Actions will appear here as the platform is used." />}
            compact
          />
        </Card>

        <div className="side-stack">
          <Card title="Ledger integrity" subtitle="Verification of posted transaction postings">
            <div className="metric-list">
              <div><span>Posted transactions</span><strong>{formatNumber(integrity.data?.postedTransactions ?? 0)}</strong></div>
              <div><span>Balanced</span><strong>{formatNumber(integrity.data?.balanced ?? 0)}</strong></div>
              <div><span>Imbalanced</span><strong>{formatNumber(integrity.data?.imbalanced ?? 0)}</strong></div>
              <div>
                <span>Result</span>
                <Badge tone={integrity.data?.integrityOk ? 'success' : 'danger'}>
                  {integrity.data?.integrityOk ? 'Integrity ok' : 'Requires review'}
                </Badge>
              </div>
            </div>
          </Card>

          <Card title="Reference balances" subtitle="Net ledger movement by transaction reference">
            <Table
              columns={balanceColumns}
              data={balances.data ?? []}
              rowKey={(row) => row.reference ?? String(row.netAmount ?? '')}
              loading={balances.loading}
              empty={<EmptyState title="No reference balances" description="Posted ledger activity will populate this view." />}
              compact
            />
          </Card>
        </div>
      </div>
    </div>
  );
}
