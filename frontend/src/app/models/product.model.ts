//Model
//Matches the JSON fields returned by Spring Boot's Product entity (id, sku, name, price, stockQuantity).
export interface Product {
  id: number;
  sku: string;
  name: string;
  price: number;
  stockQuantity: number;
}

export interface ProductRequest {
  sku: string;
  name: string;
  price: number;
  stockQuantity: number;
}