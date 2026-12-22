# Commerce Monorepo

- `commerce-api/`: Spring Boot REST API (`http://localhost:8080/api/products`)
- `frontend/`: Angular UI (`http://localhost:4200`)
- Database: MySQL (`commerce_db`)

The product catalog supports case-insensitive name/SKU search, price and in-stock filters, sorting, and server-side pagination. `GET /api/products/search` accepts `q`, `minPrice`, `maxPrice`, `inStock`, zero-based `page`, `size` (1–100, default 20), and `sort` (`name_asc`, `name_desc`, `price_asc`, or `price_desc`). It returns `products`, `page`, `size`, `totalElements`, and `totalPages`. The existing `GET /api/products` list remains available.

Product names link to detail pages with descriptions, an image, availability, reviews, and cart/wishlist actions. Administrators can enter an optional description (up to 5,000 characters) and a public HTTP(S) image URL (up to 2,048 characters); the app does not upload or host images. Migration V17 leaves these fields empty for existing products. Older product-update clients can omit either field to preserve it; send an empty string to clear it.

Administrators can create categories from the catalog and assign each product one optional category. Customers can filter search results by category and see it on product detail pages. `GET /api/categories` is public; `POST /api/categories` requires an administrator. Category names are unique ignoring case and surrounding whitespace. Product create/update accepts `categoryId`; on update, omitting it preserves the current category, while `clearCategory: true` removes it. `categoryId` and `clearCategory: true` cannot be combined. Existing products remain uncategorized after migration V18.

Products retain their existing SKU, price, and stock as a purchasable default option. Administrators can add and edit options with a unique SKU and at least one of size or color on the product page. Public `GET /api/products/{id}/variants` lists the default and its options; administrator-only `POST /api/products/{id}/variants` and `PUT /api/products/{id}/variants/{variantId}` accept `sku`, `size`, `color`, `price`, and `stockQuantity`. Each option has its own cart line and inventory, and orders snapshot its SKU, size, color, and price. Wishlists and stock alerts refer to the product as a whole. Search matches option SKUs and prices and considers all options for availability; price sorting and the catalog price use the default option's price. Migration V19 preserves existing products and order history.

Administrators can manage default and variant SKU inventory at `/admin/inventory`, search by product name or SKU, and filter by availability. Low stock means 1 through the selected threshold (default 5); zero is out of stock. `GET /api/admin/inventory` accepts `q`, `status` (`all`, `out_of_stock`, `low_stock`, `in_stock`), `threshold`, `page`, and `size`. `PUT /api/admin/inventory/{id}` accepts `expectedStock` and `stockQuantity`; it returns 409 if the displayed quantity has changed. Restocking from zero queues existing back-in-stock notifications.

The admin sales dashboard at `/admin/sales` reports an order cohort: `GET /api/admin/sales?from=YYYY-MM-DD&to=YYYY-MM-DD` includes orders created on those inclusive UTC dates, using their current order status and latest payment status (by creation time, then ID). Gross paid is the order total for successful, refund-pending, refund-failed, and fully refunded payments; completed full refunds are subtracted for net paid. Pending or failed refunds are counted separately and are not subtracted. The top 10 SKUs exclude fully refunded orders but include pending/failed refunds; they group historical name/SKU snapshots, rank by quantity, and show merchandise totals before discounts, shipping, and tax. This is not a payment/refund activity or accounting report: payment and refund event dates and historical currencies are not stored. Amounts are labeled with the currently configured `app.stripe.currency`; changing it does not convert or segregate historical orders.

Customers can save and manage shipping addresses at `/addresses`, select one at checkout, and view the shipping details saved with each order. Orders store an address snapshot, so editing or deleting a saved address does not change order history.

Administrators can record a carrier and tracking number when shipping an order. Only successfully paid orders can be shipped; customers can see payment status, shipment details, and fulfillment timestamps in order history.

Customers can request a full-order return within eight days after delivery. Administrators review the request and record receipt/inspection; inventory is restocked and a Stripe refund is requested only after inspection. Configure the eligibility window with `RETURN_WINDOW_DAYS` if needed.

Customers can leave one product review for each delivered order item. Reviews are marked as verified purchases, require administrator approval before appearing publicly, and can be hidden later. Public product listings include the average rating and review count.

Administrators can create and deactivate percentage or fixed-amount coupons with optional expiration dates and redemption limits from `/admin/coupons`. Customers can preview a coupon at checkout; the API recalculates and redeems it transactionally, and each order stores its subtotal, discount, coupon code, and final total as an immutable pricing snapshot.

Checkout orders also snapshot shipping and tax. Configure `SHIPPING_DEFAULT_RATE` as the fallback amount, `SHIPPING_RATES` as comma-separated `COUNTRY=amount` or more-specific `COUNTRY-REGION=amount` overrides (for example `US=5.00,US-CA=4.25`), and optionally `FREE_SHIPPING_THRESHOLD` for a discounted merchandise-subtotal threshold. A region-specific rate wins over a country rate, which wins over the default. Tax is zero unless enabled; for location-based TaxJar quotes set `TAX_PROVIDER=taxjar`, `TAXJAR_API_TOKEN`, `TAXJAR_ORIGIN_COUNTRY`, `TAXJAR_ORIGIN_REGION`, `TAXJAR_ORIGIN_POSTAL_CODE`, and `TAXJAR_ORIGIN_CITY` (optionally `TAXJAR_ORIGIN_STREET`). `TAXJAR_ENDPOINT` can override the default API URL. A tax-service failure blocks checkout instead of creating an incorrectly priced order. Existing orders receive zero-value shipping/tax snapshots through Flyway migration V15.

