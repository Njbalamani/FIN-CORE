import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Alert, Button, Card, EmptyState, Field, PageHeader, StatCard, StatusBadge, Table, TextareaField, type Column } from '../components/ui';
import { api, errorMessage } from '../lib/api';
import { daysAgoInput, formatCurrency, formatDateTime, formatNumber, displayValue, toIsoRange } from '../lib/format';
import type { ReconciliationEntry, ReconciliationRun } from '../lib/types';
import { useToast } from '../lib/toast';
import { useApi } from '../lib/useApi';

function entryKey(entry: ReconciliationEntry): string {
  return String(entry.id ?? entry.entryId ?? entry.reference ?? `${entry.amount ?? ''}-${entry.description ?? ''}`);
}

function referenceOf(entry: ReconciliationEntry): string {
  return String(entry.id ?? entry.entryId ?? entry.reference ?? '');
}

function isUnmatched(entry: ReconciliationEntry): boolean {
  const status = (entry.status ?? '').toLowerCase();
  if (typeof entry.matched === 'boolean') {
    return !entry.matched;
  }
  return status.includes('unmatched') || status.includes('open') || status === 'exception';
}

export function Reconciliation() {
  const toast = useToast();
  const history = useApi<ReconciliationRun[]>('/api/reconciliation/history');
  const [from, setFrom] = useState(daysAgoInput(30));
  const [to, setTo] = useState(daysAgoInput(0));
  const [notes, setNotes] = useState('');
  const [running, setRunning] = useState(false);
  const [runError, setRunError] = useState<string | null>(null);
  const [runSuccess, setRunSuccess] = useState<string | null>(null);
  const [selectedId, setSelectedId] = useState<string | number | null>(null);
  const [adjustEntry, setAdjustEntry] = useState('');
  const [adjustAmount, setAdjustAmount] = useState('');
  const [adjustNotes, setAdjustNotes] = useState('');
  const [adjusting, setAdjusting] = useState(false);
  const [adjustError, setAdjustError] = useState<string | null>(null);
  const [adjustSuccess, setAdjustSuccess] = useState<string | null>(null);

  useEffect(() => {
    if (selectedId === null && history.data && history.data.length > 0) {
      setSelectedId(history.data[0].id);
    }
  }, [history.data, selectedId]);

  const selected = useMemo(
    () => (history.data ?? []).find((run) => String(run.id) === String(selectedId)) ?? null,
    [history.data, selectedId],
  );

  const unmatched = useMemo(
    () => (selected?.entries ?? []).filter(isUnmatched),
    [selected],
  );

  const historyColumns: Column<ReconciliationRun>[] = [
    { key: 'id', label: 'Run', render: (row) => <span className="mono">#{row.id}</span> },
    { key: 'status', label: 'Status', render: (row) => <StatusBadge status={row.status} /> },
    { key: 'matched', label: 'Matched', align: 'right', render: (row) => formatNumber(row.matchedCount) },
    { key: 'unmatched', label: 'Unmatched', align: 'right', render: (row) => <strong>{formatNumber(row.unmatchedCount)}</strong> },
    { key: 'period', label: 'Period', render: (row) => <span className="muted">{row.from ? formatDateTime(row.from) : '—'} → {row.to ? formatDateTime(row.to) : '—'}</span> },
    { key: 'created', label: 'Created', render: (row) => <span className="muted">{formatDateTime(row.createdAt ?? row.runAt)}</span> },
    {
      key: 'action',
      label: 'Review',
      render: (row) => (
        <Button variant={String(row.id) === String(selectedId) ? 'primary' : 'ghost'} size="sm" onClick={() => { setSelectedId(row.id); setAdjustEntry(''); setAdjustError(null); setAdjustSuccess(null); }}>
          {String(row.id) === String(selectedId) ? 'Selected' : 'Open'}
        </Button>
      ),
    },
  ];

  const entryColumns: Column<ReconciliationEntry>[] = [
    { key: 'reference', label: 'Reference', render: (row) => <span className="mono">{row.reference ?? row.id ?? '—'}</span> },
    { key: 'account', label: 'Account', render: (row) => <span className="mono">{row.accountNumber || '—'}</span> },
    { key: 'date', label: 'Date', render: (row) => <span className="muted">{formatDateTime(row.date ?? row.createdAt)}</span> },
    { key: 'description', label: 'Description', render: (row) => row.description || row.reason || '—' },
    { key: 'direction', label: 'Direction', render: (row) => <span className="capitalize">{row.side ?? row.direction ?? '—'}</span> },
    { key: 'amount', label: 'Amount', align: 'right', render: (row) => <strong>{formatCurrency(row.amount)}</strong> },
    { key: 'status', label: 'Status', render: (row) => <StatusBadge status={row.status ?? (row.matched ? 'Matched' : 'Unmatched')} /> },
    {
      key: 'action',
      label: 'Adjust',
      render: (row) => (
        <Button
          variant="ghost"
          size="sm"
          onClick={() => {
            setAdjustEntry(referenceOf(row));
            setAdjustAmount(String(Math.abs(row.amount ?? 0)));
            setAdjustError(null);
            setAdjustSuccess(null);
          }}
        >
          Prepare
        </Button>
      ),
    },
  ];

  async function runReconciliation(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setRunError(null);
    setRunSuccess(null);
    setRunning(true);
    try {
      await api.post<ReconciliationRun>('/api/reconciliation/run', {
        from: toIsoRange(from),
        to: toIsoRange(to, true),
        notes: notes.trim(),
      });
      const message = `Reconciliation run completed for ${from} to ${to}.`;
      setRunSuccess(message);
      toast.success(message);
      setNotes('');
      history.refresh();
    } catch (caught) {
      const message = errorMessage(caught);
      setRunError(message);
      toast.error(message);
    } finally {
      setRunning(false);
    }
  }

  async function submitAdjustment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setAdjustError(null);
    setAdjustSuccess(null);
    if (!selected || !adjustEntry) {
      setAdjustError('Select a reconciliation run and an unmatched entry.');
      return;
    }
    const numericAmount = Number(adjustAmount);
    if (!Number.isFinite(numericAmount) || numericAmount <= 0) {
      setAdjustError('Enter an adjustment amount greater than zero.');
      return;
    }
    setAdjusting(true);
    try {
      await api.post<unknown>(
        `/api/reconciliation/${encodeURIComponent(String(selected.id))}/entries/${encodeURIComponent(adjustEntry)}/adjust`,
        { amount: numericAmount, notes: adjustNotes.trim() },
      );
      const message = `Adjustment recorded for reference ${adjustEntry}. The audit note has been included.`;
      setAdjustSuccess(message);
      toast.success(message);
      setAdjustEntry('');
      setAdjustAmount('');
      setAdjustNotes('');
      history.refresh();
    } catch (caught) {
      const message = errorMessage(caught);
      setAdjustError(message);
      toast.error(message);
    } finally {
      setAdjusting(false);
    }
  }

  return (
    <div className="page">
      <PageHeader
        eyebrow="Control and assurance"
        title="Reconciliation"
        description="Run comparisons, review unmatched entries, and document adjustments."
        actions={<Button variant="secondary" icon="refresh" onClick={history.refresh}>Refresh</Button>}
      />

      {history.error && <Alert onClose={history.refresh}>{errorMessage(history.error)}</Alert>}

      <div className="stat-grid stat-grid--three">
        <StatCard label="Reconciliation runs" value={formatNumber(history.data?.length ?? 0)} icon="reconciliation" tone="gold" />
        <StatCard label="Matched entries" value={formatNumber((history.data ?? []).reduce((sum, run) => sum + run.matchedCount, 0))} icon="check" tone="green" />
        <StatCard label="Open exceptions" value={formatNumber((history.data ?? []).reduce((sum, run) => sum + run.unmatchedCount, 0))} icon="alert" tone="warning" />
      </div>

      <Card title="Run reconciliation" subtitle="Compare ledger activity for a defined period">
        {runError && <Alert onClose={() => setRunError(null)}>{runError}</Alert>}
        {runSuccess && <Alert kind="success" onClose={() => setRunSuccess(null)}>{runSuccess}</Alert>}
        <form className="form-grid form-grid--four" onSubmit={runReconciliation}>
          <Field label="From" type="date" value={from} onChange={(event) => setFrom(event.target.value)} required />
          <Field label="To" type="date" value={to} onChange={(event) => setTo(event.target.value)} required />
          <Field label="Run notes" value={notes} onChange={(event) => setNotes(event.target.value)} placeholder="Optional context for this run" />
          <div className="form-grid__actions"><Button type="submit" loading={running} icon="refresh">Run reconciliation</Button></div>
        </form>
      </Card>

      <Card title="Reconciliation history" subtitle="Select a run to inspect its entries">
        <Table
          columns={historyColumns}
          data={history.data ?? []}
          rowKey={(row) => row.id}
          loading={history.loading}
          empty={<EmptyState title="No runs recorded" description="Run a reconciliation to begin reviewing matched and unmatched activity." />}
        />
      </Card>

      <div className="two-column-grid">
        <Card
          title={`Unmatched entries${selected ? ` · run #${selected.id}` : ''}`}
          subtitle={selected?.notes || 'Prepare an adjustment with a supporting audit note'}
        >
          {selected && selected.entries.length === 0 && (
            <Alert kind="info">All entries in this run are matched.</Alert>
          )}
          <Table
            columns={entryColumns}
            data={unmatched}
            rowKey={(row) => entryKey(row)}
            loading={history.loading}
            empty={<EmptyState title="No unmatched entries" description="Select another run or prepare a new reconciliation." />}
            compact
          />
        </Card>

        <Card title="Adjust unmatched entry" subtitle="Adjustments are recorded with an audit note">
          {adjustError && <Alert onClose={() => setAdjustError(null)}>{adjustError}</Alert>}
          {adjustSuccess && <Alert kind="success" onClose={() => setAdjustSuccess(null)}>{adjustSuccess}</Alert>}
          <form className="form-stack" onSubmit={submitAdjustment}>
            <Field label="Entry reference" value={adjustEntry} onChange={(event) => setAdjustEntry(event.target.value)} placeholder="Select an entry from the table" />
            <Field label="Adjustment amount" type="number" min="0" step="0.01" value={adjustAmount} onChange={(event) => setAdjustAmount(event.target.value)} placeholder="0.00" />
            <TextareaField
              label="Audit note"
              value={adjustNotes}
              onChange={(event) => setAdjustNotes(event.target.value)}
              rows={4}
              placeholder="Explain the reason for the adjustment and the evidence reviewed"
            />
            <Button type="submit" loading={adjusting} icon="check">Record adjustment</Button>
          </form>
          {selected && (
            <div className="detail-panel">
              <div><span>Run status</span><StatusBadge status={selected.status} /></div>
              <div><span>Matched</span><strong>{formatNumber(selected.matchedCount)}</strong></div>
              <div><span>Unmatched</span><strong>{formatNumber(selected.unmatchedCount)}</strong></div>
              <div><span>Run notes</span><strong>{displayValue(selected.notes)}</strong></div>
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
