import { useMemo } from 'react';
import { DoughnutChart, LineChart } from '../components/Charts';
import { Alert, Button, Card, EmptyState, PageHeader, StatCard, StatusBadge, Table, type Column } from '../components/ui';
import { errorMessage } from '../lib/api';
import {
  daysAgoInput,
  formatCurrency,
  formatCurrencyTotals,
  formatDateTime,
  formatNumber,
  maskAccount,
  toIsoRange,
  toNumber,
} from '../lib/format';
import type { Account, Analytics, LedgerEntry, Transaction } from '../lib/types';
import { useApi } from '../lib/useApi';

function currencyAmounts(rows: Array<{ amount?: number | string | null; currency?: string | null }>) {
  return rows.map((row) => ({ amount: row.amount, currency: row.currency }));
}

function isTransactionType(row: Transaction, ...types: string[]): boolean {
  return types.includes(row.type.toUpperCase());
}

function ledgerDebitAmount(entry: LedgerEntry): number {
  if (entry.debit !== undefined) {
    return toNumber(entry.debit);
  }
  const direction = (entry.side ?? entry.direction ?? '').toLowerCase();
  return direction === 'debit' ? Math.abs(toNumber(entry.amount)) : 0;
}

function ledgerCreditAmount(entry: LedgerEntry): number {
  if (entry.credit !== undefined) {
    return toNumber(entry.credit);
  }
  const direction = (entry.side ?? entry.direction ?? '').toLowerCase();
  return direction === 'credit' ? Math.abs(toNumber(entry.amount)) : 0;
}

