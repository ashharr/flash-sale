import { ChangeDetectionStrategy, Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';

import { FlashSaleService } from '../../services/flash-sale.service';
import { OrderStatusResponse, PRODUCT_ID, SALE_ID } from '../../models/flash-sale.models';

@Component({
  selector: 'app-admin-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [],
  templateUrl: './admin-page.html',
  styleUrl: './admin-page.scss',
})
export class AdminPage implements OnInit, OnDestroy {
  protected readonly flashSale = inject(FlashSaleService);

  protected readonly saleId = SALE_ID;
  protected readonly productId = PRODUCT_ID;

  protected readonly stock = signal<number | null>(null);
  protected readonly recentOrders = signal<OrderStatusResponse[]>([]);
  protected readonly loadError = signal<string | null>(null);

  readonly responseLog = this.flashSale.responseLog;

  protected readonly seededOrders = computed(() => this.recentOrders().length);

  private stockTimer: number | undefined;
  private ordersTimer: number | undefined;

  ngOnInit(): void {
    this.refreshStock();
    this.refreshOrders();
    this.stockTimer = window.setInterval(() => this.refreshStock(), 2000);
    this.ordersTimer = window.setInterval(() => this.refreshOrders(), 3000);
  }

  ngOnDestroy(): void {
    if (this.stockTimer !== undefined) window.clearInterval(this.stockTimer);
    if (this.ordersTimer !== undefined) window.clearInterval(this.ordersTimer);
  }

  protected formatCreatedAt(createdAt: string): string {
    return createdAt.length > 19 ? createdAt.slice(0, 19).replace('T', ' ') : createdAt;
  }

  private refreshStock(): void {
    this.flashSale.getStock(this.saleId, this.productId).subscribe({
      next: (response) => {
        this.stock.set(response.stock);
        this.loadError.set(null);
      },
      error: () => this.loadError.set('Live stock unavailable right now.'),
    });
  }

  private refreshOrders(): void {
    this.flashSale.getRecentOrders(this.saleId, 20).subscribe({
      next: (orders) => {
        this.recentOrders.set(orders);
        this.loadError.set(null);
      },
      error: () => this.loadError.set('Recent orders unavailable right now.'),
    });
  }
}
