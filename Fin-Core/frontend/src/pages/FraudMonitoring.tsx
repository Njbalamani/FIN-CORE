import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Alert, Badge, Button, Card, EmptyState, Field, PageHeader, SelectField, StatCard, StatusBadge, Table, TextareaField, type Column } from '../components/ui';
import { Icon } from '../components/icons';
import { api, errorMessage } from '../lib/api';
import { formatDateTime, formatNumber, toNumber } from '../lib/format';
import { distinct } from '../lib/table';
import type { RiskAssessment, RiskCase } from '../lib/types';
import { useToast } from '../lib/toast';
import { useApi } from '../lib/useApi';

function scoreOf(item: { score?: number; riskScore?: number }): number {
  return toNumber(item.score ?? item.riskScore ?? 0);
}

function subjectOf(item: {
  customerCode?: string;
  accountNumber?: string;
  entityId?: string;
  subject?: string;
  reference?: string;
  transaction?: { reference?: string };
}): string {
  return item.subject || item.customerCode || item.accountNumber || item.entityId || item.reference
    || item.transaction?.reference || 'Unassigned subject';
}

export function FraudMonitoring() {
  const toast = useToast();
  const assessments = useApi<RiskAssessment[]>('/api/risk/assessments');
  const cases = useApi<RiskCase[]>('/api/risk/cases');
  const [selectedId, setSelectedId] = useState<string | number | null>(null);
  const [status, setStatus] = useState('Open');
  const [assignedTo, setAssignedTo] = useState('');
  const [notes, setNotes] = useState('');
  const [resolution, setResolution] = useState('');
  const [updating, setUpdating] = useState(false);
  const [updateError, setUpdateError] = useState<string | null>(null);
  const [updateSuccess, setUpdateSuccess] = useState<string | null>(null);

  useEffect(() => {
    if (selectedId === null && cases.data && cases.data.length > 0) {
      applyCase(cases.data[0]);
    }
  }, [cases.data, selectedId]);

  const selected = useMemo(
    () => (cases.data ?? []).find((item) => String(item.id) === String(selectedId)) ?? null,
    [cases.data, selectedId],
  );

  const statuses = useMemo(() => distinct(cases.data ?? [], (row) => row.status), [cases.data]);
  const openCases = (cases.data ?? []).filter((row) => !row.status.toLowerCase().includes('closed') && !row.status.toLowerCase().includes('resolved')).length;
  const averageScore = (assessments.data ?? []).reduce((sum, row) => sum + scoreOf(row), 0) / Math.max(assessments.data?.length ?? 0, 1);
  const highIndicators = (assessments.data ?? []).filter((row) => scoreOf(row) >= 75).length;

  const assessmentColumns: Column<RiskAssessment>[] = [
    { key: 'id', label: 'Assessment', render: (row) => <span className="mono">#{row.id}</span> },
    { key: 'subject', label: 'Subject', render: (row) => subjectOf(row) },
    { key: 'type', label: 'Type', render: (row) => <Badge tone="info">{row.type ?? row.assessmentType ?? 'Signal'}</Badge> },
    { key: 'score', label: 'Score', align: 'right', render: (row) => <strong>{formatNumber(scoreOf(row))}</strong> },
    { key: 'level', label: 'Level', render: (row) => <Badge tone={scoreOf(row) >= 75 ? 'danger' : scoreOf(row) >= 45 ? 'warning' : 'success'}>{row.level ?? row.severity ?? (scoreOf(row) >= 75 ? 'Elevated' : 'Standard')}</Badge> },
    {
      key: 'reason',
      label: 'Indicator summary',
      render: (row) => row.indicators?.replace(/,/g, ', ')
        ?? row.description ?? row.reason ?? row.recommendation ?? 'No indicators recorded',
    },
    { key: 'created', label: 'Created', render: (row) => <span className="muted">{formatDateTime(row.createdAt)}</span> },
  ];

  const caseColumns: Column<RiskCase>[] = [
    { key: 'id', label: 'Case', render: (row) => <span className="mono">#{row.caseNumber ?? row.id}</span> },
    { key: 'subject', label: 'Subject', render: (row) => subjectOf(row) },
    { key: 'status', label: 'Status', render: (row) => <StatusBadge status={row.status} /> },
    { key: 'severity', label: 'Severity', render: (row) => <Badge tone={scoreOf(row) >= 75 ? 'danger' : 'warning'}>{row.severity ?? (scoreOf(row) >= 75 ? 'Elevated' : 'Standard')}</Badge> },
    { key: 'score', label: 'Score', align: 'right', render: (row) => formatNumber(scoreOf(row)) },
    { key: 'assigned', label: 'Assigned to', render: (row) => row.assignedTo || <span className="muted">Unassigned</span> },
    { key: 'opened', label: 'Opened', render: (row) => <span className="muted">{formatDateTime(row.openedAt ?? row.createdAt)}</span> },
    { key: 'action', label: 'Review', render: (row) => <Button variant={String(row.id) === String(selectedId) ? 'primary' : 'ghost'} size="sm" onClick={() => applyCase(row)}>{String(row.id) === String(selectedId) ? 'Selected' : 'Open'}</Button> },
  ];

  function applyCase(item: RiskCase) {
    setSelectedId(item.id);
    setStatus(item.status);
    setAssignedTo(item.assignedTo ?? '');
    setNotes(item.notes ?? '');
    setResolution(item.resolution ?? '');
    setUpdateError(null);
    setUpdateSuccess(null);
  }

  async function submitUpdate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selected) {
      setUpdateError('Select a case before submitting an update.');
      return;
    }
    setUpdating(true);
    setUpdateError(null);
    setUpdateSuccess(null);
    try {
      await api.patch<RiskCase>(`/api/risk/cases/${encodeURIComponent(String(selected.id))}`, {
        status,
        assignedTo: assignedTo.trim(),
        notes: notes.trim(),
        resolution: resolution.trim(),
      });
      const message = 'Case update recorded. Documented findings are available to the review team.';
      setUpdateSuccess(message);
      toast.success(message);
      cases.refresh();
    } catch (caught) {
      const message = errorMessage(caught);
      setUpdateError(message);
      toast.error(message);
    } finally {
      setUpdating(false);
    }
  }

  return (
    <div className="page">
      <PageHeader
        eyebrow="Risk operations"
        title="Fraud Monitoring"
        description="Assessment signals and investigation cases for qualified reviewers."
        actions={<Button variant="secondary" icon="refresh" onClick={() => { assessments.refresh(); cases.refresh(); }}>Refresh all</Button>}
      />

      <div className="review-banner">
        <span className="review-banner__icon"><Icon name="shield" size={24} /></span>
        <div>
          <strong>Human review required</strong>
          <p>
            Signals are indicators only. Every case requires human review before any conclusion or action;
            do not treat an assessment as an accusation.
          </p>
        </div>
      </div>

      {(assessments.error || cases.error) && (
        <Alert onClose={() => { assessments.refresh(); cases.refresh(); }}>
          {errorMessage(assessments.error ?? cases.error)}
        </Alert>
      )}

      <div className="stat-grid stat-grid--three">
        <StatCard label="Open cases" value={formatNumber(openCases)} icon="risk" tone="gold" />
        <StatCard label="Average assessment score" value={formatNumber(averageScore)} icon="chart" tone="blue" />
        <StatCard label="Elevated indicators" value={formatNumber(highIndicators)} icon="alert" tone="warning" />
      </div>

      <Card title="Risk assessments" subtitle="Automated indicators presented for analyst context">
        <Table
          columns={assessmentColumns}
          data={assessments.data ?? []}
          rowKey={(row) => row.id}
          loading={assessments.loading}
          empty={<EmptyState title="No assessments" description="Assessment signals will appear here when available." />}
        />
      </Card>

      <div className="two-column-grid two-column-grid--wide-left">
        <Card title="Investigation cases" subtitle="Case queue requiring documented human review">
          <Table
            columns={caseColumns}
            data={cases.data ?? []}
            rowKey={(row) => row.id}
            loading={cases.loading}
            empty={<EmptyState title="No cases open" description="No investigation cases are currently available." />}
            compact
          />
        </Card>

        <Card title="Case update" subtitle={selected ? `Case #${selected.caseNumber ?? selected.id}` : 'Select a case to update'}>
          {updateError && <Alert onClose={() => setUpdateError(null)}>{updateError}</Alert>}
          {updateSuccess && <Alert kind="success" onClose={() => setUpdateSuccess(null)}>{updateSuccess}</Alert>}
          <form className="form-stack" onSubmit={submitUpdate}>
            <SelectField label="Status" value={status} onChange={(event) => setStatus(event.target.value)}>
              {statuses.map((value) => <option key={value} value={value}>{value}</option>)}
              {!statuses.includes('OPEN') && <option value="OPEN">OPEN</option>}
              <option value="IN_REVIEW">IN_REVIEW</option>
              <option value="RESOLVED">RESOLVED</option>
              <option value="CLOSED">CLOSED</option>
            </SelectField>
            <Field label="Assigned to" value={assignedTo} onChange={(event) => setAssignedTo(event.target.value)} placeholder="Reviewer name" />
            <TextareaField label="Review notes" value={notes} onChange={(event) => setNotes(event.target.value)} rows={4} placeholder="Document what was reviewed and why" />
            <TextareaField label="Resolution" value={resolution} onChange={(event) => setResolution(event.target.value)} rows={3} placeholder="Document the outcome of human review" />
            <Button type="submit" loading={updating} icon="check">Save case update</Button>
          </form>
          {selected && (
            <div className="detail-panel">
              <div><span>Subject</span><strong>{subjectOf(selected)}</strong></div>
              <div><span>Current status</span><StatusBadge status={selected.status} /></div>
              <div><span>Assessment score</span><strong>{formatNumber(scoreOf(selected))}</strong></div>
              <div><span>Description</span><strong>{selected.description ?? 'No description provided'}</strong></div>
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
