import { useMemo, useState, type FormEvent } from 'react';
import { Alert, Badge, Button, Card, EmptyState, Field, PageHeader, StatCard, Table, type Column } from '../components/ui';
import { errorMessage } from '../lib/api';
import { daysAgoInput, formatCurrency, formatDate, formatNumber, toIsoRange, toNumber } from '../lib/format';
import { distinct, sortRows, type SortDirection } from '../lib/table';
import type { LedgerAccount, LedgerEntry, TrialBalance } from '../lib/types';
import { useApi } from '../lib/useApi';

type EntriesResponse = LedgerEntry[] | { entries: LedgerEntry[] };

function entriesFrom(data: EntriesResponse | null): LedgerEntry[] {
  if (!data) {
    return [];
  }
  if (Array.isArray(data)) {
    return data;
  }
  return data.entries ?? [];
}

function debitOf(entry: LedgerEntry): number {
  if (entry.debit !== undefined) {
    return toNumber(entry.debit);
  }
  const direction = (entry.side ?? entry.direction ?? '').toLowerCase();
  return direction === 'debit' ? Math.abs(toNumber(entry.amount)) : 0;
}

function creditOf(entry: LedgerEntry): number {
  if (entry.credit !== undefined) {
    return toNumber(entry.credit);
  }
  const direction = (entry.side ?? entry.direction ?? '').toLowerCase();
  return direction === 'credit' ? Math.abs(toNumber(entry.amount)) : 0;
}

