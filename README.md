# Commerce Monorepo

A full-stack online store: customers browse, buy, track and return products, and administrators run inventory, purchasing, orders and sales from one dashboard. Built with Spring Boot and Angular, paid through Stripe, and deployed to Render after the backend tests and frontend build pass.

![CI](https://github.com/piyush5046/commerce-monorepo/actions/workflows/ci.yml/badge.svg)

## Highlights

**For shoppers**

- Product search with filters, sorting, categories, size and colour options, and side-by-side comparison
- Cart that follows the account across devices, plus guest checkout without an account
- Stripe Checkout payments, coupons, shipping and tax quotes
- Order history, printable receipts, shipment tracking and delivery estimates
- Returns, refunds and exchanges
- Wishlists, shareable gift registries, back-in-stock and price-drop alerts
- Verified-purchase reviews, product questions and recommendations

**For administrators**

- Inventory by SKU with cycle counts, low-stock alerts, reorder points and movement history
- Suppliers, purchase orders, partial receipts and audited reversals, invoice reconciliation and discrepancy queue, and replenishment drafts
- Picking and packing queue, order fulfilment, returns queue, delivery-exception handling and CSV export
- Sales dashboard by currency, review and question moderation, coupon management
- Email notification monitor with retries

## Tech stack

| Part | Technology |
| --- | --- |
| Frontend | Angular 22, TypeScript, RxJS |
| Backend | Java 21, Spring Boot 4, Spring Security, Spring Data JPA |
| Database | MySQL 8, versioned with 74 Flyway migrations |
| Authentication | JSON Web Tokens |
| Payments | Stripe Checkout with verified webhooks |
| Email | SMTP through a transactional outbox |
| Delivery | Docker, GitHub Actions, Render |

## Engineering notes

- **Tested:** backend and frontend tests, including optional integration tests against real MySQL
- **Safe under concurrency:** stock, cycle counts, receipts and drafts reject stale updates instead of overwriting newer data
- **Safe to retry:** purchase receipts and supplier invoices accept a request key; saved draft conversions also return their existing order
- **Reliable email:** messages are written to an outbox in the same transaction as the change, then sent and retried in the background
- **History that stays true:** orders snapshot prices, addresses, currency and supplier names, so later edits never rewrite the past
- **Secrets stay out of the code:** all credentials come from environment settings

## Run it locally

You need Java 21, Node.js 22 and MySQL 8.

**1. Create the database**

```sql
CREATE DATABASE commerce_db;
```

The tables are created automatically on first start.

**2. Start the backend**

```bash
cd commerce-api
export DB_PASSWORD=your-mysql-password
export JWT_SECRET=any-long-random-text-of-32-characters-or-more
export PAYMENT_PROVIDER=mock
./mvnw spring-boot:run
```

The API runs at `http://localhost:8080`. `PAYMENT_PROVIDER=mock` lets you place orders without a Stripe account. The database user defaults to `root`; set `DB_USERNAME` to change it.

**3. Start the frontend**

```bash
cd frontend
npm install
npm start
```

Open `http://localhost:4200`.

**4. Become an administrator**

The store starts empty and new accounts are customers. Register in the app, then run:

```sql
UPDATE users SET role = 'ADMIN' WHERE email = 'you@example.com';
```

Log out and back in, and you can add products from the catalog.

## Run the tests

```bash
export DB_PASSWORD=your-mysql-password
(cd commerce-api && ./mvnw -Dmysql.integration=true test)
(cd frontend && npm install && npm test)
```

The `mysql.integration` flag includes the tests that use a real MySQL database. Run them against a development database only.

## Project structure

```
commerce-monorepo/
├── commerce-api/        Spring Boot REST API
│   └── src/main/
│       ├── java/        controllers, services, repositories, entities, security
│       └── resources/   settings and database migrations
├── frontend/            Angular app
│   └── src/app/         catalog, checkout, orders, wishlist, admin screens
├── Dockerfile           builds frontend and backend into one image
├── render.yaml          Render deployment blueprint
└── .github/workflows/   backend tests, frontend build and deploy
```

## More detail

The full feature and API reference, including Stripe, email and deployment setup, is in [docs/REFERENCE.md](docs/REFERENCE.md).

## Author

Piyush Kapile — [github.com/piyush5046](https://github.com/piyush5046)
