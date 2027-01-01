export interface CostLine {
  unitCost?: string | null;
  quantity: number | null;
}

export function validCosts(currency: string, lines: CostLine[]): boolean {
  const code = currency.trim();
  if (code && !/^[a-zA-Z]{3}$/.test(code)) return false;
  if (lines.some(line => (line.unitCost ?? '').trim() !== '') && !code) return false;
  return lines.every(line => {
    const cost = (line.unitCost ?? '').trim();
    return !cost || /^\d{1,10}(\.\d{1,2})?$/.test(cost);
  });
}

export function costValue(value: string | null | undefined): string | null {
  return value?.trim() || null;
}

export function hasCosts(lines: CostLine[]): boolean {
  return lines.some(line => costValue(line.unitCost) !== null);
}

export function suggestionConflicts(currency: string, linesHaveCosts: boolean, suggestionCurrency: string): boolean {
  const code = currency.trim().toUpperCase();
  return code ? code !== suggestionCurrency : linesHaveCosts;
}

export function estimate(lines: CostLine[]): string | null {
  if (!lines.length || !validCosts('USD', lines)) return null;
  let total = 0n;
  for (const line of lines) {
    const cost = costValue(line.unitCost);
    if (!cost || line.quantity === null || !Number.isInteger(line.quantity) ||
        line.quantity < 1 || line.quantity > 2147483647) return null;
    const [whole, fraction = ''] = cost.split('.');
    total += (BigInt(whole) * 100n + BigInt(fraction.padEnd(2, '0'))) * BigInt(line.quantity);
  }
  return `${total / 100n}.${(total % 100n).toString().padStart(2, '0')}`;
}
