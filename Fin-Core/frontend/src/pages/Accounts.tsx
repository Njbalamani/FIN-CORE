import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Alert, Button, Card, EmptyState, Field, PageHeader, SelectField, StatCard, StatusBadge, Table, type Column } from '../components/ui';
import { api, errorMessage } from '../lib/api';
import { isAdminRole, useAuth } from '../lib/auth';
import { formatCurrency, formatCurrencyTotals, formatDate, formatNumber, maskAccount } from '../lib/format';
import { distinct, sortRows, type SortDirection } from '../lib/table';
import type { Account, Customer, StatementEntry, StatementResponse } from '../lib/types';
import { useToast } from '../lib/toast';
import { useApi } from '../lib/useApi';

type SortKey = 'accountNumber' | 'balance' | 'status' | 'openedAt';

function isUuid(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value.trim());
}

function statementEntries(data: StatementResponse | null): StatementEntry[] {
  if (!data) {
    return [];
  }
  if (Array.isArray(data)) {
    return data;
  }
  return data.entries ?? data.transactions ?? [];
}

function statementSummary(data: StatementResponse | null) {
  if (!data || Array.isArray(data)) {
    return null;
  }
  return data;
}

export function Accounts() {
  const toast = useToast();
  const { user } = useAuth();
  const accounts = useApi<Account[]>('/api/accounts');
  const canCreate = isAdminRole(user?.role);
  const customers = useApi<Customer[]>(canCreate ? '/api/customers' : null);
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState('all');
  const [type, setType] = useState('all');
  const [sortKey, setSortKey] = useState<SortKey>('openedAt');
  const [sortDirection, setSortDirection] = useState<SortDirection>('desc');
  const [statementAccount, setStatementAccount] = useState('');
  const [customerChoice, setCustomerChoice] = useState('');
  const [customerId, setCustomerId] = useState('');
  const [accountType, setAccountType] = useState('SAVINGS');
  const [branchCode, setBranchCode] = useState('MAIN');
  const [dailyLimit, setDailyLimit] = useState('5000');
  const [monthlyLimit, setMonthlyLimit] = useState('50000');
  const [creating, setCreating] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);
  const [createSuccess, setCreateSuccess] = useState<string | null>(null);

  const statementPath = statementAccount
    ? `/api/accounts/${encodeURIComponent(statementAccount)}/statement`
    : null;
  const statement = useApi<StatementResponse>(statementPath);

  useEffect(() => {
    if (!statementAccount && accounts.data && accounts.data.length > 0) {
      setStatementAccount(accounts.data[0].accountNumber);
    }
  }, [accounts.data, statementAccount]);

  const statuses = useMemo(() => distinct(accounts.data ?? [], (row) => row.status), [accounts.data]);
  const types = useMemo(() => distinct(accounts.data ?? [], (row) => row.accountType), [accounts.data]);

  const filtered = useMemo(() => {
    const query = search.trim().toLowerCase();
    const rows = (accounts.data ?? []).filter((row) => {
      const matchesQuery = !query || [row.accountNumber, row.customerCode, row.branchCode, row.accountType]
        .some((value) => value.toLowerCase().includes(query));
      return matchesQuery && (status === 'all' || row.status === status) && (type === 'all' || row.accountType === type);
    });
    return sortRows(rows, (row) => row[sortKey], sortDirection);
  }, [accounts.data, search, status, type, sortKey, sortDirection]);

  const columns: Column<Account>[] = [
    {
      key: 'accountNumber',
      label: 'Account',
      render: (row) => (
          <span className="stacked-cell">
            <span className="mono">{maskAccount(row.accountNumber)}</span>
            <small>{row.accountType} · {row.currency}</small>
          </span>
      ),
    },
    {
      key: 'customer',
      label: 'Customer',
      render: (row) => <span className="mono">{row.customerCode || '—'}</span>,
    },
    {
      key: 'balance',
      label: 'Balance',
      align: 'right',
      render: (row) => (
        <span className="stacked-cell stacked-cell--right">
          <strong>{formatCurrency(row.balance, row.currency)}</strong>
          <small>Available {formatCurrency(row.availableBalance, row.currency)}</small>
        </span>
      ),
    },
    {
      key: 'limits',
      label: 'Limits',
      align: 'right',
      render: (row) => (
        <span className="stacked-cell stacked-cell--right">
          <span>{formatCurrency(row.dailyLimit, row.currency)} daily</span>
          <small>{formatCurrency(row.monthlyLimit, row.currency)} monthly</small>
        </span>
      ),
    },
    {
      key: 'branch',
      label: 'Branch',
      render: (row) => row.branchCode || '—',
    },
    {
      key: 'status',
      label: 'Status',
      render: (row) => <StatusBadge status={row.status} />,
    },
    {
      key: 'openedAt',
      label: 'Opened',
      render: (row) => <span className="muted">{formatDate(row.openedAt)}</span>,
    },
    {
      key: 'actions',
      label: 'Statement',
      render: (row) => (
        <Button variant="ghost" size="sm" onClick={() => setStatementAccount(row.accountNumber)}>
          View
        </Button>
      ),
    },
  ];

  function applyCustomerChoice(value: string) {
    setCustomerChoice(value);
    const customer = customers.data?.find((item) => String(item.id) === value);
    if (customer) {
      setCustomerId(String(customer.id));
    }
  }

  async function createAccount(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setCreateError(null);
    setCreateSuccess(null);
    if (!isUuid(customerId)) {
      setCreateError('Select a customer or provide a valid customer UUID.');
      return;
    }
    setCreating(true);
    try {
      const payload = {
        customerId: customerId.trim(),
        accountType,
        branchCode: branchCode.trim(),
        dailyLimit: Number(dailyLimit),
        monthlyLimit: Number(monthlyLimit),
      };
      await api.post<Account>('/api/accounts', payload);
      const message = `Account request submitted for customer ${customerId.trim()}.`;
      setCreateSuccess(message);
      toast.success(message);
      setCustomerChoice('');
      setCustomerId('');
      accounts.refresh();
    } catch (caught) {
      const message = errorMessage(caught);
      setCreateError(message);
      toast.error(message);
    } finally {
      setCreating(false);
    }
  }

  const summaryData = statementSummary(statement.data);
  const statementRows = statementEntries(statement.data);
  const totalBalance = formatCurrencyTotals(
    (accounts.data ?? []).map((row) => ({ amount: row.balance, currency: row.currency })),
  );
  const statementCurrency = statement.data && !Array.isArray(statement.data) ? statement.data.currency : undefined;

  return (
    <div className="page">
      <PageHeader
        eyebrow="Account services"
        title="Account Management"
        description="Review balances, limits, statuses, and account statements."
        actions={<Button variant="secondary" icon="refresh" onClick={accounts.refresh}>Refresh</Button>}
      />

      {accounts.error && <Alert onClose={accounts.refresh}>{errorMessage(accounts.error)}</Alert>}

      <div className="stat-grid stat-grid--three">
        <StatCard label="Total accounts" value={formatNumber(accounts.data?.length ?? 0)} icon="accounts" tone="gold" />
        <StatCard label="Aggregate balance" value={totalBalance} icon="wallet" tone="blue" />
        <StatCard
          label="Active accounts"
          value={formatNumber((accounts.data ?? []).filter((row) => row.status.toLowerCase() === 'active').length)}
          icon="check"
          tone="green"
        />
      </div>

      {canCreate && (
        <Card title="Create account" subtitle="Open a new account for an existing customer">
          {createError && <Alert onClose={() => setCreateError(null)}>{createError}</Alert>}
          {createSuccess && <Alert kind="success" onClose={() => setCreateSuccess(null)}>{createSuccess}</Alert>}
          <form className="form-grid form-grid--six" onSubmit={createAccount}>
            <SelectField
              label="Existing customer"
              value={customerChoice}
              onChange={(event) => applyCustomerChoice(event.target.value)}
              hint="Sourced from registered customers"
            >
              <option value="">Choose a customer</option>
              {customers.data?.map((customer) => (
                <option key={`customer-${customer.id}`} value={String(customer.id)}>
                  {customer.customerCode ? `${customer.customerCode} · ` : ''}{customer.fullName || customer.name || customer.email || customer.id}
                </option>
              ))}
            </SelectField>
            <Field label="Customer id" value={customerId} onChange={(event) => setCustomerId(event.target.value)} placeholder="UUID" />
            <SelectField label="Account type" value={accountType} onChange={(event) => setAccountType(event.target.value)}>
              <option value="SAVINGS">Savings</option>
              <option value="CURRENT">Current</option>
              <option value="BUSINESS">Business</option>
            </SelectField>
            <Field label="Branch code" value={branchCode} onChange={(event) => setBranchCode(event.target.value)} />
            <Field label="Daily limit" type="number" min="0" value={dailyLimit} onChange={(event) => setDailyLimit(event.target.value)} />
            <Field label="Monthly limit" type="number" min="0" value={monthlyLimit} onChange={(event) => setMonthlyLimit(event.target.value)} />
            <div className="form-grid__actions">
              <Button type="submit" loading={creating} icon="plus">Create account</Button>
            </div>
          </form>
        </Card>
      )}

      <Card
        title="Account register"
        subtitle="Search, filter, and sort all accounts"
        actions={
          <div className="toolbar">
            <div className="search-box">
              <span className="search-box__icon">⌕</span>
              <input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Search accounts" aria-label="Search accounts" />
            </div>
            <select value={status} onChange={(event) => setStatus(event.target.value)} aria-label="Filter by status">
              <option value="all">All statuses</option>
              {statuses.map((value) => <option key={value} value={value}>{value}</option>)}
            </select>
            <select value={type} onChange={(event) => setType(event.target.value)} aria-label="Filter by type">
              <option value="all">All types</option>
              {types.map((value) => <option key={value} value={value}>{value}</option>)}
            </select>
            <select value={sortKey} onChange={(event) => setSortKey(event.target.value as SortKey)} aria-label="Sort accounts">
              <option value="openedAt">Opened</option>
              <option value="accountNumber">Account number</option>
              <option value="balance">Balance</option>
              <option value="status">Status</option>
            </select>
            <button
              type="button"
              className="sort-direction"
              onClick={() => setSortDirection((current) => current === 'asc' ? 'desc' : 'asc')}
              aria-label="Toggle sort direction"
            >
              {sortDirection === 'asc' ? '↑' : '↓'}
            </button>
          </div>
        }
      >
        <Table
          columns={columns}
          data={filtered}
          rowKey={(row) => row.id ?? row.accountNumber}
          loading={accounts.loading}
          empty={<EmptyState title="No accounts found" description="Adjust the filters or create a new account." />}
        />
      </Card>

      <Card
        title="Account statement"
        subtitle={statementAccount ? `Statement view for ${maskAccount(statementAccount)}` : 'Select an account to load its statement'}
        actions={
          <select value={statementAccount} onChange={(event) => setStatementAccount(event.target.value)} aria-label="Select statement account">
            <option value="">Select account</option>
            {(accounts.data ?? []).map((account) => (
              <option key={account.id} value={account.accountNumber}>{maskAccount(account.accountNumber)}</option>
            ))}
          </select>
        }
      >
        {statement.error && <Alert onClose={statement.refresh}>{errorMessage(statement.error)}</Alert>}
        <div className="statement-summary">
          <div><span>Opening balance</span><strong>{formatCurrency(summaryData?.openingBalance, statementCurrency)}</strong></div>
          <div><span>Closing balance</span><strong>{formatCurrency(summaryData?.closingBalance, statementCurrency)}</strong></div>
          <div><span>Statement lines</span><strong>{formatNumber(statementRows.length)}</strong></div>
        </div>
        <Table
          columns={[
            { key: 'date', label: 'Date', render: (row) => <span className="muted">{formatDate(row.date ?? row.postedAt ?? row.createdAt)}</span> },
            { key: 'reference', label: 'Reference', render: (row) => <span className="mono">{row.reference || '—'}</span> },
            { key: 'description', label: 'Description', render: (row) => row.description || row.type || '—' },
            { key: 'debit', label: 'Debit', align: 'right', render: (row) => row.debit !== undefined ? formatCurrency(row.debit, row.currency) : '—' },
            { key: 'credit', label: 'Credit', align: 'right', render: (row) => row.credit !== undefined ? formatCurrency(row.credit, row.currency) : '—' },
            { key: 'amount', label: 'Amount', align: 'right', render: (row) => row.amount !== undefined ? formatCurrency(row.amount, row.currency) : '—' },
            { key: 'balance', label: 'Balance', align: 'right', render: (row) => row.balance !== undefined ? formatCurrency(row.balance, row.currency) : '—' },
          ]}
          data={statementRows}
          rowKey={(row) => row.id ?? row.reference ?? `${row.date ?? ''}-${row.amount ?? ''}-${row.description ?? ''}`}
          loading={statement.loading}
          empty={<EmptyState title="No statement lines" description="Select an account with posted activity to view its statement." />}
          compact
        />
      </Card>
    </div>
  );
}
