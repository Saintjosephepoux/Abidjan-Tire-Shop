# Abidjan Tire Shop — Java MVP

A French-language, FCFA-based tire-shop management web app built with Java 17, Spring Boot, Thymeleaf, JDBC and an embedded H2 database.

## Included
- Dashboard with daily revenue, sales count, product count and low-stock warnings
- Product catalogue and tire details (SKU, brand, size, purchase/sale price, quantity, reorder threshold)
- Stock receipts/issues with movement history
- POS sales, discounts, payment methods, automatic stock deduction and invoice references
- Customer directory and vehicle/plate fields
- Workshop service price list
- Supplier directory
- Expense register
- Sales, expense, margin and top-product reports
- Printable invoice page (browser Print / Save as PDF)
- Persistent local H2 database

## Run
1. Install Java 17+ and Maven 3.9+.
2. From this directory run: `mvn spring-boot:run`
3. Open `http://localhost:8080`.

Database files are stored in `./data/tireshop`.

## Important production notes
This is a runnable starter/MVP, not a fully hardened production POS. Before using it with real transactions, add authentication and role permissions, CSRF protection, audited backups, tax/invoice compliance review for Côte d'Ivoire, purchase order and supplier payment workflows, full multi-item cart and service line support, returns/refunds, and deployment with PostgreSQL plus HTTPS. Current POS submits one product per sale. H2 is intended for local demo/testing.

## REST API for an HTML/JavaScript frontend
The project also exposes JSON endpoints under `/api`:
- `GET /api/health` — health check
- `GET /api/dashboard` — dashboard counters and today's revenue (XOF)
- `GET /api/products`, `POST /api/products` — list/create products
- `GET /api/customers`, `POST /api/customers` — list/create customers
- `GET /api/sales`, `POST /api/sales` — list sales/create a sale (validates stock and deducts inventory transactionally)

A frontend helper is available at `/js/shop-api.js`. Include it in an HTML page with `<script src="/js/shop-api.js"></script>`, then call `ShopApi.getProducts()` or `ShopApi.createSale({...})`. POST bodies are JSON. Money values are XOF/FCFA. This demo API is not production-secured yet; add authentication/authorization, CSRF strategy, rate limits, and audit logging before exposing it publicly.
