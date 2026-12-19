import { Routes } from '@angular/router';
import { authGuard } from './auth/auth.guard';
import { LoginComponent } from './auth/login.component';
import { RegisterComponent } from './auth/register.component';
import { CatalogTableComponent } from './catalog/catalog-table.component';
import { CheckoutComponent } from './checkout/checkout.component';
import { OrdersHistoryComponent } from './orders/orders-history.component';

export const routes: Routes = [
  { path: '', component: CatalogTableComponent },
  { path: 'login', component: LoginComponent },
  { path: 'register', component: RegisterComponent },
  { path: 'checkout', component: CheckoutComponent, canActivate: [authGuard] },
  { path: 'orders', component: OrdersHistoryComponent, canActivate: [authGuard] },
  { path: '**', redirectTo: '' },
];