export function Ledger() {
  const ledgerAccounts = useApi<LedgerAccount[]>('/api/ledger/accounts');
  const trialBalance = useApi<TrialBalance>('/api/ledger/trial-balance');
  const [from, setFrom] = useState(daysAgoInput(30));
  const [to, setTo] = useState(daysAgoInput(0));
  const entriesPath = `/api/ledger/entries?from=${encodeURIComponent(toIsoRange(from))}&to=${encodeURIComponent(toIsoRange(to, true))}`;
  const entriesResult = useApi<EntriesResponse>(entriesPath);
  const [accountSearch, setAccountSearch] = useState('');
  const [accountType, setAccountType] = useState('all');
  const [sortDirection, setSortDirection] = useState<SortDirection>('asc');
  const [verificationRef, setVerificationRef] = useState('');
  const [appliedRef, setAppliedRef] = useState('');

  const entries = entriesFrom(entriesResult.data);
  const accountTypes = useMemo(
    () => distinct(ledgerAccounts.data ?? [], (row) => row.type),
    [ledgerAccounts.data],
  );

  const filteredAccounts = useMemo(() => {
    const query = accountSearch.trim().toLowerCase();
    const rows = (ledgerAccounts.data ?? []).filter((row) => {
      const matches = !query || [row.code, row.name, row.normalBalance, row.currency]
        .some((value) => value.toLowerCase().includes(query));
      return matches && (accountType === 'all' || row.type === accountType);
    });
    return sortRows(rows, (row) => row.code, sortDirection);
  }, [ledgerAccounts.data, accountSearch, accountType, sortDirection]);

  const trialRows = useMemo(() => {
    return Object.entries(trialBalance.data ?? {}).map(([code, row]) => ({
      code,
      name: ledgerAccounts.data?.find((account) => account.code === code)?.name ?? 'Ledger account',
      debits: toNumber(row.debits),
      credits: toNumber(row.credits),
      net: toNumber(row.net),
    }));
  }, [trialBalance.data, ledgerAccounts.data]);

  const totals = useMemo(() => ({
    debits: trialRows.reduce((sum, row) => sum + row.debits, 0),
    credits: trialRows.reduce((sum, row) => sum + row.credits, 0),
    net: trialRows.reduce((sum, row) => sum + row.net, 0),
  }), [trialRows]);

  const verification = useMemo(() => {
    const query = appliedRef.trim().toLowerCase();
    if (!query) {
      return null;
    }
    const matches = entries.filter((entry) =>
      (entry.reference ?? '').toLowerCase().includes(query) || String(entry.id ?? '').toLowerCase().includes(query));
    const debits = matches.reduce((sum, entry) => sum + debitOf(entry), 0);
    const credits = matches.reduce((sum, entry) => sum + creditOf(entry), 0);
    return {
      matches,
      debits,
      credits,
      difference: debits - credits,
      balanced: matches.length > 0 && Math.abs(debits - credits) < 0.005,
    };
  }, [entries, appliedRef]);

  const accountColumns: Column<LedgerAccount>[] = [
    { key: 'code', label: 'Code', render: (row) => <span className="mono">{row.code}</span> },
    { key: 'name', label: 'Account name', render: (row) => <span className="stacked-cell"><span>{row.name}</span><small>{row.type}</small></span> },
    { key: 'normal', label: 'Normal balance', render: (row) => <Badge tone="info">{row.normalBalance}</Badge> },
    { key: 'currency', label: 'Currency', render: (row) => row.currency },
    { key: 'active', label: 'Status', render: (row) => <Badge tone={row.active ? 'success' : 'danger'}>{row.active ? 'Active' : 'Inactive'}</Badge> },
  ];

  const trialColumns: Column<(typeof trialRows)[number]>[] = [
    { key: 'code', label: 'Code', render: (row) => <span className="mono">{row.code}</span> },
    { key: 'name', label: 'Account', render: (row) => row.name },
    { key: 'debits', label: 'Debits', align: 'right', render: (row) => formatCurrency(row.debits) },
    { key: 'credits', label: 'Credits', align: 'right', render: (row) => formatCurrency(row.credits) },
    { key: 'net', label: 'Net', align: 'right', render: (row) => <strong>{formatCurrency(row.net)}</strong> },
  ];

  const entryColumns: Column<LedgerEntry>[] = [
    { key: 'reference', label: 'Reference', render: (row) => <span className="mono">{row.reference || '—'}</span> },
    { key: 'date', label: 'Date', render: (row) => <span className="muted">{formatDate(row.date ?? row.postedAt ?? row.createdAt)}</span> },
    { key: 'account', label: 'Account', render: (row) => <span className="stacked-cell"><span className="mono">{row.accountCode || '—'}</span><small>{row.accountName || ''}</small></span> },
    { key: 'description', label: 'Description', render: (row) => row.description || '—' },
    { key: 'debit', label: 'Debit', align: 'right', render: (row) => debitOf(row) ? formatCurrency(debitOf(row)) : '—' },
    { key: 'credit', label: 'Credit', align: 'right', render: (row) => creditOf(row) ? formatCurrency(creditOf(row)) : '—' },
    { key: 'status', label: 'Status', render: (row) => <Badge tone={row.status ? 'success' : 'neutral'}>{row.status || 'Posted'}</Badge> },
  ];

  function verifyBalance(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setAppliedRef(verificationRef.trim());
  }

  return (
    <div className="page">
      <PageHeader
        eyebrow="Financial control"
        title="Ledger Management"
        description="Chart of accounts, trial balance, posted entries, and reference-level verification."
        actions={<Button variant="secondary" icon="refresh" onClick={() => { ledgerAccounts.refresh(); trialBalance.refresh(); entriesResult.refresh(); }}>Refresh all</Button>}
      />

      {(ledgerAccounts.error || trialBalance.error || entriesResult.error) && (
        <Alert onClose={() => { ledgerAccounts.refresh(); trialBalance.refresh(); entriesResult.refresh(); }}>
          {errorMessage(ledgerAccounts.error ?? trialBalance.error ?? entriesResult.error)}
        </Alert>
      )}

      <div className="stat-grid stat-grid--three">
        <StatCard label="GL accounts" value={formatNumber(ledgerAccounts.data?.length ?? 0)} icon="ledger" tone="gold" />
        <StatCard label="Trial balance debits" value={formatCurrency(totals.debits)} icon="arrowDown" tone="blue" />
        <StatCard label="Trial balance credits" value={formatCurrency(totals.credits)} icon="arrowUp" tone="green" />
      </div>

      <Card title="Balance verification by reference" subtitle="Compare debits and credits for a specific reference in the selected period">
        <form className="form-grid form-grid--four" onSubmit={verifyBalance}>
          <Field label="Reference" value={verificationRef} onChange={(event) => setVerificationRef(event.target.value)} placeholder="Exact or partial reference" />
          <Field label="From" type="date" value={from} onChange={(event) => setFrom(event.target.value)} />
          <Field label="To" type="date" value={to} onChange={(event) => setTo(event.target.value)} />
          <div className="form-grid__actions"><Button type="submit" icon="check">Verify balance</Button></div>
        </form>
        {verification && (
          <div className={`verification-result ${verification.balanced ? 'verification-result--balanced' : 'verification-result--review'}`}>
            <div>
              <span>Reference</span>
              <strong className="mono">{appliedRef}</strong>
            </div>
            <div><span>Matched entries</span><strong>{formatNumber(verification.matches.length)}</strong></div>
            <div><span>Debits</span><strong>{formatCurrency(verification.debits)}</strong></div>
            <div><span>Credits</span><strong>{formatCurrency(verification.credits)}</strong></div>
            <div><span>Difference</span><strong>{formatCurrency(verification.difference)}</strong></div>
            <div>
              <span>Result</span>
              <strong>{verification.balanced ? 'Balanced' : verification.matches.length === 0 ? 'No matching entries' : 'Requires review'}</strong>
            </div>
          </div>
        )}
      </Card>

      <Card
        title="Chart of accounts"
        subtitle="General ledger account master"
        actions={
          <div className="toolbar">
            <div className="search-box">
              <span className="search-box__icon">⌕</span>
              <input value={accountSearch} onChange={(event) => setAccountSearch(event.target.value)} placeholder="Search GL accounts" aria-label="Search GL accounts" />
            </div>
            <select value={accountType} onChange={(event) => setAccountType(event.target.value)} aria-label="Filter by account type">
              <option value="all">All types</option>
              {accountTypes.map((value) => <option key={value} value={value}>{value}</option>)}
            </select>
            <button type="button" className="sort-direction" onClick={() => setSortDirection((current) => current === 'asc' ? 'desc' : 'asc')} aria-label="Toggle sort direction">
              {sortDirection === 'asc' ? '↑' : '↓'}
            </button>
          </div>
        }
      >
        <Table
          columns={accountColumns}
          data={filteredAccounts}
          rowKey={(row) => row.code}
          loading={ledgerAccounts.loading}
          empty={<EmptyState title="No ledger accounts" description="The chart of accounts will appear once configured." />}
          compact
        />
      </Card>

      <Card title="Trial balance" subtitle="Opening posting position by ledger account">
        <Table
          columns={trialColumns}
          data={trialRows}
          rowKey={(row) => row.code}
          loading={trialBalance.loading}
          empty={<EmptyState title="No trial balance data" description="Posted ledger activity will populate this table." />}
        />
        <div className="table-footer">
          <span>Totals</span>
          <span>Debits {formatCurrency(totals.debits)}</span>
          <span>Credits {formatCurrency(totals.credits)}</span>
          <span>Net {formatCurrency(totals.net)}</span>
        </div>
      </Card>

      <Card
        title="Ledger entries"
        subtitle="Posted entries within the selected date range"
        actions={<Button variant="ghost" size="sm" icon="refresh" onClick={entriesResult.refresh}>Reload entries</Button>}
      >
        <Table
          columns={entryColumns}
          data={entries}
          rowKey={(row) => row.id ?? row.reference ?? `${row.date ?? ''}-${row.accountCode ?? ''}-${row.amount ?? ''}`}
          loading={entriesResult.loading}
          empty={<EmptyState title="No entries in range" description="Widen the date range to review earlier postings." />}
        />
      </Card>
    </div>
  );
}
