export type SortDirection = 'asc' | 'desc';

export function sortRows<T>(
  rows: T[],
  selector: (row: T) => string | number,
  direction: SortDirection,
): T[] {
  const factor = direction === 'asc' ? 1 : -1;
  return [...rows].sort((left, right) => {
    const a = selector(left);
    const b = selector(right);
    if (typeof a === 'number' && typeof b === 'number') {
      return (a - b) * factor;
    }
    return String(a).localeCompare(String(b), undefined, { numeric: true }) * factor;
  });
}

export function distinct<T>(rows: T[], selector: (row: T) => string): string[] {
  return Array.from(new Set(rows.map(selector).filter(Boolean))).sort((a, b) => a.localeCompare(b));
}
