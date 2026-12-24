import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () => import('./pages/sale-page/sale-page').then((m) => m.SalePage),
    title: 'Flash Sale',
  },
  {
    path: 'admin',
    loadComponent: () => import('./pages/admin-page/admin-page').then((m) => m.AdminPage),
    title: 'Flash Sale — Admin',
  },
];
