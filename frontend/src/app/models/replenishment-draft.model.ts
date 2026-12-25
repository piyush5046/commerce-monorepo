import { InventoryItem } from './product.model';

export interface ReplenishmentSelection {
  item: InventoryItem;
  supplier: { id: number; name: string };
  quantity: number | null;
}

export interface ReplenishmentDraftLine {
  productId: number;
  sku: string;
  productName: string;
  size: string | null;
  color: string | null;
  quantity: number | null;
  inventory: InventoryItem | null;
}

export interface ReplenishmentDraftSummary {
  id: number;
  revision: number;
  supplierId: number;
  supplierName: string;
  supplierActive: boolean;
  purchaseOrderId: number | null;
  updatedAt: string;
}

export interface ReplenishmentDraft extends ReplenishmentDraftSummary {
  createdAt: string;
  lines: ReplenishmentDraftLine[];
}

export interface ReplenishmentDraftPage {
  items: ReplenishmentDraftSummary[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ReplenishmentDraftLineInput {
  productId: number;
  quantity: number | null;
}
