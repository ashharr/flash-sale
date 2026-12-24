export interface OrderRequest {
  productId: string;
  quantity: number;
  idempotencyKey: string;
}

export interface OrderResponse {
  status?: string;
  errorCode?: string;
  message?: string;
  trackingId?: string;
}

export interface StockResponse {
  saleId: string;
  productId: string;
  stock: number | null;
}

export interface OrderStatusResponse {
  trackingId: string;
  saleId: string;
  userId: string;
  productId: string;
  quantity: number;
  status: string;
  createdAt: string;
}

export type OrderLifecycle = 'QUEUED' | 'CONFIRMED' | 'SOLD_OUT' | 'FAILED';

export const SALE_ID = 'summer_sale';
export const PRODUCT_ID = 'prod_88392';
