# Tomato Live — Seed Data (`seed-data/`)

Idempotent SQL scripts to populate the live **TiDB Cloud / MySQL 8** database with realistic Delhi NCR demo data.

## What's Inside

| File | Contents |
|---|---|
| `01_live_restaurants_and_food.sql` | **12 Kitchen accounts**, **12 Restaurants**, **96 Food items** across Starters, Mains, Desserts, and Beverages |
| `02_live_riders_customers_admin.sql` | **15 Riders** (capacity 2 across CP, Karol Bagh, South X, Hauz Khas, Khan Market), **5 Customers**, **1 Admin** |

All scripts use `INSERT IGNORE` so they are safe to re-run without duplicating rows or deleting existing live orders.

## Demo Login Accounts

> **Security Warning:** All seeded accounts share the demo password **`Tomato@123`** (BCrypt-12). Change or lock these accounts before launching to real paying users.

- **Admin (`/admin`):** `admin@tomato.live`
- **Customer (`/customer`):** `customer1.cp@tomato.live` *(through `customer5.km@tomato.live`)*
- **Rider (`/rider`):** `rider1.cp@tomato.live` *(through `rider15.cp@tomato.live`)*
- **Kitchen (`/restaurant`):**
  - `daryaganj.cp@tomato.live` — Daryaganj Heritage Kitchen
  - `nizams.cp@tomato.live` — Nizam's Biryani House
  - `saravana.cp@tomato.live` — Saravana Veg Courtyard
  - `haveli.cp@tomato.live` — Haveli Tandoor & Grill
  - `greenleaf.cp@tomato.live` — Green Leaf Bowls
  - `ovenbasil.cp@tomato.live` — Oven & Basil Pizzeria
  - `olddelhi.cp@tomato.live` — Old Delhi Chaat Co.
  - `velvetbean.cp@tomato.live` — Velvet Bean Patisserie
  - `karolbagh.kb@tomato.live` — Karol Bagh Rolls & Kebabs
  - `asianwok.sx@tomato.live` — South X Asian Wok
  - `smashburger.hk@tomato.live` — Hauz Khas Smash Kitchen
  - `khanmarket.km@tomato.live` — Khan Market Gelato & Waffles

## How to Run Manually (TiDB Cloud SQL Editor)

1. Open **TiDB Cloud → Cluster → SQL Editor**.
2. Select database **`tomato_live`** (`USE tomato_live;`).
3. Paste and run `01_live_restaurants_and_food.sql`.
4. Paste and run `02_live_riders_customers_admin.sql`.

*(Note: Seeded riders start `OFFLINE` in MySQL until they log in to `/rider` and send their first live GPS ping, matching our production Redis GEO freshness rule.)*
