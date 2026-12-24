import { HttpClient, HttpResponse } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable } from 'rxjs';

import {
  OrderRequest,
  OrderResponse,
  OrderStatusResponse,
  StockResponse,
} from '../models/flash-sale.models';

export interface OrderAttemptLog {
  timestamp: string;
  httpStatus: number;
  trackingId: string | null;
  idempotencyKey: string;
  message: string;
}

@Injectable({ providedIn: 'root' })
export class FlashSaleService {
  private readonly http = inject(HttpClient);

  readonly responseLog = signal<OrderAttemptLog[]>([]);

  getStock(saleId: string, productId: string): Observable<StockResponse> {
    return this.http.get<StockResponse>(`/api/v1/flash-sales/${saleId}/products/${productId}/stock`);
  }

  placeOrder(
    saleId: string,
    userId: string,
    body: OrderRequest,
  ): Observable<HttpResponse<OrderResponse>> {
    return this.http.post<OrderResponse>(`/api/v1/flash-sales/${saleId}/orders`, body, {
      headers: { 'X-User-Id': userId },
      observe: 'response',
    });
  }

  getOrderStatus(saleId: string, trackingId: string): Observable<HttpResponse<OrderStatusResponse>> {
    return this.http.get<OrderStatusResponse>(`/api/v1/flash-sales/${saleId}/orders/${trackingId}`, {
      observe: 'response',
    });
  }

  getRecentOrders(saleId: string, limit = 20): Observable<OrderStatusResponse[]> {
    return this.http.get<OrderStatusResponse[]>(`/api/v1/flash-sales/${saleId}/orders/recent`, {
      params: { limit },
    });
  }

  recordAttempt(entry: OrderAttemptLog): void {
    this.responseLog.update((log) => [entry, ...log].slice(0, 50));
  }
}
