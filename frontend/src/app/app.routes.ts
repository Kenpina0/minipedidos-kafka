import { Routes } from '@angular/router';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { AuthService } from './core/auth.service';

const authGuard = () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (auth.isAuthenticated()) return true;
  return router.parseUrl('/login');
};

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
  {
    path: 'login',
    loadComponent: () => import('./pages/login.component').then((m) => m.LoginComponent)
  },
  {
    path: 'dashboard',
    canActivate: [authGuard],
    loadComponent: () => import('./pages/dashboard.component').then((m) => m.DashboardComponent)
  },
  {
    path: 'kafka',
    canActivate: [authGuard],
    loadComponent: () => import('./pages/kafka.component').then((m) => m.KafkaComponent)
  },
  {
    path: 'rabbit',
    canActivate: [authGuard],
    loadComponent: () => import('./pages/rabbit.component').then((m) => m.RabbitComponent)
  },
  { path: '**', redirectTo: 'dashboard' }
];
