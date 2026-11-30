import { useEffect, useMemo, useState } from 'react';
import { BarChart, DoughnutChart, LineChart } from '../components/Charts';
import { Alert, Button, Card, EmptyState, PageHeader, StatCard, Table, type Column } from '../components/ui';
import { errorMessage } from '../lib/api';
import { formatCurrency, formatDate, formatNumber, maskAccount, toNumber } from '../lib/format';
import type { Account, Analytics, StatementEntry, StatementResponse, TrialBalance } from '../lib/types';
import { useApi } from '../lib/useApi';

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

export function Reports() {
  const accounts = useApi<Account[]>('/api/accounts');
  const analytics = useApi<Analytics>('/api/analytics');
  const trialBalance = useApi<TrialBalance>('/api/ledger/trial-balance');
  const [selectedAccount, setSelectedAccount] = useState('');

  useEffect(() => {
    if (!selectedAccount && accounts.data && accounts.data.length > 0) {
      setSelectedAccount(accounts.data[0].accountNumber);
    }
  }, [accounts.data, selectedAccount]);

  const statementPath = selectedAccount
    ? `/api/reports/statement/${encodeURIComponent(selectedAccount)}`
    : null;
  const statement = useApi<StatementResponse>(statementPath);

  const trends = analytics.data?.monthlyTrends ?? [];
  const byType = analytics.data?.byType ?? [];
  const statementData = statementSummary(statement.data);
  const statementRows = statementEntries(statement.data);

  const trialRows = useMemo(() => {
    return Object.entries(trialBalance.data ?? {}).map(([code, row]) => ({
      code,
      debits: toNumber(row.debits),
      credits: toNumber(row.credits),
      net: toNumber(row.net),
    }));
  }, [trialBalance.data]);

  const statementColumns: Column<StatementEntry>[] = [
    { key: 'date', label: 'Date', render: (row) => <span className="muted">{formatDate(row.date ?? row.postedAt ?? row.createdAt)}</span> },
    { key: 'reference', label: 'Reference', render: (row) => <span className="mono">{row.reference ?? '—'}</span> },
    { key: 'description', label: 'Description', render: (row) => row.description ?? row.type ?? '—' },
    { key: 'debit', label: 'Debit', align: 'right', render: (row) => row.debit !== undefined ? formatCurrency(row.debit, row.currency) : '—' },
    { key: 'credit', label: 'Credit', align: 'right', render: (row) => row.credit !== undefined ? formatCurrency(row.credit, row.currency) : '—' },
    { key: 'amount', label: 'Amount', align: 'right', render: (row) => row.amount !== undefined ? formatCurrency(row.amount, row.currency) : '—' },
    { key: 'balance', label: 'Balance', align: 'right', render: (row) => row.balance !== undefined ? formatCurrency(row.balance, row.currency) : '—' },
  ];

  const trialColumns: Column<(typeof trialRows)[number]>[] = [
    { key: 'code', label: 'Account code', render: (row) => <span className="mono">{row.code}</span> },
    { key: 'debits', label: 'Debits', align: 'right', render: (row) => formatCurrency(row.debits) },
    { key: 'credits', label: 'Credits', align: 'right', render: (row) => formatCurrency(row.credits) },
    { key: 'net', label: 'Net', align: 'right', render: (row) => <strong>{formatCurrency(row.net)}</strong> },
  ];

  return (
    <div className="page">
      <PageHeader
        eyebrow="Financial intelligence"
        title="Financial Reports"
        description="Account statements, trial balance, and analytics generated from live API data."
        actions={<Button variant="secondary" icon="download" onClick={() => window.print()}>Print report</Button>}
      />

      {(accounts.error || analytics.error || trialBalance.error || statement.error) && (
        <Alert onClose={() => { accounts.refresh(); analytics.refresh(); trialBalance.refresh(); statement.refresh(); }}>
          {errorMessage(accounts.error ?? analytics.error ?? trialBalance.error ?? statement.error)}
        </Alert>
      )}

      <div className="stat-grid stat-grid--three">
        <StatCard label="Total volume" value={formatCurrency(analytics.data?.totalTransactionVolume, 'USD')} icon="chart" tone="gold" />
        <StatCard label="Ledger debits" value={formatCurrency(analytics.data?.ledgerDebits, 'USD')} icon="arrowDown" tone="blue" />
        <StatCard label="Ledger credits" value={formatCurrency(analytics.data?.ledgerCredits, 'USD')} icon="arrowUp" tone="green" />
      </div>

      <div className="report-selector">
        <div>
          <span className="eyebrow">Account statement</span>
          <h2>{selectedAccount ? maskAccount(selectedAccount) : 'Select an account'}</h2>
          <p>Review posted account activity for the selected account.</p>
        </div>
        <select value={selectedAccount} onChange={(event) => setSelectedAccount(event.target.value)} aria-label="Select account for statement">
          <option value="">Choose account</option>
          {(accounts.data ?? []).map((account) => (
            <option key={account.id} value={account.accountNumber}>{maskAccount(account.accountNumber)}</option>
          ))}
        </select>
      </div>

      <Card title="Statement summary" subtitle="Opening and closing position reported by the reporting service">
        <div className="statement-summary">
          <div><span>Currency</span><strong>{statementData?.currency || 'USD'}</strong></div>
          <div><span>Opening balance</span><strong>{formatCurrency(statementData?.openingBalance, statementData?.currency)}</strong></div>
          <div><span>Closing balance</span><strong>{formatCurrency(statementData?.closingBalance, statementData?.currency)}</strong></div>
          <div><span>Statement lines</span><strong>{formatNumber(statementRows.length)}</strong></div>
        </div>
        <Table
          columns={statementColumns}
          data={statementRows}
          rowKey={(row) => row.id ?? row.reference ?? `${row.date ?? ''}-${row.amount ?? ''}-${row.description ?? ''}`}
          loading={statement.loading}
          empty={<EmptyState title="No statement lines" description="Select an account with posted activity to generate the report." />}
          compact
        />
      </Card>

      <div className="dashboard-grid">
        <Card title="Monthly trends" subtitle="Volume by reporting period" className="span-two">
          {trends.length > 0 ? (
            <LineChart labels={trends.map((row) => row.period)} values={trends.map((row) => row.total)} label="Volume" />
          ) : <EmptyState title="No trend data" />}
        </Card>
        <Card title="Transaction mix" subtitle="Composition by type">
          {byType.length > 0 ? (
            <DoughnutChart labels={byType.map((row) => row.type)} values={byType.map((row) => row.total)} />
          ) : <EmptyState title="No type data" />}
        </Card>
      </div>

      <div className="dashboard-grid">
        <Card title="Activity by type" subtitle="Comparative totals for reporting">
          {byType.length > 0 ? (
            <BarChart labels={byType.map((row) => row.type)} values={byType.map((row) => row.total)} label="Total" />
          ) : <EmptyState title="No activity data" />}
        </Card>
        <Card title="Trial balance" subtitle="Reporting view of ledger balances">
          <Table
            columns={trialColumns}
            data={trialRows}
            rowKey={(row) => row.code}
            loading={trialBalance.loading}
            empty={<EmptyState title="No trial balance data" />}
            compact
          />
        </Card>
      </div>
    </div>
  );
}
