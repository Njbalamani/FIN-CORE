import { useMemo, useState, type FormEvent } from 'react';
import { Alert, Badge, Button, Card, EmptyState, Field, PageHeader, SelectField, StatCard, StatusBadge, Table, TextareaField, type Column } from '../components/ui';
import { api, errorMessage } from '../lib/api';
import { formatCurrency, formatCurrencyTotals, formatDateTime, formatNumber, idempotencyKey, maskAccount } from '../lib/format';
import { distinct, sortRows, type SortDirection } from '../lib/table';
import type { Payment } from '../lib/types';
import { useToast } from '../lib/toast';
import { useApi } from '../lib/useApi';

export function Payments() {
  const toast = useToast();
  const payments = useApi<Payment[]>('/api/payments/recent');
  const [sourceAccountNumber, setSourceAccountNumber] = useState('');
  const [targetAccountNumber, setTargetAccountNumber] = useState('');
  const [amount, setAmount] = useState('');
  const [method, setMethod] = useState('BANK_TRANSFER');
  const [description, setDescription] = useState('');
  const [key, setKey] = useState<string>(idempotencyKey);
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [submitSuccess, setSubmitSuccess] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState('all');
  const [methodFilter, setMethodFilter] = useState('all');
  const [sortDirection, setSortDirection] = useState<SortDirection>('desc');

  const statuses = useMemo(() => distinct(payments.data ?? [], (row) => row.status), [payments.data]);
  const methods = useMemo(() => distinct(payments.data ?? [], (row) => row.method ?? 'Standard'), [payments.data]);

  const filtered = useMemo(() => {
    const query = search.trim().toLowerCase();
    const rows = (payments.data ?? []).filter((row) => {
      const matches = !query || [row.reference, row.description, row.sourceAccountNumber, row.targetAccountNumber, row.method]
        .some((value) => (value ?? '').toLowerCase().includes(query));
      return matches && (status === 'all' || row.status === status) && (methodFilter === 'all' || (row.method ?? 'Standard') === methodFilter);
    });
    return sortRows(rows, (row) => row.createdAt, sortDirection);
  }, [payments.data, search, status, methodFilter, sortDirection]);

  const columns: Column<Payment>[] = [
    {
      key: 'reference',
      label: 'Reference',
      render: (row) => <span className="mono">{row.reference}</span>,
    },
    {
      key: 'route',
      label: 'Payment route',
      render: (row) => (
        <span className="stacked-cell">
          <span>{maskAccount(row.sourceAccountNumber)}</span>
          <small>{maskAccount(row.targetAccountNumber)}</small>
        </span>
      ),
    },
    {
      key: 'method',
      label: 'Method',
      render: (row) => <Badge tone="info">{row.method ?? 'Standard'}</Badge>,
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

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitError(null);
    setSubmitSuccess(null);
    const numericAmount = Number(amount);
    if (!Number.isFinite(numericAmount) || numericAmount <= 0) {
      setSubmitError('Enter an amount greater than zero.');
      return;
    }
    if (!sourceAccountNumber.trim() || !targetAccountNumber.trim()) {
      setSubmitError('Both source and target accounts are required.');
      return;
    }
    setSubmitting(true);
    try {
      await api.post<unknown>('/api/payments', {
        idempotencyKey: key,
        sourceAccountNumber: sourceAccountNumber.trim(),
        targetAccountNumber: targetAccountNumber.trim(),
        amount: numericAmount,
        method,
        description: description.trim(),
      });
      const message = `Payment instruction submitted via ${method} using key ${key}.`;
      setSubmitSuccess(message);
      toast.success(message);
      setAmount('');
      setDescription('');
      setKey(idempotencyKey());
      payments.refresh();
    } catch (caught) {
      const message = errorMessage(caught);
      setSubmitError(message);
      toast.error(message);
    } finally {
      setSubmitting(false);
    }
  }

  const totalVolume = formatCurrencyTotals(
    (payments.data ?? []).map((row) => ({ amount: row.amount, currency: row.currency })),
  );
  const completedCount = (payments.data ?? []).filter((row) => row.status.toLowerCase() === 'completed').length;

  return (
    <div className="page">
      <PageHeader
        eyebrow="Payment operations"
        title="Payment Management"
        description="Initiate payments and monitor settlement status across methods."
        actions={<Button variant="secondary" icon="refresh" onClick={payments.refresh}>Refresh</Button>}
      />

      {payments.error && <Alert onClose={payments.refresh}>{errorMessage(payments.error)}</Alert>}

      <div className="stat-grid stat-grid--three">
        <StatCard label="Payments loaded" value={formatNumber(payments.data?.length ?? 0)} icon="payments" tone="gold" />
        <StatCard label="Total payment volume" value={totalVolume} icon="wallet" tone="blue" />
        <StatCard label="Completed payments" value={formatNumber(completedCount)} icon="check" tone="green" />
      </div>

      <Card title="Initiate payment" subtitle="Idempotent payment submission with method selection">
        {submitError && <Alert onClose={() => setSubmitError(null)}>{submitError}</Alert>}
        {submitSuccess && <Alert kind="success" onClose={() => setSubmitSuccess(null)}>{submitSuccess}</Alert>}
        <form className="form-grid form-grid--six" onSubmit={submit}>
          <Field label="Source account number" value={sourceAccountNumber} onChange={(event) => setSourceAccountNumber(event.target.value)} placeholder="Required" />
          <Field label="Target account number" value={targetAccountNumber} onChange={(event) => setTargetAccountNumber(event.target.value)} placeholder="Required" />
          <Field label="Amount" type="number" min="0" step="0.01" value={amount} onChange={(event) => setAmount(event.target.value)} placeholder="0.00" required />
            <SelectField label="Method" value={method} onChange={(event) => setMethod(event.target.value)}>
              <option value="BANK_TRANSFER">Bank transfer</option>
              <option value="CARD">Card</option>
              <option value="DIRECT_DEBIT">Direct debit</option>
              <option value="WALLET">Wallet</option>
            </SelectField>
          <Field label="Idempotency key" value={key} readOnly className="field--mono" hint="Generated with crypto.randomUUID()" />
          <div className="form-grid__actions form-grid__actions--split">
            <Button type="button" variant="ghost" icon="refresh" onClick={() => setKey(idempotencyKey())}>New key</Button>
            <Button type="submit" loading={submitting} icon="plus">Submit payment</Button>
          </div>
          <div className="form-grid__full">
            <TextareaField label="Description" value={description} onChange={(event) => setDescription(event.target.value)} rows={2} placeholder="Payment reference for operations" />
          </div>
        </form>
      </Card>

      <Card
        title="Payment activity"
        subtitle="Recent payments with search, filters, and sorting"
        actions={
          <div className="toolbar">
            <div className="search-box">
              <span className="search-box__icon">⌕</span>
              <input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Search payments" aria-label="Search payments" />
            </div>
            <select value={status} onChange={(event) => setStatus(event.target.value)} aria-label="Filter by status">
              <option value="all">All statuses</option>
              {statuses.map((value) => <option key={value} value={value}>{value}</option>)}
            </select>
            <select value={methodFilter} onChange={(event) => setMethodFilter(event.target.value)} aria-label="Filter by method">
              <option value="all">All methods</option>
              {methods.map((value) => <option key={value} value={value}>{value}</option>)}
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
          loading={payments.loading}
          empty={<EmptyState title="No payments found" description="Payments will appear here as they are initiated." />}
        />
      </Card>
    </div>
  );
}
