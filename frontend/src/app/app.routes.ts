import { Routes } from '@angular/router';
import { CatalogTableComponent } from './catalog/catalog-table.component';
import { CheckoutComponent } from './checkout/checkout.component';
import { OrdersHistoryComponent } from './orders/orders-history.component';

export const routes: Routes = [
    {path:'', component:CatalogTableComponent},
    {path:'checkout',component:CheckoutComponent},
    {path:'orders', component:OrdersHistoryComponent}
];
