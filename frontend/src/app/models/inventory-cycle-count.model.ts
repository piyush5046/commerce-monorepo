export interface CycleCountLine {
  id: number;
  productId: number;
  sku: string;
  productName: string;
  size: string | null;
  color: string | null;
  revision: number;
  status: 'NEW' | 'COUNTING' | 'COUNTED' | 'APPLIED';
  baselineStock: number | null;
  currentStock: number | null;
  countedStock: number | null;
  variance: number | null;
  stale: boolean;
  identityChanged: boolean;
  startedAt: string | null;
  startedBy: string | null;
  countedAt: string | null;
  countedBy: string | null;
  appliedAt: string | null;
  appliedBy: string | null;
  adjustmentReason: string | null;
}

export interface CycleCount {
  id: number;
  createdBy: string;
  createdAt: string;
  closedBy: string | null;
  closedAt: string | null;
  lines: CycleCountLine[];
}

export interface CycleCountSummary {
  id: number;
  createdBy: string;
  createdAt: string;
  closedBy: string | null;
  closedAt: string | null;
  lineCount: number;
  appliedCount: number;
}

export interface CycleCountPage {
  items: CycleCountSummary[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface CreateCycleCount {
  requestKey: string;
  productIds: number[];
}
