import type { ButtonHTMLAttributes, InputHTMLAttributes, ReactNode, SelectHTMLAttributes, TextareaHTMLAttributes } from 'react';
import { Icon, type IconName } from './icons';

export type Tone = 'gold' | 'blue' | 'green' | 'success' | 'warning' | 'danger' | 'info' | 'neutral';

export function statusTone(status: string | undefined): Tone {
  const value = (status ?? '').toLowerCase();
  if (['completed', 'posted', 'active', 'approved', 'success', 'matched', 'resolved', 'healthy', 'valid', 'read'].includes(value)) {
    return 'success';
  }
  if (['pending', 'processing', 'open', 'in progress', 'under review', 'review', 'unread'].includes(value)) {
    return 'warning';
  }
  if (['failed', 'rejected', 'declined', 'unmatched', 'critical', 'breach', 'suspended', 'closed'].includes(value)) {
    return 'danger';
  }
  if (['transfer', 'debit', 'credit', 'deposit', 'withdrawal', 'payment'].includes(value)) {
    return 'info';
  }
  return 'neutral';
}

export function Badge({ children, tone = 'neutral' }: { children: ReactNode; tone?: Tone }) {
  return <span className={`badge badge--${tone}`}>{children}</span>;
}

export function StatusBadge({ status }: { status: string | undefined }) {
  return <Badge tone={statusTone(status)}>{status || 'Unknown'}</Badge>;
}

export function Card({
  title,
  subtitle,
  actions,
  children,
  className = '',
  bodyClassName = '',
}: {
  title?: ReactNode;
  subtitle?: ReactNode;
  actions?: ReactNode;
  children: ReactNode;
  className?: string;
  bodyClassName?: string;
}) {
  return (
    <section className={`card ${className}`.trim()}>
      {(title || actions) && (
        <header className="card__header">
          <div>
            {title && <h2 className="card__title">{title}</h2>}
            {subtitle && <p className="card__subtitle">{subtitle}</p>}
          </div>
          {actions && <div className="card__actions">{actions}</div>}
        </header>
      )}
      <div className={`card__body ${bodyClassName}`.trim()}>{children}</div>
    </section>
  );
}

export function PageHeader({
  eyebrow,
  title,
  description,
  actions,
}: {
  eyebrow?: string;
  title: string;
  description?: string;
  actions?: ReactNode;
}) {
  return (
    <header className="page-header">
      <div>
        {eyebrow && <span className="eyebrow">{eyebrow}</span>}
        <h1 className="page-title">{title}</h1>
        {description && <p className="page-description">{description}</p>}
      </div>
      {actions && <div className="page-actions">{actions}</div>}
    </header>
  );
}

type ButtonProps = Omit<ButtonHTMLAttributes<HTMLButtonElement>, 'children'> & {
  children: ReactNode;
  variant?: 'primary' | 'secondary' | 'ghost' | 'danger';
  size?: 'sm' | 'md';
  loading?: boolean;
  icon?: IconName;
};

export function Button({
  children,
  variant = 'primary',
  size = 'md',
  loading = false,
  icon,
  className = '',
  disabled,
  ...rest
}: ButtonProps) {
  return (
    <button
      className={`button button--${variant} button--${size} ${className}`.trim()}
      disabled={disabled || loading}
      {...rest}
    >
      {loading ? <span className="spinner" aria-hidden="true" /> : icon ? <Icon name={icon} size={16} /> : null}
      <span>{children}</span>
    </button>
  );
}

type FieldProps = Omit<InputHTMLAttributes<HTMLInputElement>, 'children'> & {
  label: string;
  hint?: string;
};

export function Field({ label, hint, className = '', ...rest }: FieldProps) {
  return (
    <label className={`field ${className}`.trim()}>
      <span className="field__label">{label}</span>
      <input className="field__control" {...rest} />
      {hint && <span className="field__hint">{hint}</span>}
    </label>
  );
}

type SelectFieldProps = Omit<SelectHTMLAttributes<HTMLSelectElement>, 'children'> & {
  label: string;
  children: ReactNode;
  hint?: string;
};

