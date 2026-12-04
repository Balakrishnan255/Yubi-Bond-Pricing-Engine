export function formatCurrency(value: number | null | undefined, currency: string): string {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return '—';
  }
  try {
    return new Intl.NumberFormat('en-US', {
      style: 'currency',
      currency,
    }).format(value);
  } catch {
    return `${currency} ${value}`;
  }
}

export function formatDecimal(
  value: number | null | undefined,
  minFractionDigits = 2,
  maxFractionDigits = 8
): string {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return '—';
  }
  return new Intl.NumberFormat('en-US', {
    minimumFractionDigits: minFractionDigits,
    maximumFractionDigits: maxFractionDigits,
  }).format(value);
}

/**
 * Formats decimal-fraction rates (e.g. 0.08 -> "8.0000%").
 */
export function formatFractionAsPercent(
  fraction: number | null | undefined,
  decimals = 4
): string {
  if (fraction === null || fraction === undefined || Number.isNaN(fraction)) {
    return '—';
  }
  return `${(fraction * 100).toFixed(decimals)}%`;
}

/**
 * Formats backend percentage-point metrics (e.g. 1.0000 -> "+1.0000%").
 */
export function formatPercentagePoints(
  pctPoints: number | null | undefined,
  decimals = 4
): string {
  if (pctPoints === null || pctPoints === undefined || Number.isNaN(pctPoints)) {
    return '—';
  }
  const sign = pctPoints > 0 ? '+' : '';
  return `${sign}${pctPoints.toFixed(decimals)}%`;
}

export function formatTimestamp(iso: string | null | undefined): string {
  if (!iso) {
    return '—';
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  return date.toISOString().replace('T', ' ').replace(/\.\d+Z$/, ' UTC');
}

export function formatEnumLabel(value: string): string {
  return value.replace(/_/g, ' ');
}

export function todayIsoDate(): string {
  return new Date().toISOString().slice(0, 10);
}