export function Dashboard() {
  const analytics = useApi<Analytics>('/api/analytics');
  const recent = useApi<Transaction[]>('/api/transactions/recent');
  const accounts = useApi<Account[]>('/api/accounts');
  const ledgerPath = `/api/ledger/entries?from=${encodeURIComponent(toIsoRange(daysAgoInput(365)))}&to=${encodeURIComponent(toIsoRange(daysAgoInput(0), true))}`;
  const ledgerEntries = useApi<LedgerEntry[]>(ledgerPath);
  const summary = analytics.data;
  const trends = summary?.monthlyTrends ?? [];
  const byType = summary?.byType ?? [];

  const totals = useMemo(() => {
    const rows = recent.data ?? [];
    const entries = ledgerEntries.data ?? [];
    return {
      transactions: formatCurrencyTotals(currencyAmounts(rows)),
      deposits: formatCurrencyTotals(currencyAmounts(rows.filter((row) => isTransactionType(row, 'DEPOSIT')))),
      withdrawals: formatCurrencyTotals(currencyAmounts(rows.filter((row) => isTransactionType(row, 'WITHDRAWAL')))),
      transfers: formatCurrencyTotals(currencyAmounts(rows.filter((row) => isTransactionType(row, 'TRANSFER', 'PAYMENT')))),
      balances: formatCurrencyTotals(
        (accounts.data ?? []).map((row) => ({ amount: row.balance, currency: row.currency })),
      ),
      ledgerDebits: formatCurrencyTotals(
        entries.map((entry) => ({ amount: ledgerDebitAmount(entry), currency: entry.currency })),
      ),
      ledgerCredits: formatCurrencyTotals(
        entries.map((entry) => ({ amount: ledgerCreditAmount(entry), currency: entry.currency })),
      ),
      depositCount: rows.filter((row) => isTransactionType(row, 'DEPOSIT')).length,
      withdrawalCount: rows.filter((row) => isTransactionType(row, 'WITHDRAWAL')).length,
    };
  }, [recent.data, accounts.data, ledgerEntries.data]);

  const columns: Column<Transaction>[] = [
    {
      key: 'reference',
      label: 'Reference',
      render: (row) => <span className="mono">{row.reference}</span>,
    },
    {
      key: 'type',
      label: 'Type',
      render: (row) => <StatusBadge status={row.type} />,
    },
    {
      key: 'account',
      label: 'Account',
      render: (row) => (
        <span className="stacked-cell">
          <span>{maskAccount(row.sourceAccountNumber || row.targetAccountNumber)}</span>
          <small>{row.description || 'No description'}</small>
        </span>
      ),
    },
    {
      key: 'amount',
      label: 'Amount',
      align: 'right',
      render: (row) => <strong>{formatCurrency(row.amount, row.currency)}</strong>,
    },
    {
      key: 'status',
      label: 'Status',
      render: (row) => <StatusBadge status={row.status} />,
    },
    {
      key: 'createdAt',
      label: 'Created',
      render: (row) => <span className="muted">{formatDateTime(row.createdAt)}</span>,
    },
  ];

  function refreshAll() {
    analytics.refresh();
    recent.refresh();
    accounts.refresh();
    ledgerEntries.refresh();
  }

  return (
    <div className="page">
      <PageHeader
        eyebrow="Executive overview"
        title="Financial dashboard"
        description="Live operational metrics from the FinCore core banking API."
        actions={
          <Button variant="secondary" icon="refresh" onClick={refreshAll}>
            Refresh data
          </Button>
        }
      />

      {(analytics.error || recent.error || accounts.error || ledgerEntries.error) && (
        <Alert onClose={refreshAll}>
          {errorMessage(analytics.error ?? recent.error ?? accounts.error ?? ledgerEntries.error)}. Select dismiss to retry.
        </Alert>
      )}

      <div className="stat-grid">
        <StatCard
          label="Transaction volume"
          value={totals.transactions}
          caption={`${formatNumber(totals.depositCount)} deposits`}
          icon="transactions"
          tone="gold"
        />
        <StatCard
          label="Total account balance"
          value={totals.balances}
          caption={`${formatNumber(summary?.activeAccounts ?? 0)} active accounts`}
          icon="wallet"
          tone="blue"
        />
        <StatCard
          label="Transfer volume"
          value={totals.transfers}
          caption={`${formatNumber(totals.withdrawalCount)} withdrawals`}
          icon="payments"
          tone="green"
        />
        <StatCard
          label="Cases requiring review"
          value={formatNumber(summary?.openRiskCases ?? 0)}
          caption={`Average score ${formatNumber(summary?.avgRiskScore ?? 0)}`}
          icon="shield"
          tone="warning"
        />
      </div>

      <div className="dashboard-grid">
        <Card
          title="Transaction volume trend"
          subtitle="Monthly totals processed across the platform"
          className="span-two"
        >
          {trends.length > 0 ? (
            <LineChart
              labels={trends.map((item) => item.period)}
              values={trends.map((item) => item.total)}
              label="Volume"
              asCurrency={false}
            />
          ) : (
            <EmptyState title="No trend data" description="Monthly activity will appear after transactions are posted." />
          )}
        </Card>
        <Card title="Activity by type" subtitle="Distribution of recorded transactions">
          {byType.length > 0 ? (
            <DoughnutChart labels={byType.map((item) => item.type)} values={byType.map((item) => item.total)} asCurrency={false} />
          ) : (
            <EmptyState title="No breakdown yet" description="Transaction types will appear once activity is recorded." />
          )}
        </Card>
      </div>

      <div className="metrics-grid">
        <Card title="Ledger posture" subtitle="Posting totals from the general ledger">
          <div className="metric-list">
            <div><span>Ledger debits</span><strong>{totals.ledgerDebits}</strong></div>
            <div><span>Ledger credits</span><strong>{totals.ledgerCredits}</strong></div>
            <div><span>Failed transactions</span><strong>{formatNumber(summary?.failedTransactionVolume ?? 0)}</strong></div>
            <div><span>Reconciliation status</span><StatusBadge status={summary?.reconciliationStatus} /></div>
          </div>
        </Card>
        <Card title="Operational health" subtitle="Signals that support daily control decisions">
          <div className="health-grid">
            <div className="health-tile">
              <span>Deposits</span>
              <strong>{totals.deposits}</strong>
            </div>
            <div className="health-tile">
              <span>Withdrawals</span>
              <strong>{totals.withdrawals}</strong>
            </div>
            <div className="health-tile">
              <span>Open risk cases</span>
              <strong>{formatNumber(summary?.openRiskCases ?? 0)}</strong>
            </div>
            <div className="health-tile">
              <span>Avg risk score</span>
              <strong>{formatNumber(summary?.avgRiskScore ?? 0)}</strong>
            </div>
          </div>
        </Card>
      </div>

      <Card
        title="Recent transactions"
        subtitle="Latest activity reported by the transaction service"
        actions={<Button variant="ghost" size="sm" icon="refresh" onClick={recent.refresh}>Reload</Button>}
      >
        <Table
          columns={columns}
          data={recent.data ?? []}
          rowKey={(row) => row.id ?? row.reference}
          loading={recent.loading}
          empty={<EmptyState title="No recent transactions" description="New transactions will appear here as they are recorded." />}
        />
      </Card>
    </div>
  );
}