Checkout displays a server-calculated estimate for standard and express shipping, including tax for each option. Set `SHIPPING_EXPRESS_DEFAULT_RATE` for express delivery (otherwise it uses the standard default), and use option-specific overrides such as `US:EXPRESS=12.00,US-CA:EXPRESS=9.00` in `SHIPPING_RATES`. Free shipping applies only to standard delivery. The selected option is saved on the order; migration V16 marks older orders as standard. The cart checkout API accepts `quotedTotalAmount` to detect a changed total and returns 409 without creating an order; clients should refresh the estimate and ask the customer to review it. The field remains optional for older clients.

Signed-in customers can save products to `/wishlist` and request a one-shot back-in-stock email for unavailable items. Alerts are queued through the transactional notification outbox when inventory is replenished by an admin update, an order cancellation, or an inspected return. Customers can re-arm an alert after receiving it; email delivery uses the existing `EMAIL_NOTIFICATIONS_ENABLED` and SMTP configuration.

## Customer email notifications

The API writes payment, shipping, delivery, cancellation, and return updates to a transactional email outbox. A background worker sends queued messages and retries transient SMTP failures up to five times. Email sending is disabled by default; enable it with `EMAIL_NOTIFICATIONS_ENABLED=true` and configure `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, and `MAIL_FROM`. STARTTLS and SMTP authentication are enabled by default and can be configured with `MAIL_SMTP_STARTTLS` and `MAIL_SMTP_AUTH`. Outbox messages are retained in the database with delivery status and attempt information.

## Stripe payments

The API creates hosted Stripe Checkout sessions, supports full refunds for unshipped orders, and updates payment status only from verified Stripe webhooks. Set `PAYMENT_PROVIDER=stripe`, `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, and `PAYMENT_RETURN_URL_BASE` for the deployed app. Configure the Stripe endpoint for `checkout.session.completed`, `checkout.session.async_payment_succeeded`, `checkout.session.async_payment_failed`, `checkout.session.expired`, `refund.created`, `refund.updated`, and `refund.failed`.

For local development, set `PAYMENT_RETURN_URL_BASE=http://localhost:4200`, run `stripe listen --forward-to localhost:8080/api/payments/webhook`, and use the `whsec_...` secret printed by the CLI as `STRIPE_WEBHOOK_SECRET`. Use test-mode keys locally; `PAYMENT_PROVIDER=mock` is available for tests. Never commit payment secrets.

Unpaid orders are automatically cancelled after 24 hours by default, restoring inventory and queueing a cancellation email. Configure the ISO-8601 duration with `ORDER_UNPAID_TIMEOUT` (for example, `PT2H`) and the scan interval with `ORDER_EXPIRATION_SCAN_INTERVAL_MS`. For pending Stripe sessions, the API expires the Checkout Session first and only releases stock after Stripe confirms it is expired; `checkout.session.expired` and asynchronous payment-failure webhooks also cancel the order.

## Continuous deployment

Production deploys to Render from `main` after both CI jobs pass. The Render Docker service serves the Angular build and Spring Boot API from one origin, so the production frontend uses `/api` without a separate CORS origin.

1. Create a production MySQL database reachable by Render, with encrypted transport enforced. Supply its JDBC URL (for example `jdbc:mysql://host:port/database`, without query parameters), username, and password when creating the Render Blueprint from `render.yaml`.
2. Create the Render service from this repository's Blueprint. Render builds the root `Dockerfile`; the Spring Boot application runs Flyway migrations at startup.
3. Ensure the service has `SPRING_DATASOURCE_URL`, `DB_USERNAME`, `DB_PASSWORD`, and a strong `JWT_SECRET` of at least 32 bytes. Set `MYSQL_CA_CERT_BASE64` to the base64-encoded PEM certificate of the database's dedicated CA. The Blueprint enables `MYSQL_VERIFY_CA`, which requires the certificate and configures Connector/J to verify it. Use a CA dedicated to this database: `VERIFY_CA` does not verify the hostname. `JWT_EXPIRATION_HOURS` defaults to 24.
4. After the first successful deployment, create a Render deploy hook for the service and add its URL as the GitHub Actions repository secret `RENDER_DEPLOY_HOOK` (Settings → Secrets and variables → Actions).
5. Merge a change to `main`. Render automatic deploys are disabled; the `deploy` job runs only after backend and frontend CI succeeds and calls the Render deploy hook for that tested commit.

Do not commit production database credentials, JWT secrets, or deploy-hook URLs. Verify the app's health at `/api/products` and confirm database migrations succeeded in the Render logs.
