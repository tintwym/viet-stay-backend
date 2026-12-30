# An Viet backend

Spring Boot **4.2** API on **Java 21** (see `pom.xml`) for tours, homestays, booking inquiries, AI-style sample trip plans, and admin.

Stay on Boot **4.2** (OSS support through Dec 2027) and Java **21** LTS. Keep a **modular monolith** (`tour` / `stay` / `booking` domains in one app) — do not split microservices yet.

## Run locally

```bash
cp .env.example .env
./mvnw spring-boot:run
```

Listens on `http://localhost:4851` by default and uses **`.env` only**.

## Endpoints

Public:
- `GET /api/health`
- `GET /api/tours`
- `GET /api/tours/{slug}`
- `GET /api/homestays`
- `GET /api/homestays/{slug}`
- `GET /api/booking-targets`
- `POST /api/bookings`
- `POST /api/ai/trip-plan`

Admin-only:
- `POST /api/admin/login`
- `GET /api/admin/bookings`
- `GET /api/admin/trip-plans`

## Notes

- Tours, homestays, and packages ship as seed catalog in `CatalogData` and can be overridden/persisted in Postgres/Neon (`catalog_*` tables) when `DATABASE_URL` is set.
- Bookings, sessions, reviews, and trip plans are persisted to Postgres/Neon when `DATABASE_URL` is set.
- Schema is bootstrapped in `DatabaseStore` (`CREATE TABLE IF NOT EXISTS` / indexes) against **Neon** via `DATABASE_URL` on **Render**.
- Confirmed stay date conflicts are blocked in `AppService` (synchronized writes) with DB indexes for overlap lookups.
- Enable **automatic backups** on Neon before taking real customers; give the Render JVM **512MB–1GB** (free tiers sleep → cold start).
- Confirm Vietnam tour/homestay **licenses** with counsel before accepting paid guests.
- `GEMINI_API_KEY` is kept in `.env` for future integration, but the current planner still returns catalog-based sample itineraries.


## Render

Recommended Render settings:

- Runtime: `Docker`
- Dockerfile: `backend/Dockerfile` if deploying from the project root, or `Dockerfile` if deploying the backend repo directly
- Health Check Path: `/` (the API also serves `/api/health`)

Set these environment variables in Render:

- `PORT`
- `CORS_ORIGIN` (guest + admin + Expo web + production frontends)
- `ADMIN_PASSWORD`
- `POINTS_PER_CONFIRMED` / `POINTS_PER_USD` (loyalty defaults 100 / 10)
- `GEMINI_API_KEY` (optional)
- `GEMINI_MODEL` (optional)
- `TRUST_PROXY` (optional; set `true` behind Render so rate limits use `X-Forwarded-For`)
- `DATABASE_URL` (required for persisted bookings — Neon/Postgres; without it `/api/health` shows `"database": false`)
- Optional alerts: `TELEGRAM_BOT_TOKEN` + `TELEGRAM_CHAT_ID`, and/or `RESEND_API_KEY` + `NOTIFY_EMAIL_FROM` + `NOTIFY_EMAIL_TO`


Use `render.yaml` for repeatable setup when deploying the backend repo.

### Cold starts (free tier)

Free Render web services sleep after ~15 minutes idle. This repo includes
`.github/workflows/keep-alive.yml`, which keeps one Actions job alive and pings
`/api/health` every 10 minutes. GitHub cron can drift by hours, so the job itself
holds the interval instead of depending on a new run every 10 minutes.

Optional: set repository variable `RENDER_HEALTH_URL` if the health URL differs.
Paid Render plans avoid sleep entirely.
