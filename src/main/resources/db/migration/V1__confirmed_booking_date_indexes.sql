-- Speed up overlap checks for confirmed stay inquiries and calendar blocks.
-- Application still enforces night-range overlap in AppService (transactions via synchronized writes).

CREATE INDEX IF NOT EXISTS idx_bookings_confirmed_selection_dates
ON bookings (
  (payload->>'selection'),
  ((NULLIF(payload->>'checkIn', ''))::date),
  ((NULLIF(payload->>'checkOut', ''))::date)
)
WHERE (payload->>'status') = 'confirmed';

CREATE INDEX IF NOT EXISTS idx_calendar_blocks_slug_range
ON calendar_blocks (
  slug,
  ((NULLIF(payload->>'start', ''))::date),
  ((NULLIF(payload->>'end', ''))::date)
);
