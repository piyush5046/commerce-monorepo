import { Routes } from '@angular/router';
import { authGuard } from './auth/auth.guard';
import { adminGuard } from './auth/admin.guard';
import { LoginComponent } from './auth/login.component';
import { RegisterComponent } from './auth/register.component';
import { CatalogTableComponent } from './catalog/catalog-table.component';
import { ProductDetailComponent } from './catalog/product-detail.component';
import { ProductComparisonComponent } from './catalog/product-comparison.component';
import { CheckoutPageComponent } from './checkout/checkout-page.component';
import { OrdersHistoryComponent } from './orders/orders-history.component';
import { AdminOrdersComponent } from './orders/admin-orders.component';
import { ShippingAddressesComponent } from './addresses/shipping-addresses.component';
import { AdminReviewsComponent } from './catalog/admin-reviews.component';
import { AdminProductQuestionsComponent } from './catalog/admin-product-questions.component';
import { AdminCouponsComponent } from './catalog/admin-coupons.component';
import { WishlistComponent } from './wishlist/wishlist.component';
import { SharedWishlistComponent } from './wishlist/shared-wishlist.component';
import { AdminInventoryComponent } from './catalog/admin-inventory.component';
import { AdminPurchaseOrdersComponent } from './catalog/admin-purchase-orders.component';
import { AdminSuppliersComponent } from './catalog/admin-suppliers.component';
import { AdminSalesComponent } from './orders/admin-sales.component';
import { AdminInventoryHistoryComponent } from './catalog/admin-inventory-history.component';
import { OrderReceiptComponent } from './orders/order-receipt.component';
import { AdminNotificationsComponent } from './orders/admin-notifications.component';
import { AccountComponent } from './account/account.component';
import { ForgotPasswordComponent } from './auth/forgot-password.component';
import { ResetPasswordComponent } from './auth/reset-password.component';
import { GuestOrderComponent } from './orders/guest-order.component';
import { ClaimGuestOrderComponent } from './orders/claim-guest-order.component';
import { AdminShipmentExceptionsComponent } from './orders/admin-shipment-exceptions.component';
import { AdminReturnsComponent } from './orders/admin-returns.component';
import { OrderTrackingComponent } from './orders/order-tracking.component';
import { AdminGiftRegistrySettingsComponent } from './orders/admin-gift-registry-settings.component';
import { AdminFulfillmentComponent } from './orders/admin-fulfillment.component';
import { AdminInventoryCycleCountsComponent } from './catalog/admin-inventory-cycle-counts.component';
import { AdminInvoiceDiscrepanciesComponent } from './catalog/admin-invoice-discrepancies.component';

export const routes: Routes = [
  { path: '', component: CatalogTableComponent },
  { path: 'products/:id', component: ProductDetailComponent },
  { path: 'compare', component: ProductComparisonComponent },
  { path: 'login', component: LoginComponent },
  { path: 'register', component: RegisterComponent },
  { path: 'forgot-password', component: ForgotPasswordComponent },
  { path: 'reset-password', component: ResetPasswordComponent },
  { path: 'account', component: AccountComponent, canActivate: [authGuard] },
  { path: 'checkout', component: CheckoutPageComponent },
  { path: 'guest-orders', component: GuestOrderComponent },
  { path: 'track-order', component: OrderTrackingComponent },
  { path: 'claim-guest-order', component: ClaimGuestOrderComponent },
  { path: 'wishlist/shared/:token', component: SharedWishlistComponent },
  { path: 'addresses', component: ShippingAddressesComponent, canActivate: [authGuard] },
  { path: 'wishlist', component: WishlistComponent, canActivate: [authGuard] },
  { path: 'orders', component: OrdersHistoryComponent, canActivate: [authGuard] },
  { path: 'orders/:id/receipt', component: OrderReceiptComponent, canActivate: [authGuard] },
  { path: 'admin/orders', component: AdminOrdersComponent, canActivate: [adminGuard] },
  { path: 'admin/fulfillment', component: AdminFulfillmentComponent, canActivate: [adminGuard] },
  { path: 'admin/returns', component: AdminReturnsComponent, canActivate: [adminGuard] },
  { path: 'admin/reviews', component: AdminReviewsComponent, canActivate: [adminGuard] },
  { path: 'admin/questions', component: AdminProductQuestionsComponent, canActivate: [adminGuard] },
  { path: 'admin/coupons', component: AdminCouponsComponent, canActivate: [adminGuard] },
  { path: 'admin/inventory', component: AdminInventoryComponent, canActivate: [adminGuard] },
  { path: 'admin/inventory/history', component: AdminInventoryHistoryComponent, canActivate: [adminGuard] },
  { path: 'admin/inventory/cycle-counts', component: AdminInventoryCycleCountsComponent, canActivate: [adminGuard] },
  { path: 'admin/purchase-orders', component: AdminPurchaseOrdersComponent, canActivate: [adminGuard] },
  { path: 'admin/purchase-orders/invoice-discrepancies', component: AdminInvoiceDiscrepanciesComponent, canActivate: [adminGuard] },
  { path: 'admin/suppliers', component: AdminSuppliersComponent, canActivate: [adminGuard] },
  { path: 'admin/sales', component: AdminSalesComponent, canActivate: [adminGuard] },
  { path: 'admin/notifications', component: AdminNotificationsComponent, canActivate: [adminGuard] },
  { path: 'admin/shipment-exceptions', component: AdminShipmentExceptionsComponent, canActivate: [adminGuard] },
  { path: 'admin/gift-registry', component: AdminGiftRegistrySettingsComponent, canActivate: [adminGuard] },
  { path: '**', redirectTo: '' },
];