export function SelectField({ label, children, hint, className = '', ...rest }: SelectFieldProps) {
  return (
    <label className={`field ${className}`.trim()}>
      <span className="field__label">{label}</span>
      <select className="field__control" {...rest}>
        {children}
      </select>
      {hint && <span className="field__hint">{hint}</span>}
    </label>
  );
}

type TextareaFieldProps = Omit<TextareaHTMLAttributes<HTMLTextAreaElement>, 'children'> & {
  label: string;
  hint?: string;
};

export function TextareaField({ label, hint, className = '', ...rest }: TextareaFieldProps) {
  return (
    <label className={`field ${className}`.trim()}>
      <span className="field__label">{label}</span>
      <textarea className="field__control field__control--textarea" {...rest} />
      {hint && <span className="field__hint">{hint}</span>}
    </label>
  );
}

export function EmptyState({
  title = 'Nothing to display yet',
  description = 'Data will appear here once it is available from the API.',
  action,
}: {
  title?: string;
  description?: string;
  action?: ReactNode;
}) {
  return (
    <div className="empty-state">
      <div className="empty-state__mark">
        <Icon name="file" size={22} />
      </div>
      <h3>{title}</h3>
      <p>{description}</p>
      {action}
    </div>
  );
}

export function LoadingBlock({ label = 'Loading data' }: { label?: string }) {
  return (
    <div className="loading-block" role="status">
      <span className="spinner spinner--large" aria-hidden="true" />
      <span>{label}</span>
    </div>
  );
}

export function Alert({
  kind = 'error',
  children,
  onClose,
}: {
  kind?: 'error' | 'success' | 'info';
  children: ReactNode;
  onClose?: () => void;
}) {
  return (
    <div className={`alert alert--${kind}`} role={kind === 'error' ? 'alert' : 'status'}>
      <Icon name={kind === 'success' ? 'check' : kind === 'info' ? 'shield' : 'alert'} size={17} />
      <span>{children}</span>
      {onClose && (
        <button type="button" className="alert__close" onClick={onClose} aria-label="Dismiss">
          <Icon name="close" size={14} />
        </button>
      )}
    </div>
  );
}

export interface Column<T> {
  key: string;
  label: string;
  render: (row: T) => ReactNode;
  align?: 'left' | 'right' | 'center';
  className?: string;
}

export function Table<T>({
  columns,
  data,
  rowKey,
  loading = false,
  empty,
  onRowClick,
  compact = false,
}: {
  columns: Column<T>[];
  data: T[];
  rowKey: (row: T) => string | number;
  loading?: boolean;
  empty?: ReactNode;
  onRowClick?: (row: T) => void;
  compact?: boolean;
}) {
  if (loading) {
    return <LoadingBlock label="Loading records" />;
  }
  if (data.length === 0) {
    return empty ?? <EmptyState />;
  }
  return (
    <div className="table-scroll">
      <table className={`data-table ${compact ? 'data-table--compact' : ''}`.trim()}>
        <thead>
          <tr>
            {columns.map((column) => (
              <th
                key={column.key}
                className={`align-${column.align ?? 'left'} ${column.className ?? ''}`.trim()}
              >
                {column.label}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {data.map((row) => (
            <tr
              key={rowKey(row)}
              onClick={onRowClick ? () => onRowClick(row) : undefined}
              className={onRowClick ? 'data-table__row--clickable' : ''}
            >
              {columns.map((column) => (
                <td
                  key={column.key}
                  className={`align-${column.align ?? 'left'} ${column.className ?? ''}`.trim()}
                >
                  {column.render(row)}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

export function StatCard({
  label,
  value,
  caption,
  icon,
  tone = 'gold',
}: {
  label: string;
  value: ReactNode;
  caption?: ReactNode;
  icon: IconName;
  tone?: Tone;
}) {
  return (
    <div className="stat-card">
      <div className={`stat-card__icon stat-card__icon--${tone}`}>
        <Icon name={icon} size={20} />
      </div>
      <div className="stat-card__content">
        <span className="stat-card__label">{label}</span>
        <strong className="stat-card__value">{value}</strong>
        {caption && <span className="stat-card__caption">{caption}</span>}
      </div>
    </div>
  );
}

export function KeyValue({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className="key-value">
      <span>{label}</span>
      <strong>{value}</strong>
    </div>
  );
}
