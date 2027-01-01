export type PurchaseOrderStatus = 'OPEN' | 'PARTIALLY_RECEIVED' | 'RECEIVED' | 'CANCELLED';
export type PurchaseOrderListFilter = 'all' | 'overdue' | 'follow-up-due';
export type PurchaseInvoiceDiscrepancyFilter = 'all' | 'quantity' | 'price' | 'unknown' | 'currency';

export interface PurchaseCostSuggestion {
  orderId: number;
  createdAt: string;
  currency: string;
  unitCost: string;
  status: PurchaseOrderStatus;
}

export interface PurchaseOrderSummary {
  id: number;
  supplier: string;
  supplierId: number | null;
  status: PurchaseOrderStatus;
  createdBy: string;
  createdAt: string;
  expectedArrivalDate: string | null;
  overdue: boolean;
  nextFollowUpDate: string | null;
  followUpDue: boolean;
}

export interface IncomingPurchaseOrder {
  id: number;
  supplier: string;
  status: PurchaseOrderStatus;
  expectedArrivalDate: string | null;
  overdue: boolean;
  remainingQuantity: number;
}

export interface PurchaseOrderLine {
  id: number;
  productId: number;
  sku: string;
  productName: string;
  size: string | null;
  color: string | null;
  orderedQuantity: number;
  receivedQuantity: number;
  unitCost: string | null;
  estimatedLineTotal: string | null;
}

export interface PurchaseOrder extends PurchaseOrderSummary {
  cancelledBy: string | null;
  cancelledAt: string | null;
  lines: PurchaseOrderLine[];
  costCurrency: string | null;
  estimatedTotal: string | null;
}

export interface PurchaseReceipt {
  id: number;
  lineId: number;
  sku: string;
  quantity: number;
  expectedReceived: number;
  receivedBy: string;
  receivedAt: string;
  reversedBy: string | null;
  reversedAt: string | null;
  reversalReason: string | null;
}

export interface PurchaseReceiptRequest {
  lineId: number;
  requestKey: string;
  expectedReceived: number;
  quantity: number;
}

export interface PurchaseInvoiceRequest {
  requestKey: string;
  invoiceNumber: string;
  invoiceDate: string;
  currency: string;
  lines: { orderLineId: number; quantity: number; unitCost: string }[];
}

export interface PurchaseInvoice {
  id: number;
  orderId: number;
  invoiceNumber: string;
  invoiceDate: string;
  currency: string;
  subtotal: string;
  recordedBy: string;
  recordedAt: string;
  voidedBy: string | null;
  voidedAt: string | null;
  voidReason: string | null;
  lines: {
    orderLineId: number;
    sku: string;
    productName: string;
    size: string | null;
    color: string | null;
    quantity: number;
    unitCost: string;
    lineSubtotal: string;
    estimatedUnitCost: string | null;
    comparison: 'UNKNOWN' | 'CURRENCY_MISMATCH' | 'ABOVE' | 'BELOW' | 'MATCH';
  }[];
}

export interface PurchaseInvoiceReconciliationLine {
  orderLineId: number;
  sku: string;
  orderedQuantity: number;
  receivedQuantity: number;
  invoicedQuantity: string;
  uninvoicedReceivedQuantity: string;
  exceedsReceived: boolean;
  exceedsOrdered: boolean;
}

export interface PurchaseInvoiceDiscrepancy {
  orderId: number;
  supplier: string;
  orderStatus: PurchaseOrderStatus;
  orderLineId: number;
  sku: string;
  productName: string;
  size: string | null;
  color: string | null;
  orderedQuantity: number;
  receivedQuantity: number;
  invoicedQuantity: string;
  exceedsReceived: boolean;
  exceedsOrdered: boolean;
  estimateCurrency: string | null;
  estimatedUnitCost: string | null;
  minComparableUnitCost: string | null;
  maxComparableUnitCost: string | null;
  belowEstimate: boolean;
  aboveEstimate: boolean;
  unknownEstimate: boolean;
  currencyMismatch: boolean;
}

export interface PurchaseOrderFollowUp {
  id: number;
  note: string;
  recordedBy: string;
  recordedAt: string;
}

export interface PurchasePage<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
