export function formatCurrency(
  value: number | string | null | undefined,
  currency = 'USD',
): string {
  const amount = typeof value === 'number' ? value : Number(value);
  if (!Number.isFinite(amount)) {
    return '—';
  }
  let validCurrency = currency || 'USD';
  try {
    new Intl.NumberFormat('en-US', { style: 'currency', currency: validCurrency });
  } catch {
    validCurrency = 'USD';
  }
  return new Intl.NumberFormat('en-US', {
    style: 'currency',
    currency: validCurrency,
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(amount);
}

export interface CurrencyAmountEntry {
  amount: number | string | null | undefined;
  currency?: string | null;
}

export function formatCurrencyTotals(entries: readonly CurrencyAmountEntry[]): string {
  const totals = new Map<string, number>();
  for (const entry of entries) {
    const amount = typeof entry.amount === 'number' ? entry.amount : Number(entry.amount);
    if (!Number.isFinite(amount)) {
      continue;
    }
    const currency = (entry.currency ?? '').trim().toUpperCase();
    if (!currency) {
      continue;
    }
    totals.set(currency, (totals.get(currency) ?? 0) + amount);
  }
  if (totals.size === 0) {
    return '—';
  }
  const formatter = new Intl.NumberFormat('en-US', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  });
  return Array.from(totals, ([currency, amount]) => `${formatter.format(amount)} ${currency}`).join(' · ');
}

export function formatNumber(value: number | string | null | undefined): string {
  const amount = typeof value === 'number' ? value : Number(value);
  if (!Number.isFinite(amount)) {
    return '—';
  }
  return new Intl.NumberFormat('en-US', { maximumFractionDigits: 2 }).format(amount);
}

export function formatDate(value: string | null | undefined): string {
  if (!value) {
    return '—';
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return value;
  }
  return new Intl.DateTimeFormat('en-US', {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
  }).format(date);
}

export function formatDateTime(value: string | null | undefined): string {
  if (!value) {
    return '—';
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return value;
  }
  return new Intl.DateTimeFormat('en-US', {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date);
}

function localDateString(date: Date): string {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

function parseLocalDate(date: string): Date | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date.trim());
  if (!match) {
    return null;
  }
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  const parsed = new Date(year, month - 1, day, 0, 0, 0, 0);
  if (parsed.getFullYear() !== year || parsed.getMonth() !== month - 1 || parsed.getDate() !== day) {
    return null;
  }
  return parsed;
}

export function todayInput(): string {
  return localDateString(new Date());
}

export function todayLabel(): string {
  return todayInput();
}

export function daysAgoInput(days: number): string {
  const date = new Date();
  date.setHours(12, 0, 0, 0);
  date.setDate(date.getDate() - days);
  return localDateString(date);
}

export function toIsoRange(date: string, endOfDay = false): string {
  if (!date) {
    return '';
  }
  const start = parseLocalDate(date);
  if (!start) {
    return date;
  }
  const boundary = endOfDay
    ? new Date(start.getFullYear(), start.getMonth(), start.getDate(), 23, 59, 59, 999)
    : start;
  return boundary.toISOString();
}

export function maskAccount(accountNumber: string | undefined): string {
  if (!accountNumber) {
    return '—';
  }
  if (accountNumber.length <= 4) {
    return accountNumber;
  }
  return `•••• ${accountNumber.slice(-4)}`;
}

export function displayValue(value: unknown): string {
  if (value === null || value === undefined) {
    return '—';
  }
  if (typeof value === 'string') {
    return value;
  }
  if (typeof value === 'number' || typeof value === 'boolean') {
    return String(value);
  }
  try {
    return JSON.stringify(value);
  } catch {
    return String(value);
  }
}

export function toNumber(value: unknown): number {
  if (typeof value === 'number') {
    return Number.isFinite(value) ? value : 0;
  }
  if (typeof value === 'string') {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : 0;
  }
  return 0;
}

export function idempotencyKey(): string {
  return crypto.randomUUID();
}

export function initials(name: string | undefined): string {
  if (!name) {
    return 'FC';
  }
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part.charAt(0).toUpperCase())
    .join('');
}
