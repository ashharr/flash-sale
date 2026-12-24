import { ChangeDetectionStrategy, Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse, HttpResponse } from '@angular/common/http';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { finalize } from 'rxjs';

import { FlashSaleService } from '../../services/flash-sale.service';
import {
  OrderLifecycle,
  OrderRequest,
  OrderResponse,
  PRODUCT_ID,
  SALE_ID,
} from '../../models/flash-sale.models';

interface TrackedOrder {
  trackingId: string | null;
  idempotencyKey: string;
  quantity: number;
  lifecycle: OrderLifecycle;
  message: string;
  placedAt: string;
}

@Component({
  selector: 'app-sale-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ReactiveFormsModule],
  templateUrl: './sale-page.html',
  styleUrl: './sale-page.scss',
})
export class SalePage implements OnInit, OnDestroy {
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly flashSale = inject(FlashSaleService);

  protected readonly saleId = SALE_ID;
  protected readonly productId = PRODUCT_ID;

  protected readonly stock = signal<number | null>(null);
  protected readonly stockError = signal<string | null>(null);
  protected readonly now = signal(Date.now());

  protected readonly isSubmitting = signal(false);

  protected readonly orders = signal<TrackedOrder[]>([]);

  private readonly saleEnd = this.nextMidnight();
  private readonly activeTimers = new Set<number>();
  private stockTimer: number | undefined;
  private clockTimer: number | undefined;

  protected readonly form = this.fb.group({
    userId: this.fb.control('user_1', [Validators.required, Validators.minLength(1)]),
    quantity: this.fb.control(1, [Validators.required, Validators.min(1)]),
  });

  protected readonly timeLeft = computed(() => {
    const diff = Math.max(0, this.saleEnd - this.now());
    const hours = Math.floor(diff / 3_600_000);
    const minutes = Math.floor((diff % 3_600_000) / 60_000);
    const seconds = Math.floor((diff % 60_000) / 1000);
    return `${hours}:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}`;
  });

  protected readonly soldOut = computed(() => this.stock() === 0);
  protected readonly notSeeded = computed(() => this.stock() === null);
  protected readonly buyDisabled = computed(
    () => this.isSubmitting() || this.form.invalid || this.soldOut() || this.notSeeded(),
  );

  ngOnInit(): void {
    this.refreshStock();
    this.stockTimer = window.setInterval(() => this.refreshStock(), 2000);
    this.clockTimer = window.setInterval(() => this.now.set(Date.now()), 1000);
  }

  ngOnDestroy(): void {
    if (this.stockTimer !== undefined) window.clearInterval(this.stockTimer);
    if (this.clockTimer !== undefined) window.clearInterval(this.clockTimer);
    for (const timer of this.activeTimers) window.clearInterval(timer);
    this.activeTimers.clear();
  }

  protected buy(): void {
    if (this.buyDisabled()) return;
    this.isSubmitting.set(true);

    const idempotencyKey = crypto.randomUUID();
    const body: OrderRequest = {
      productId: this.productId,
      quantity: this.form.controls.quantity.value,
      idempotencyKey,
    };

    this.flashSale
      .placeOrder(this.saleId, this.form.controls.userId.value, body)
      .pipe(finalize(() => this.isSubmitting.set(false)))
      .subscribe({
        next: (response) => this.handleAccepted(response, body, idempotencyKey),
        error: (error: HttpErrorResponse) => this.handleOrderError(error, idempotencyKey, body.quantity),
      });
  }

  protected lifecycleClass(lifecycle: OrderLifecycle): string {
    return `chip-${lifecycle.toLowerCase()}`;
  }

