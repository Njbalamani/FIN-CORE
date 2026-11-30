import { useMemo, useRef, useState, type FormEvent, type KeyboardEvent } from 'react';
import { Alert, Badge, Button, Card, EmptyState, Field, PageHeader, SelectField, StatCard, StatusBadge, Table, TextareaField, type Column } from '../components/ui';
import { api, errorMessage } from '../lib/api';
import { formatCurrency, formatCurrencyTotals, formatDateTime, formatNumber, idempotencyKey, maskAccount } from '../lib/format';
import { distinct, sortRows, type SortDirection } from '../lib/table';
import type { Transaction } from '../lib/types';
import { useToast } from '../lib/toast';
import { useApi } from '../lib/useApi';

type TransactionMode = 'deposit' | 'withdraw' | 'transfer';

const endpointByMode: Record<TransactionMode, string> = {
  deposit: '/api/transactions/deposit',
  withdraw: '/api/transactions/withdraw',
  transfer: '/api/transactions/transfer',
};

const transactionModes: TransactionMode[] = ['deposit', 'withdraw', 'transfer'];

function transactionTabId(value: TransactionMode): string {
  return `transaction-tab-${value}`;
}

function transactionPanelId(value: TransactionMode): string {
  return `transaction-panel-${value}`;
}

export function Transactions() {
  const toast = useToast();
  const transactions = useApi<Transaction[]>('/api/transactions/recent');
  const [mode, setMode] = useState<TransactionMode>('deposit');
  const [sourceAccountNumber, setSourceAccountNumber] = useState('');
  const [targetAccountNumber, setTargetAccountNumber] = useState('');
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [category, setCategory] = useState('General');
  const [key, setKey] = useState<string>(idempotencyKey);
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [submitSuccess, setSubmitSuccess] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [type, setType] = useState('all');
  const [status, setStatus] = useState('all');
  const [sortKey, setSortKey] = useState<'createdAt' | 'amount' | 'reference'>('createdAt');
  const [sortDirection, setSortDirection] = useState<SortDirection>('desc');
  const tabRefs = useRef<Record<TransactionMode, HTMLButtonElement | null>>({
    deposit: null,
    withdraw: null,
    transfer: null,
  });

  const types = useMemo(() => distinct(transactions.data ?? [], (row) => row.type), [transactions.data]);
  const statuses = useMemo(() => distinct(transactions.data ?? [], (row) => row.status), [transactions.data]);

  const filtered = useMemo(() => {
    const query = search.trim().toLowerCase();
    const rows = (transactions.data ?? []).filter((row) => {
      const matches = !query || [row.reference, row.description, row.sourceAccountNumber, row.targetAccountNumber]
        .some((value) => value.toLowerCase().includes(query));
      return matches && (type === 'all' || row.type === type) && (status === 'all' || row.status === status);
    });
    return sortRows(rows, (row) => row[sortKey], sortDirection);
  }, [transactions.data, search, type, status, sortKey, sortDirection]);

  const totalAmount = formatCurrencyTotals(
    (transactions.data ?? []).map((row) => ({ amount: row.amount, currency: row.currency })),
  );
  const failedCount = (transactions.data ?? []).filter((row) => row.status.toLowerCase().includes('fail')).length;

  const columns: Column<Transaction>[] = [
    {
      key: 'reference',
      label: 'Reference',
      render: (row) => <span className="mono">{row.reference}</span>,
    },
    {
      key: 'type',
      label: 'Type',
      render: (row) => <Badge tone="info">{row.type}</Badge>,
    },
    {
      key: 'route',
      label: 'Account route',
      render: (row) => (
        <span className="stacked-cell">
          <span>{maskAccount(row.sourceAccountNumber)}</span>
          <small>{maskAccount(row.targetAccountNumber)}</small>
        </span>
      ),
    },
    {
      key: 'description',
      label: 'Description',
      render: (row) => row.description || <span className="muted">No description</span>,
    },
    {
      key: 'amount',
      label: 'Amount',
      align: 'right',
      render: (row) => (
        <span className="stacked-cell stacked-cell--right">
          <strong>{formatCurrency(row.amount, row.currency)}</strong>
          <small>Fee {formatCurrency(row.fee, row.currency)}</small>
        </span>
      ),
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

  function selectMode(value: TransactionMode) {
    setMode(value);
    setSubmitError(null);
    setSubmitSuccess(null);
  }

  function handleTabKeyDown(event: KeyboardEvent<HTMLButtonElement>, current: TransactionMode) {
    const currentIndex = transactionModes.indexOf(current);
    let nextIndex: number | null = null;
    if (event.key === 'ArrowRight') {
      nextIndex = (currentIndex + 1) % transactionModes.length;
    } else if (event.key === 'ArrowLeft') {
      nextIndex = (currentIndex - 1 + transactionModes.length) % transactionModes.length;
    } else if (event.key === 'Home') {
      nextIndex = 0;
    } else if (event.key === 'End') {
      nextIndex = transactionModes.length - 1;
    }
    if (nextIndex === null) {
      return;
    }
    event.preventDefault();
    const nextMode = transactionModes[nextIndex];
    selectMode(nextMode);
    tabRefs.current[nextMode]?.focus();
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitError(null);
    setSubmitSuccess(null);
    const numericAmount = Number(amount);
    if (!Number.isFinite(numericAmount) || numericAmount <= 0) {
      setSubmitError('Enter an amount greater than zero.');
      return;
    }
    if (mode !== 'deposit' && !sourceAccountNumber.trim()) {
      setSubmitError('A source account is required for this transaction.');
      return;
    }
    if (mode !== 'withdraw' && !targetAccountNumber.trim()) {
      setSubmitError('A target account is required for this transaction.');
      return;
    }

    setSubmitting(true);
    try {
      await api.post<unknown>(endpointByMode[mode], {
        idempotencyKey: key,
        sourceAccountNumber: mode === 'deposit' ? targetAccountNumber.trim() : sourceAccountNumber.trim(),
        targetAccountNumber: mode === 'withdraw' ? sourceAccountNumber.trim() : targetAccountNumber.trim(),
        amount: numericAmount,
        description: description.trim(),
        category,
      });
      const message = `${mode.charAt(0).toUpperCase() + mode.slice(1)} instruction submitted with idempotency key ${key}.`;
      setSubmitSuccess(message);
      toast.success(message);
      setAmount('');
      setDescription('');
      setKey(idempotencyKey());
      transactions.refresh();
    } catch (caught) {
      const message = errorMessage(caught);
      setSubmitError(message);
      toast.error(message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="page">
      <PageHeader
        eyebrow="Money movement"
        title="Transaction Center"
        description="Initiate and monitor deposits, withdrawals, and transfers."
        actions={<Button variant="secondary" icon="refresh" onClick={transactions.refresh}>Refresh</Button>}
      />

      {transactions.error && <Alert onClose={transactions.refresh}>{errorMessage(transactions.error)}</Alert>}

      <div className="stat-grid stat-grid--three">
        <StatCard label="Transactions loaded" value={formatNumber(transactions.data?.length ?? 0)} icon="transactions" tone="gold" />
        <StatCard label="Total observed volume" value={totalAmount} icon="chart" tone="blue" />
        <StatCard label="Failed transactions" value={formatNumber(failedCount)} icon="alert" tone="danger" />
      </div>

      <Card title="Initiate transaction" subtitle="Each submission carries a generated idempotency key">
        <div className="mode-switch" role="tablist" aria-label="Transaction type" aria-orientation="horizontal">
          {transactionModes.map((value) => (
            <button
              key={value}
              ref={(node) => { tabRefs.current[value] = node; }}
              id={transactionTabId(value)}
              type="button"
              role="tab"
              aria-selected={mode === value}
              aria-controls={transactionPanelId(value)}
              tabIndex={mode === value ? 0 : -1}
              className={mode === value ? 'mode-switch__item mode-switch__item--active' : 'mode-switch__item'}
              onClick={() => selectMode(value)}
              onKeyDown={(event) => handleTabKeyDown(event, value)}
            >
              {value.charAt(0).toUpperCase() + value.slice(1)}
            </button>
          ))}
        </div>

        {transactionModes.map((value) => (
          <div
            key={value}
            id={transactionPanelId(value)}
            role="tabpanel"
            aria-labelledby={transactionTabId(value)}
            hidden={mode !== value}
          >
            {mode === value && (
              <>
                {submitError && <Alert onClose={() => setSubmitError(null)}>{submitError}</Alert>}
                {submitSuccess && <Alert kind="success" onClose={() => setSubmitSuccess(null)}>{submitSuccess}</Alert>}

                <form className="form-grid form-grid--six" onSubmit={submit}>
                  {mode !== 'deposit' && (
                    <Field label="Source account number" value={sourceAccountNumber} onChange={(event) => setSourceAccountNumber(event.target.value)} placeholder="Required" />
                  )}
                  {mode !== 'withdraw' && (
                    <Field label="Target account number" value={targetAccountNumber} onChange={(event) => setTargetAccountNumber(event.target.value)} placeholder="Required" />
                  )}
                  <Field label="Amount" type="number" min="0" step="0.01" value={amount} onChange={(event) => setAmount(event.target.value)} placeholder="0.00" required />
                  <SelectField label="Category" value={category} onChange={(event) => setCategory(event.target.value)}>
                    <option value="General">General</option>
                    <option value="Operations">Operations</option>
                    <option value="Settlement">Settlement</option>
                    <option value="Treasury">Treasury</option>
                    <option value="Customer">Customer</option>
                  </SelectField>
                  <Field label="Idempotency key" value={key} readOnly className="field--mono" hint="Generated with crypto.randomUUID()" />
                  <div className="form-grid__actions form-grid__actions--split">
                    <Button type="button" variant="ghost" icon="refresh" onClick={() => setKey(idempotencyKey())}>New key</Button>
                    <Button type="submit" loading={submitting} icon="plus">Submit {mode}</Button>
                  </div>
                  <div className="form-grid__full">
                    <TextareaField label="Description" value={description} onChange={(event) => setDescription(event.target.value)} rows={2} placeholder="Operational context for this transaction" />
                  </div>
                </form>
              </>
            )}
          </div>
        ))}
      </Card>

      <Card
        title="Transaction ledger"
        subtitle="Recent records with filters and sorting"
        actions={
          <div className="toolbar">
            <div className="search-box">
              <span className="search-box__icon">⌕</span>
              <input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Search transactions" aria-label="Search transactions" />
            </div>
            <select value={type} onChange={(event) => setType(event.target.value)} aria-label="Filter by type">
              <option value="all">All types</option>
              {types.map((value) => <option key={value} value={value}>{value}</option>)}
            </select>
            <select value={status} onChange={(event) => setStatus(event.target.value)} aria-label="Filter by status">
              <option value="all">All statuses</option>
              {statuses.map((value) => <option key={value} value={value}>{value}</option>)}
            </select>
            <select value={sortKey} onChange={(event) => setSortKey(event.target.value as 'createdAt' | 'amount' | 'reference')} aria-label="Sort transactions">
              <option value="createdAt">Created</option>
              <option value="amount">Amount</option>
              <option value="reference">Reference</option>
            </select>
            <button type="button" className="sort-direction" onClick={() => setSortDirection((current) => current === 'asc' ? 'desc' : 'asc')} aria-label="Toggle sort direction">
              {sortDirection === 'asc' ? '↑' : '↓'}
            </button>
          </div>
        }
      >
        <Table
          columns={columns}
          data={filtered}
          rowKey={(row) => row.id ?? row.reference}
          loading={transactions.loading}
          empty={<EmptyState title="No transactions found" description="Try a different search or submit a new transaction." />}
        />
      </Card>
    </div>
  );
}
