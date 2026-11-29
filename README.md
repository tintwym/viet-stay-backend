# An Viet backend

Spring Boot API for tours, homestays, booking inquiries, AI-style sample trip plans, and admin.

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

- This Spring Boot rewrite keeps the current frontend/admin API contract.
- Trip planning currently returns a deterministic catalog-based sample itinerary.
- `OPENAI_API_KEY` is kept in `.env` for future integration, but not wired yet in this version.