  private handleAccepted(
    response: HttpResponse<OrderResponse>,
    body: OrderRequest,
    idempotencyKey: string,
  ): void {
    const trackingId = response.body?.trackingId ?? null;
    const message = response.body?.message ?? 'Inventory secured. Order is being processed.';
    this.flashSale.recordAttempt({
      timestamp: new Date().toISOString(),
      httpStatus: response.status,
      trackingId,
      idempotencyKey,
      message,
    });
    this.pushOrder({
      trackingId,
      idempotencyKey,
      quantity: body.quantity,
      lifecycle: 'QUEUED',
      message: 'Order queued — waiting for the Kafka consumer to persist it.',
      placedAt: new Date().toLocaleTimeString(),
    });
    if (trackingId) {
      this.startStatusPolling(trackingId, idempotencyKey);
    } else {
      this.updateOrder(idempotencyKey, 'FAILED', 'No tracking ID returned.');
    }
  }

  private handleOrderError(error: HttpErrorResponse, idempotencyKey: string, quantity: number): void {
    const timestamp = new Date().toISOString();
    if (error.status === 409) {
      const body = error.error as OrderResponse | null;
      const message = body?.message ?? 'Requested quantity exceeds available inventory.';
      this.flashSale.recordAttempt({
        timestamp,
        httpStatus: 409,
        trackingId: null,
        idempotencyKey,
        message,
      });
      this.pushOrder({
        trackingId: null,
        idempotencyKey,
        quantity,
        lifecycle: 'SOLD_OUT',
        message,
        placedAt: new Date().toLocaleTimeString(),
      });
      return;
    }

    const message =
      error.status === 400
        ? 'Validation failed — check your input and try again.'
        : error.status === 0
          ? 'Cannot reach the server — please retry.'
          : 'Order failed at the server — inventory was rolled back. Please retry.';

    this.flashSale.recordAttempt({
      timestamp,
      httpStatus: error.status,
      trackingId: null,
      idempotencyKey,
      message,
    });
    this.pushOrder({
      trackingId: null,
      idempotencyKey,
      quantity,
      lifecycle: 'FAILED',
      message,
      placedAt: new Date().toLocaleTimeString(),
    });
  }

  private startStatusPolling(trackingId: string, idempotencyKey: string): void {
    const startedAt = Date.now();
    const timer = window.setInterval(() => {
      this.flashSale.getOrderStatus(this.saleId, trackingId).subscribe({
        next: (response) => {
          if (response.status === 200 && response.body) {
            this.stopTimer(timer);
            this.updateOrder(
              idempotencyKey,
              'CONFIRMED',
              `Confirmed — persisted with DB status "${response.body.status}".`,
            );
          }
        },
        error: (error: HttpErrorResponse) => {
          if (error.status === 404) {
            if (Date.now() - startedAt > 60_000) {
              this.stopTimer(timer);
              this.updateOrder(idempotencyKey, 'FAILED', 'Timed out waiting for order confirmation.');
            }
            return;
          }
          this.stopTimer(timer);
          this.updateOrder(idempotencyKey, 'FAILED', `Status check failed (HTTP ${error.status}).`);
        },
      });
    }, 1500);
    this.activeTimers.add(timer);
  }

  private stopTimer(timer: number): void {
    window.clearInterval(timer);
    this.activeTimers.delete(timer);
  }

  private refreshStock(): void {
    this.flashSale.getStock(this.saleId, this.productId).subscribe({
      next: (response) => {
        this.stock.set(response.stock);
        this.stockError.set(null);
      },
      error: () => this.stockError.set('Live stock unavailable right now.'),
    });
  }

  private pushOrder(order: TrackedOrder): void {
    this.orders.update((orders) => [order, ...orders]);
  }

  private updateOrder(idempotencyKey: string, lifecycle: OrderLifecycle, message: string): void {
    this.orders.update((orders) =>
      orders.map((order) =>
        order.idempotencyKey === idempotencyKey ? { ...order, lifecycle, message } : order,
      ),
    );
  }

  private nextMidnight(): number {
    const end = new Date();
    end.setHours(24, 0, 0, 0);
    return end.getTime();
  }
}
