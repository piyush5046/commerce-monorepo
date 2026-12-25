export interface Supplier {
  id: number;
  name: string;
  contactName: string | null;
  email: string | null;
  phone: string | null;
  active: boolean;
  revision: number;
}

export interface SupplierInput {
  name: string;
  contactName: string | null;
  email: string | null;
  phone: string | null;
}

export interface SupplierPage {
  items: Supplier[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
