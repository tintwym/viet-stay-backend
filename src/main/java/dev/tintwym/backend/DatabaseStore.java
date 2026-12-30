package dev.tintwym.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

@Component
public class DatabaseStore {
    private final ObjectMapper objectMapper;
    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final AtomicBoolean initialized = new AtomicBoolean(false);
    private volatile boolean ready;

    public DatabaseStore(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;

        String rawUrl = Env.get("DATABASE_URL").trim();
        if (rawUrl.isBlank()) {
            this.jdbcUrl = "";
            this.username = "";
            this.password = "";
        } else {
            try {
                URI uri = URI.create(rawUrl);
                String[] userInfo = uri.getUserInfo() == null ? new String[] {"", ""} : uri.getUserInfo().split(":", 2);
                String host = uri.getHost();
                int port = uri.getPort();
                String path = uri.getPath();
                String query = uri.getQuery();
                this.jdbcUrl = "jdbc:postgresql://" + host + (port > 0 ? ":" + port : "") + path + (query == null ? "" : "?" + query);
                this.username = userInfo.length > 0 ? userInfo[0] : "";
                this.password = userInfo.length > 1 ? userInfo[1] : "";
            } catch (Exception exception) {
                throw new IllegalStateException("Invalid DATABASE_URL", exception);
            }
        }

        initialize();
    }

    public boolean isEnabled() {
        return !jdbcUrl.isBlank();
    }

    public boolean isReady() {
        return ready;
    }

    public void initialize() {
        if (!isEnabled() || ready) {
            return;
        }
        if (initialized.getAndSet(true)) {
            // Another thread is initializing; wait briefly for result.
            for (int i = 0; i < 50 && !ready; i++) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            return;
        }

        Exception lastError = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try (Connection connection = openConnection(); Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS bookings (
                      id TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS trip_plans (
                      id TEXT PRIMARY KEY,
                      plan JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS users (
                      id TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      email TEXT UNIQUE NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                // Dedicated hash columns (never store plaintext passwords).
                statement.executeUpdate("""
                    ALTER TABLE users ADD COLUMN IF NOT EXISTS password_hash TEXT
                    """);
                statement.executeUpdate("""
                    ALTER TABLE users ADD COLUMN IF NOT EXISTS salt TEXT
                    """);
                statement.executeUpdate("""
                    UPDATE users
                    SET
                      password_hash = COALESCE(NULLIF(password_hash, ''), payload->>'passwordHash'),
                      salt = COALESCE(NULLIF(salt, ''), payload->>'salt')
                    WHERE password_hash IS NULL OR salt IS NULL
                       OR password_hash = '' OR salt = ''
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS sessions (
                      token TEXT PRIMARY KEY,
                      user_id TEXT NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                      expires_at TIMESTAMPTZ
                    )
                    """);
                statement.executeUpdate("""
                    ALTER TABLE sessions ADD COLUMN IF NOT EXISTS expires_at TIMESTAMPTZ
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS admin_sessions (
                      token TEXT PRIMARY KEY,
                      admin_id TEXT NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                      expires_at TIMESTAMPTZ NOT NULL
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS point_ledger (
                      id TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      user_id TEXT NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS redemptions (
                      id TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      user_id TEXT NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS saved_items (
                      user_id TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS calendar_blocks (
                      id TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      slug TEXT NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS tour_departures (
                      id TEXT PRIMARY KEY,
                      tour_slug TEXT NOT NULL,
                      departure_date DATE NOT NULL,
                      payload JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_tour_departures_slug_date
                    ON tour_departures (tour_slug, departure_date)
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS stay_reviews (
                      id TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      slug TEXT NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS admin_users (
                      id TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      email TEXT UNIQUE NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS catalog_tours (
                      slug TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS catalog_homestays (
                      slug TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS catalog_packages (
                      slug TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS email_verify_tokens (
                      token TEXT PRIMARY KEY,
                      user_id TEXT NOT NULL,
                      expires_at TIMESTAMPTZ NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS admin_audit_log (
                      id TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS app_alerts (
                      id TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      start_date DATE NOT NULL,
                      end_date DATE NOT NULL,
                      updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_app_alerts_dates
                    ON app_alerts (start_date, end_date)
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_bookings_guest_share ON bookings ((payload->>'guestShareToken'))
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_trip_plans_share ON trip_plans ((plan->>'shareToken'))
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS guest_travelers (
                      id TEXT PRIMARY KEY,
                      user_id TEXT NOT NULL,
                      payload JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_guest_travelers_user ON guest_travelers (user_id)
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS promo_codes (
                      id TEXT PRIMARY KEY,
                      code TEXT UNIQUE NOT NULL,
                      payload JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS guest_promo_claims (
                      id TEXT PRIMARY KEY,
                      user_id TEXT NOT NULL,
                      payload JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE UNIQUE INDEX IF NOT EXISTS idx_guest_promo_claims_user_promo
                    ON guest_promo_claims (user_id, (payload->>'promoId'))
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS saved_shares (
                      token TEXT PRIMARY KEY,
                      user_id TEXT NOT NULL,
                      payload JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_saved_shares_user ON saved_shares (user_id)
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS price_alerts (
                      id TEXT PRIMARY KEY,
                      user_id TEXT NOT NULL,
                      payload JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_price_alerts_user ON price_alerts (user_id)
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS payment_credits (
                      id TEXT PRIMARY KEY,
                      user_id TEXT NOT NULL,
                      booking_id TEXT,
                      payload JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_payment_credits_user ON payment_credits (user_id)
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_payment_credits_booking ON payment_credits (booking_id)
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS ops_entities (
                      id TEXT PRIMARY KEY,
                      kind TEXT NOT NULL,
                      payload JSONB NOT NULL,
                      updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_ops_entities_kind
                    ON ops_entities (kind, updated_at DESC)
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS guest_billing (
                      user_id TEXT PRIMARY KEY,
                      stripe_customer_id TEXT NOT NULL,
                      updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS guest_billing_methods (
                      id TEXT PRIMARY KEY,
                      user_id TEXT NOT NULL,
                      payload JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE UNIQUE INDEX IF NOT EXISTS idx_guest_billing_methods_user_pm
                    ON guest_billing_methods (user_id, (payload->>'stripePaymentMethodId'))
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS inquiry_messages (
                      id TEXT PRIMARY KEY,
                      booking_id TEXT NOT NULL,
                      payload JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_inquiry_messages_booking
                    ON inquiry_messages (booking_id, created_at)
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS browse_events (
                      id TEXT PRIMARY KEY,
                      user_id TEXT NOT NULL,
                      payload JSONB NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_browse_events_user ON browse_events (user_id, created_at)
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS guest_preferences (
                      user_id TEXT PRIMARY KEY,
                      payload JSONB NOT NULL,
                      updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS mmqr_records (
                      id TEXT PRIMARY KEY,
                      kind TEXT NOT NULL,
                      payload JSONB NOT NULL,
                      updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_mmqr_records_kind ON mmqr_records (kind, updated_at DESC)
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS admin_records (
                      collection TEXT NOT NULL,
                      id TEXT NOT NULL,
                      payload JSONB NOT NULL,
                      updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                      PRIMARY KEY (collection, id)
                    )
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS admin_files (
                      id TEXT PRIMARY KEY,
                      name TEXT NOT NULL,
                      content_type TEXT NOT NULL,
                      is_public BOOLEAN NOT NULL DEFAULT FALSE,
                      module TEXT NOT NULL DEFAULT '',
                      content BYTEA NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
                    )
                    """);
                // Overlap lookup indexes. ISO yyyy-MM-dd text is immutable; ::date / to_date are not.
                statement.executeUpdate("DROP INDEX IF EXISTS idx_bookings_confirmed_selection_dates");
                statement.executeUpdate("DROP INDEX IF EXISTS idx_calendar_blocks_slug_range");
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_bookings_confirmed_selection_dates
                    ON bookings (
                      (payload->>'selection'),
                      (NULLIF(payload->>'checkIn', '')),
                      (NULLIF(payload->>'checkOut', ''))
                    )
                    WHERE (payload->>'status') = 'confirmed'
                    """);
                statement.executeUpdate("""
                    CREATE INDEX IF NOT EXISTS idx_calendar_blocks_slug_range
                    ON calendar_blocks (
                      slug,
                      (NULLIF(payload->>'start', '')),
                      (NULLIF(payload->>'end', ''))
                    )
                    """);
                ready = true;
                return;
            } catch (Exception exception) {
                lastError = exception;
                System.err.println(
                    "[db] init attempt " + attempt + "/3 failed: " + exception.getMessage()
                );
                try {
                    Thread.sleep(attempt * 750L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }

        ready = false;
        initialized.set(false);
        System.err.println(
            "[db] init failed, using memory fallback: " +
                (lastError == null ? "unknown" : lastError.getMessage())
        );
    }


    public boolean saveBooking(BookingInquiry inquiry) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO bookings (id, payload, created_at) VALUES (?, CAST(? AS jsonb), ?::timestamptz) ON CONFLICT (id) DO NOTHING"
        )) {
            statement.setString(1, inquiry.id());
            statement.setString(2, objectMapper.writeValueAsString(inquiry));
            statement.setString(3, inquiry.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] booking save failed: " + exception.getMessage());
            return false;
        }
    }

    public void saveTripPlan(TripPlanResponse plan) {
        if (!ready) return;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO trip_plans (id, plan, created_at) VALUES (?, CAST(? AS jsonb), ?::timestamptz) ON CONFLICT (id) DO NOTHING"
        )) {
            statement.setString(1, plan.id());
            statement.setString(2, objectMapper.writeValueAsString(plan));
            statement.setString(3, plan.createdAt());
            statement.executeUpdate();
        } catch (Exception exception) {
            System.err.println("[db] trip plan save failed: " + exception.getMessage());
        }
    }

    public List<BookingInquiry> listBookings() {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM bookings ORDER BY created_at DESC LIMIT 2000"
        ); ResultSet resultSet = statement.executeQuery()) {
            List<BookingInquiry> items = new java.util.ArrayList<>();
            while (resultSet.next()) {
                items.add(objectMapper.readValue(resultSet.getString(1), BookingInquiry.class));
            }
            return items;
        } catch (Exception exception) {
            System.err.println("[db] list bookings failed: " + exception.getMessage());
            throw new IllegalStateException("Could not load bookings", exception);
        }
    }

    /** Bookings with created_at in [fromInclusive, toExclusive). No row cap — for analytics. */
    public List<BookingInquiry> listBookingsBetween(String fromInclusiveIso, String toExclusiveIso) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM bookings WHERE created_at >= ?::timestamptz AND created_at < ?::timestamptz ORDER BY created_at ASC"
        )) {
            statement.setString(1, fromInclusiveIso);
            statement.setString(2, toExclusiveIso);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<BookingInquiry> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), BookingInquiry.class));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] list bookings between failed: " + exception.getMessage());
            return List.of();
        }
    }

    public boolean updateBooking(BookingInquiry inquiry) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "UPDATE bookings SET payload = CAST(? AS jsonb) WHERE id = ?"
        )) {
            statement.setString(1, objectMapper.writeValueAsString(inquiry));
            statement.setString(2, inquiry.id());
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            System.err.println("[db] booking update failed: " + exception.getMessage());
            return false;
        }
    }

    public boolean deleteBooking(String id) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM bookings WHERE id = ?"
        )) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            System.err.println("[db] booking delete failed: " + exception.getMessage());
            return false;
        }
    }

    public BookingInquiry findBooking(String id) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM bookings WHERE id = ?"
        )) {
            statement.setString(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? objectMapper.readValue(resultSet.getString(1), BookingInquiry.class) : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] find booking failed: " + exception.getMessage());
            return null;
        }
    }

    /** Confirmed stay bookings whose check-out is on or after {@code fromDate} (ISO yyyy-MM-dd). */
    public List<BookingInquiry> listConfirmedStayBookings(String fromDate) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM bookings WHERE payload->>'status' = 'confirmed' "
                + "AND (payload->>'selection' LIKE 'homestay:%' OR payload->>'selection' LIKE 'package:%') "
                + "AND payload->>'checkOut' >= ?"
        )) {
            statement.setString(1, fromDate);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<BookingInquiry> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), BookingInquiry.class));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] list confirmed bookings failed: " + exception.getMessage());
            return List.of();
        }
    }

    public List<TripPlanResponse> listTripPlans() {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT plan::text FROM trip_plans ORDER BY created_at DESC LIMIT 100"
        ); ResultSet resultSet = statement.executeQuery()) {
            List<TripPlanResponse> items = new java.util.ArrayList<>();
            while (resultSet.next()) {
                items.add(objectMapper.readValue(resultSet.getString(1), TripPlanResponse.class));
            }
            return items;
        } catch (Exception exception) {
            System.err.println("[db] list trip plans failed: " + exception.getMessage());
            return List.of();
        }
    }

    /** Trip plans with created_at in [fromInclusive, toExclusive). No row cap — for analytics. */
    public List<TripPlanResponse> listTripPlansBetween(String fromInclusiveIso, String toExclusiveIso) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT plan::text FROM trip_plans WHERE created_at >= ?::timestamptz AND created_at < ?::timestamptz ORDER BY created_at ASC"
        )) {
            statement.setString(1, fromInclusiveIso);
            statement.setString(2, toExclusiveIso);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<TripPlanResponse> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), TripPlanResponse.class));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] list trip plans between failed: " + exception.getMessage());
            return List.of();
        }
    }

    public TripPlanResponse findTripPlan(String id) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT plan::text FROM trip_plans WHERE id = ?"
        )) {
            statement.setString(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next()
                    ? objectMapper.readValue(resultSet.getString(1), TripPlanResponse.class)
                    : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] find trip plan failed: " + exception.getMessage());
            return null;
        }
    }

    public TripPlanResponse findTripPlanByShareToken(String token) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT plan::text FROM trip_plans WHERE plan->>'shareToken' = ? LIMIT 1"
        )) {
            statement.setString(1, token);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next()
                    ? objectMapper.readValue(resultSet.getString(1), TripPlanResponse.class)
                    : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] find plan share failed: " + exception.getMessage());
            return null;
        }
    }

    public boolean updateTripPlan(TripPlanResponse plan) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "UPDATE trip_plans SET plan = CAST(? AS jsonb) WHERE id = ?"
        )) {
            statement.setString(1, objectMapper.writeValueAsString(plan));
            statement.setString(2, plan.id());
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            System.err.println("[db] trip plan update failed: " + exception.getMessage());
            return false;
        }
    }

    public BookingInquiry findBookingByGuestShareToken(String token) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM bookings WHERE payload->>'guestShareToken' = ? LIMIT 1"
        )) {
            statement.setString(1, token);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next()
                    ? objectMapper.readValue(resultSet.getString(1), BookingInquiry.class)
                    : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] find booking share failed: " + exception.getMessage());
            return null;
        }
    }

    public boolean saveEmailVerifyToken(String token, String userId, String expiresAt) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO email_verify_tokens (token, user_id, expires_at) VALUES (?, ?, ?::timestamptz)"
        )) {
            statement.setString(1, token);
            statement.setString(2, userId);
            statement.setString(3, expiresAt);
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] email verify save failed: " + exception.getMessage());
            return false;
        }
    }

    public String consumeEmailVerifyToken(String token) {
        if (!ready) return null;
        try (Connection connection = openConnection()) {
            String userId = null;
            try (PreparedStatement select = connection.prepareStatement(
                "SELECT user_id, expires_at::text FROM email_verify_tokens WHERE token = ?"
            )) {
                select.setString(1, token);
                try (ResultSet resultSet = select.executeQuery()) {
                    if (!resultSet.next()) return null;
                    userId = resultSet.getString(1);
                    Instant expires = Instant.parse(resultSet.getString(2));
                    if (Instant.now().isAfter(expires)) {
                        try (PreparedStatement delete = connection.prepareStatement(
                            "DELETE FROM email_verify_tokens WHERE token = ?"
                        )) {
                            delete.setString(1, token);
                            delete.executeUpdate();
                        }
                        return null;
                    }
                }
            }
            try (PreparedStatement delete = connection.prepareStatement(
                "DELETE FROM email_verify_tokens WHERE token = ?"
            )) {
                delete.setString(1, token);
                delete.executeUpdate();
            }
            return userId;
        } catch (Exception exception) {
            System.err.println("[db] email verify consume failed: " + exception.getMessage());
            return null;
        }
    }

    public int countBookings() {
        return count("SELECT COUNT(*) FROM bookings");
    }

    public int countTripPlans() {
        return count("SELECT COUNT(*) FROM trip_plans");
    }

    public boolean saveUser(GuestUserRecord user) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            """
                INSERT INTO users (id, payload, email, created_at, password_hash, salt)
                VALUES (?, CAST(? AS jsonb), ?, ?::timestamptz, ?, ?)
                ON CONFLICT (id) DO UPDATE SET
                  payload = CAST(? AS jsonb),
                  email = EXCLUDED.email,
                  password_hash = EXCLUDED.password_hash,
                  salt = EXCLUDED.salt
                """
        )) {
            String json = objectMapper.writeValueAsString(user);
            statement.setString(1, user.id());
            statement.setString(2, json);
            statement.setString(3, user.email().toLowerCase());
            statement.setString(4, user.createdAt());
            statement.setString(5, user.passwordHash());
            statement.setString(6, user.salt());
            statement.setString(7, json);
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] user save failed: " + exception.getMessage());
            return false;
        }
    }

    private GuestUserRecord readUserRow(ResultSet resultSet) throws Exception {
        GuestUserRecord fromPayload = objectMapper.readValue(resultSet.getString("payload"), GuestUserRecord.class);
        String columnHash = resultSet.getString("password_hash");
        String columnSalt = resultSet.getString("salt");
        boolean useHash = columnHash != null && !columnHash.isBlank();
        boolean useSalt = columnSalt != null && !columnSalt.isBlank();
        if (!useHash && !useSalt) {
            return fromPayload;
        }
        return new GuestUserRecord(
            fromPayload.id(),
            fromPayload.name(),
            fromPayload.email(),
            fromPayload.phone(),
            useHash ? columnHash : fromPayload.passwordHash(),
            useSalt ? columnSalt : fromPayload.salt(),
            fromPayload.emailVerified(),
            fromPayload.createdAt()
        );
    }

    public GuestUserRecord findUserByEmail(String email) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text AS payload, password_hash, salt FROM users WHERE email = ?"
        )) {
            statement.setString(1, email.toLowerCase());
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? readUserRow(resultSet) : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] find user email failed: " + exception.getMessage());
            return null;
        }
    }

    public GuestUserRecord findUserById(String id) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text AS payload, password_hash, salt FROM users WHERE id = ?"
        )) {
            statement.setString(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? readUserRow(resultSet) : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] find user id failed: " + exception.getMessage());
            return null;
        }
    }

    public List<GuestUserRecord> listUsers() {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text AS payload, password_hash, salt FROM users ORDER BY created_at DESC LIMIT 500"
        ); ResultSet resultSet = statement.executeQuery()) {
            List<GuestUserRecord> items = new java.util.ArrayList<>();
            while (resultSet.next()) {
                items.add(readUserRow(resultSet));
            }
            return items;
        } catch (Exception exception) {
            System.err.println("[db] list users failed: " + exception.getMessage());
            return List.of();
        }
    }

    public List<GuestUserRecord> listUsersBetween(String fromInclusiveIso, String toExclusiveIso) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text AS payload, password_hash, salt FROM users WHERE created_at >= ?::timestamptz AND created_at < ?::timestamptz ORDER BY created_at ASC"
        )) {
            statement.setString(1, fromInclusiveIso);
            statement.setString(2, toExclusiveIso);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<GuestUserRecord> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(readUserRow(resultSet));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] list users between failed: " + exception.getMessage());
            return List.of();
        }
    }

    public int countUsers() {
        return count("SELECT COUNT(*) FROM users");
    }

    public boolean saveSession(String token, String userId, String expiresAtIso) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO sessions (token, user_id, expires_at) VALUES (?, ?, ?::timestamptz) "
                + "ON CONFLICT (token) DO UPDATE SET user_id = EXCLUDED.user_id, expires_at = EXCLUDED.expires_at"
        )) {
            statement.setString(1, token);
            statement.setString(2, userId);
            statement.setString(3, expiresAtIso);
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] session save failed: " + exception.getMessage());
            return false;
        }
    }

    public String findSessionUserId(String token) {
        SessionBinding binding = findGuestSession(token);
        return binding == null ? null : binding.subjectId();
    }

    public SessionBinding findGuestSession(String token) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT user_id, expires_at FROM sessions WHERE token = ? AND (expires_at IS NULL OR expires_at > NOW())"
        )) {
            statement.setString(1, token);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) return null;
                String userId = resultSet.getString(1);
                java.sql.Timestamp expiresAt = resultSet.getTimestamp(2);
                Instant expires = expiresAt == null ? null : expiresAt.toInstant();
                return new SessionBinding(userId, expires);
            }
        } catch (Exception exception) {
            System.err.println("[db] session find failed: " + exception.getMessage());
            return null;
        }
    }

    public boolean saveAdminSession(String token, String adminId, String expiresAtIso) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO admin_sessions (token, admin_id, expires_at) VALUES (?, ?, ?::timestamptz) "
                + "ON CONFLICT (token) DO UPDATE SET admin_id = EXCLUDED.admin_id, expires_at = EXCLUDED.expires_at"
        )) {
            statement.setString(1, token);
            statement.setString(2, adminId);
            statement.setString(3, expiresAtIso);
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] admin session save failed: " + exception.getMessage());
            return false;
        }
    }

    public String findAdminSessionAdminId(String token) {
        SessionBinding binding = findAdminSession(token);
        return binding == null ? null : binding.subjectId();
    }

    public SessionBinding findAdminSession(String token) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT admin_id, expires_at FROM admin_sessions WHERE token = ? AND expires_at > NOW()"
        )) {
            statement.setString(1, token);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) return null;
                String adminId = resultSet.getString(1);
                java.sql.Timestamp expiresAt = resultSet.getTimestamp(2);
                Instant expires = expiresAt == null ? null : expiresAt.toInstant();
                return new SessionBinding(adminId, expires);
            }
        } catch (Exception exception) {
            System.err.println("[db] admin session find failed: " + exception.getMessage());
            return null;
        }
    }

    public record SessionBinding(String subjectId, Instant expiresAt) {}

    public void deleteAdminSession(String token) {
        if (!ready) return;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM admin_sessions WHERE token = ?"
        )) {
            statement.setString(1, token);
            statement.executeUpdate();
        } catch (Exception exception) {
            System.err.println("[db] admin session delete failed: " + exception.getMessage());
        }
    }

    public void deleteSession(String token) {
        if (!ready) return;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM sessions WHERE token = ?"
        )) {
            statement.setString(1, token);
            statement.executeUpdate();
        } catch (Exception exception) {
            System.err.println("[db] session delete failed: " + exception.getMessage());
        }
    }

    public void deleteSessionsForUser(String userId) {
        if (!ready || userId == null || userId.isBlank()) return;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM sessions WHERE user_id = ?"
        )) {
            statement.setString(1, userId);
            statement.executeUpdate();
        } catch (Exception exception) {
            System.err.println("[db] sessions delete-by-user failed: " + exception.getMessage());
        }
    }

    public boolean saveLedger(PointLedgerEntry entry) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO point_ledger (id, payload, user_id, created_at) VALUES (?, CAST(? AS jsonb), ?, ?::timestamptz) ON CONFLICT (id) DO NOTHING"
        )) {
            statement.setString(1, entry.id());
            statement.setString(2, objectMapper.writeValueAsString(entry));
            statement.setString(3, entry.userId());
            statement.setString(4, entry.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] ledger save failed: " + exception.getMessage());
            return false;
        }
    }

    public boolean ledgerExistsForBooking(String bookingId) {
        if (!ready || bookingId == null) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT 1 FROM point_ledger WHERE payload->>'bookingId' = ? LIMIT 1"
        )) {
            statement.setString(1, bookingId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        } catch (Exception exception) {
            return false;
        }
    }

    public List<PointLedgerEntry> listLedger(String userId) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM point_ledger WHERE user_id = ? ORDER BY created_at DESC LIMIT 200"
        )) {
            statement.setString(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<PointLedgerEntry> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), PointLedgerEntry.class));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] list ledger failed: " + exception.getMessage());
            return List.of();
        }
    }

    public int sumLedger(String userId) {
        if (!ready) return 0;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT COALESCE(SUM((payload->>'delta')::int), 0) FROM point_ledger WHERE user_id = ?"
        )) {
            statement.setString(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getInt(1) : 0;
            }
        } catch (Exception exception) {
            return 0;
        }
    }

    /** Sum of positive ledger entries, excluding redemption hold rollbacks/refunds (reason prefix "Redeem "). */
    public int sumLifetimeLedger(String userId) {
        if (!ready) return 0;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT COALESCE(SUM((payload->>'delta')::int), 0) FROM point_ledger "
                + "WHERE user_id = ? AND (payload->>'delta')::int > 0 "
                + "AND COALESCE(payload->>'reason', '') NOT LIKE 'Redeem %'"
        )) {
            statement.setString(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getInt(1) : 0;
            }
        } catch (Exception exception) {
            return 0;
        }
    }

    public boolean saveRedemption(Redemption redemption) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO redemptions (id, payload, user_id, created_at) VALUES (?, CAST(? AS jsonb), ?, ?::timestamptz) "
                + "ON CONFLICT (id) DO UPDATE SET payload = CAST(? AS jsonb)"
        )) {
            String json = objectMapper.writeValueAsString(redemption);
            statement.setString(1, redemption.id());
            statement.setString(2, json);
            statement.setString(3, redemption.userId());
            statement.setString(4, redemption.createdAt());
            statement.setString(5, json);
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] redemption save failed: " + exception.getMessage());
            return false;
        }
    }

    public Redemption findRedemption(String id) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM redemptions WHERE id = ?"
        )) {
            statement.setString(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? objectMapper.readValue(resultSet.getString(1), Redemption.class) : null;
            }
        } catch (Exception exception) {
            return null;
        }
    }

    public List<Redemption> listRedemptions() {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM redemptions ORDER BY created_at DESC LIMIT 300"
        ); ResultSet resultSet = statement.executeQuery()) {
            List<Redemption> items = new java.util.ArrayList<>();
            while (resultSet.next()) {
                items.add(objectMapper.readValue(resultSet.getString(1), Redemption.class));
            }
            return items;
        } catch (Exception exception) {
            return List.of();
        }
    }

    public List<Redemption> listRedemptionsForUser(String userId) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM redemptions WHERE user_id = ? ORDER BY created_at DESC LIMIT 100"
        )) {
            statement.setString(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<Redemption> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), Redemption.class));
                }
                return items;
            }
        } catch (Exception exception) {
            return List.of();
        }
    }

    public boolean saveSavedItems(String userId, List<SavedItem> items) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO saved_items (user_id, payload, updated_at) VALUES (?, CAST(? AS jsonb), NOW()) "
                + "ON CONFLICT (user_id) DO UPDATE SET payload = CAST(? AS jsonb), updated_at = NOW()"
        )) {
            String json = objectMapper.writeValueAsString(items);
            statement.setString(1, userId);
            statement.setString(2, json);
            statement.setString(3, json);
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] saved items failed: " + exception.getMessage());
            return false;
        }
    }

    public List<SavedItem> listSavedItems(String userId) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM saved_items WHERE user_id = ?"
        )) {
            statement.setString(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) return List.of();
                return objectMapper.readValue(
                    resultSet.getString(1),
                    objectMapper.getTypeFactory().constructCollectionType(List.class, SavedItem.class)
                );
            }
        } catch (Exception exception) {
            return List.of();
        }
    }

    public boolean saveAppAlert(AppAlert alert) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            """
            INSERT INTO app_alerts (id, payload, start_date, end_date, updated_at)
            VALUES (?, CAST(? AS jsonb), ?::date, ?::date, NOW())
            ON CONFLICT (id) DO UPDATE SET
              payload = EXCLUDED.payload,
              start_date = EXCLUDED.start_date,
              end_date = EXCLUDED.end_date,
              updated_at = NOW()
            """
        )) {
            statement.setString(1, alert.id());
            statement.setString(2, objectMapper.writeValueAsString(alert));
            statement.setString(3, alert.startDate());
            statement.setString(4, alert.endDate());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] app alert save failed: " + exception.getMessage());
            return false;
        }
    }

    public boolean deleteAppAlert(String id) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM app_alerts WHERE id = ?"
        )) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            return false;
        }
    }

    public List<AppAlert> listAppAlerts() {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM app_alerts ORDER BY start_date ASC LIMIT 500"
        )) {
            try (ResultSet resultSet = statement.executeQuery()) {
                List<AppAlert> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), AppAlert.class));
                }
                return items;
            }
        } catch (Exception exception) {
            return List.of();
        }
    }

    public int countAppAlerts() {
        if (!ready) return 0;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT COUNT(*) FROM app_alerts"
        )) {
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) return resultSet.getInt(1);
            }
        } catch (Exception exception) {
            return 0;
        }
        return 0;
    }

    public boolean saveCalendarBlock(CalendarBlock block) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO calendar_blocks (id, payload, slug, created_at) VALUES (?, CAST(? AS jsonb), ?, ?::timestamptz) ON CONFLICT (id) DO NOTHING"
        )) {
            statement.setString(1, block.id());
            statement.setString(2, objectMapper.writeValueAsString(block));
            statement.setString(3, block.slug());
            statement.setString(4, block.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            return false;
        }
    }

    public boolean updateCalendarBlock(CalendarBlock block) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "UPDATE calendar_blocks SET payload = CAST(? AS jsonb), slug = ? WHERE id = ?"
        )) {
            statement.setString(1, objectMapper.writeValueAsString(block));
            statement.setString(2, block.slug());
            statement.setString(3, block.id());
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            System.err.println("[db] calendar block update failed: " + exception.getMessage());
            return false;
        }
    }

    public boolean deleteCalendarBlock(String id) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM calendar_blocks WHERE id = ?"
        )) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            return false;
        }
    }

    public List<CalendarBlock> listCalendarBlocks(String slug) {
        if (!ready) return List.of();
        String sql = slug == null || slug.isBlank()
            ? "SELECT payload::text FROM calendar_blocks ORDER BY created_at DESC LIMIT 500"
            : "SELECT payload::text FROM calendar_blocks WHERE slug = ? ORDER BY created_at DESC LIMIT 200";
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            if (slug != null && !slug.isBlank()) statement.setString(1, slug);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<CalendarBlock> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), CalendarBlock.class));
                }
                return items;
            }
        } catch (Exception exception) {
            return List.of();
        }
    }

    public boolean saveTourDeparture(TourDeparture departure) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO tour_departures (id, tour_slug, departure_date, payload, created_at) VALUES (?, ?, ?::date, CAST(? AS jsonb), ?::timestamptz) ON CONFLICT (id) DO NOTHING"
        )) {
            statement.setString(1, departure.id());
            statement.setString(2, departure.tourSlug());
            statement.setString(3, departure.departureDate());
            statement.setString(4, objectMapper.writeValueAsString(departure));
            statement.setString(5, departure.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] tour departure save failed: " + exception.getMessage());
            return false;
        }
    }

    public boolean updateTourDeparture(TourDeparture departure) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "UPDATE tour_departures SET tour_slug = ?, departure_date = ?::date, payload = CAST(? AS jsonb) WHERE id = ?"
        )) {
            statement.setString(1, departure.tourSlug());
            statement.setString(2, departure.departureDate());
            statement.setString(3, objectMapper.writeValueAsString(departure));
            statement.setString(4, departure.id());
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            System.err.println("[db] tour departure update failed: " + exception.getMessage());
            return false;
        }
    }

    public boolean deleteTourDeparture(String id) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM tour_departures WHERE id = ?"
        )) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            return false;
        }
    }

    public List<TourDeparture> listTourDepartures(String tourSlug, @Nullable String fromDateInclusive) {
        if (!ready) return List.of();
        StringBuilder sql = new StringBuilder("SELECT payload::text FROM tour_departures WHERE 1=1");
        List<Object> params = new java.util.ArrayList<>();
        if (tourSlug != null && !tourSlug.isBlank()) {
            sql.append(" AND tour_slug = ?");
            params.add(tourSlug);
        }
        if (fromDateInclusive != null && !fromDateInclusive.isBlank()) {
            sql.append(" AND departure_date >= ?::date");
            params.add(fromDateInclusive);
        }
        sql.append(" ORDER BY departure_date ASC, created_at ASC LIMIT 500");
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            for (int index = 0; index < params.size(); index++) {
                statement.setObject(index + 1, params.get(index));
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                List<TourDeparture> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), TourDeparture.class));
                }
                return items;
            }
        } catch (Exception exception) {
            return List.of();
        }
    }

    public boolean saveModeratedStayReview(ModeratedStayReview review) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO stay_reviews (id, payload, slug, created_at) VALUES (?, CAST(? AS jsonb), ?, ?::timestamptz) ON CONFLICT (id) DO NOTHING"
        )) {
            statement.setString(1, review.id());
            statement.setString(2, objectMapper.writeValueAsString(review));
            statement.setString(3, review.slug());
            statement.setString(4, review.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            return false;
        }
    }

    public boolean updateModeratedStayReview(ModeratedStayReview review) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "UPDATE stay_reviews SET payload = CAST(? AS jsonb), slug = ? WHERE id = ?"
        )) {
            statement.setString(1, objectMapper.writeValueAsString(review));
            statement.setString(2, review.slug());
            statement.setString(3, review.id());
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            System.err.println("[db] stay review update failed: " + exception.getMessage());
            return false;
        }
    }

    public boolean deleteModeratedStayReview(String id) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM stay_reviews WHERE id = ?"
        )) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            return false;
        }
    }

    public List<ModeratedStayReview> listModeratedStayReviews(String slug) {
        if (!ready) return List.of();
        String sql = slug == null || slug.isBlank()
            ? "SELECT payload::text FROM stay_reviews ORDER BY created_at DESC LIMIT 500"
            : "SELECT payload::text FROM stay_reviews WHERE slug = ? ORDER BY created_at DESC LIMIT 200";
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            if (slug != null && !slug.isBlank()) statement.setString(1, slug);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<ModeratedStayReview> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), ModeratedStayReview.class));
                }
                return items;
            }
        } catch (Exception exception) {
            return List.of();
        }
    }

    public boolean saveAdminUser(AdminUserRecord user) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO admin_users (id, payload, email, created_at) VALUES (?, CAST(? AS jsonb), ?, ?::timestamptz) "
                + "ON CONFLICT (id) DO UPDATE SET payload = CAST(? AS jsonb), email = EXCLUDED.email"
        )) {
            String json = objectMapper.writeValueAsString(user);
            statement.setString(1, user.id());
            statement.setString(2, json);
            statement.setString(3, user.email().toLowerCase());
            statement.setString(4, user.createdAt());
            statement.setString(5, json);
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] admin user save failed: " + exception.getMessage());
            return false;
        }
    }

    public AdminUserRecord findAdminByEmail(String email) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM admin_users WHERE email = ?"
        )) {
            statement.setString(1, email.toLowerCase());
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? objectMapper.readValue(resultSet.getString(1), AdminUserRecord.class) : null;
            }
        } catch (Exception exception) {
            return null;
        }
    }

    public List<AdminUserRecord> listAdminUsers() {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM admin_users ORDER BY created_at DESC"
        ); ResultSet resultSet = statement.executeQuery()) {
            List<AdminUserRecord> items = new java.util.ArrayList<>();
            while (resultSet.next()) {
                items.add(objectMapper.readValue(resultSet.getString(1), AdminUserRecord.class));
            }
            return items;
        } catch (Exception exception) {
            return List.of();
        }
    }

    public boolean saveCatalogTour(Tour tour) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO catalog_tours (slug, payload, updated_at) VALUES (?, CAST(? AS jsonb), NOW()) "
                + "ON CONFLICT (slug) DO UPDATE SET payload = CAST(? AS jsonb), updated_at = NOW()"
        )) {
            String json = objectMapper.writeValueAsString(tour);
            statement.setString(1, tour.slug());
            statement.setString(2, json);
            statement.setString(3, json);
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            return false;
        }
    }

    public boolean deleteCatalogTour(String slug) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM catalog_tours WHERE slug = ?"
        )) {
            statement.setString(1, slug);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            return false;
        }
    }

    public List<Tour> listCatalogTours() {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM catalog_tours ORDER BY slug"
        ); ResultSet resultSet = statement.executeQuery()) {
            List<Tour> items = new java.util.ArrayList<>();
            while (resultSet.next()) {
                items.add(objectMapper.readValue(resultSet.getString(1), Tour.class));
            }
            return items;
        } catch (Exception exception) {
            return List.of();
        }
    }

    public boolean saveCatalogHomestay(Homestay stay) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO catalog_homestays (slug, payload, updated_at) VALUES (?, CAST(? AS jsonb), NOW()) "
                + "ON CONFLICT (slug) DO UPDATE SET payload = CAST(? AS jsonb), updated_at = NOW()"
        )) {
            String json = objectMapper.writeValueAsString(stay);
            statement.setString(1, stay.slug());
            statement.setString(2, json);
            statement.setString(3, json);
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            return false;
        }
    }

    public boolean deleteCatalogHomestay(String slug) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM catalog_homestays WHERE slug = ?"
        )) {
            statement.setString(1, slug);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            return false;
        }
    }

    public List<Homestay> listCatalogHomestays() {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM catalog_homestays ORDER BY slug"
        ); ResultSet resultSet = statement.executeQuery()) {
            List<Homestay> items = new java.util.ArrayList<>();
            while (resultSet.next()) {
                items.add(objectMapper.readValue(resultSet.getString(1), Homestay.class));
            }
            return items;
        } catch (Exception exception) {
            return List.of();
        }
    }

    public boolean saveCatalogPackage(TravelPackage travelPackage) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO catalog_packages (slug, payload, updated_at) VALUES (?, CAST(? AS jsonb), NOW()) "
                + "ON CONFLICT (slug) DO UPDATE SET payload = CAST(? AS jsonb), updated_at = NOW()"
        )) {
            String json = objectMapper.writeValueAsString(travelPackage);
            statement.setString(1, travelPackage.slug());
            statement.setString(2, json);
            statement.setString(3, json);
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            return false;
        }
    }

    public boolean deleteCatalogPackage(String slug) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM catalog_packages WHERE slug = ?"
        )) {
            statement.setString(1, slug);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            return false;
        }
    }

    public List<TravelPackage> listCatalogPackages() {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM catalog_packages ORDER BY slug"
        ); ResultSet resultSet = statement.executeQuery()) {
            List<TravelPackage> items = new java.util.ArrayList<>();
            while (resultSet.next()) {
                items.add(objectMapper.readValue(resultSet.getString(1), TravelPackage.class));
            }
            return items;
        } catch (Exception exception) {
            return List.of();
        }
    }

    public boolean saveAuditEntry(AdminAuditEntry entry) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO admin_audit_log (id, payload, created_at) VALUES (?, CAST(? AS jsonb), ?::timestamptz)"
        )) {
            statement.setString(1, entry.id());
            statement.setString(2, objectMapper.writeValueAsString(entry));
            statement.setString(3, entry.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] audit save failed: " + exception.getMessage());
            return false;
        }
    }

    public List<AdminAuditEntry> listAuditEntries(int limit) {
        if (!ready) return List.of();
        int cap = Math.min(Math.max(limit, 1), 1000);
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM admin_audit_log ORDER BY created_at DESC LIMIT ?"
        )) {
            statement.setInt(1, cap);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<AdminAuditEntry> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), AdminAuditEntry.class));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] list audit failed: " + exception.getMessage());
            return List.of();
        }
    }

    public boolean saveGuestTraveler(GuestTraveler traveler) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO guest_travelers (id, user_id, payload, created_at) VALUES (?, ?, CAST(? AS jsonb), ?::timestamptz) "
                + "ON CONFLICT (id) DO UPDATE SET payload = EXCLUDED.payload"
        )) {
            statement.setString(1, traveler.id());
            statement.setString(2, traveler.userId());
            statement.setString(3, objectMapper.writeValueAsString(traveler));
            statement.setString(4, traveler.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] guest traveler save failed: " + exception.getMessage());
            return false;
        }
    }

    public boolean deleteGuestTraveler(String id, String userId) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM guest_travelers WHERE id = ? AND user_id = ?"
        )) {
            statement.setString(1, id);
            statement.setString(2, userId);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            System.err.println("[db] guest traveler delete failed: " + exception.getMessage());
            return false;
        }
    }

    public List<GuestTraveler> listGuestTravelers(String userId) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM guest_travelers WHERE user_id = ? ORDER BY created_at ASC LIMIT 100"
        )) {
            statement.setString(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<GuestTraveler> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), GuestTraveler.class));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] list guest travelers failed: " + exception.getMessage());
            return List.of();
        }
    }

    public boolean savePromoCode(PromoCode promo) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO promo_codes (id, code, payload, created_at) VALUES (?, ?, CAST(? AS jsonb), ?::timestamptz) "
                + "ON CONFLICT (id) DO UPDATE SET payload = EXCLUDED.payload, code = EXCLUDED.code"
        )) {
            statement.setString(1, promo.id());
            statement.setString(2, promo.code());
            statement.setString(3, objectMapper.writeValueAsString(promo));
            statement.setString(4, promo.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] promo save failed: " + exception.getMessage());
            return false;
        }
    }

    public boolean deletePromoCode(String id) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM promo_codes WHERE id = ?"
        )) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            System.err.println("[db] promo delete failed: " + exception.getMessage());
            return false;
        }
    }

    public PromoCode findPromoCode(String id) {
        return findPromo("SELECT payload::text FROM promo_codes WHERE id = ?", id);
    }

    public PromoCode findPromoCodeByCode(String code) {
        return findPromo("SELECT payload::text FROM promo_codes WHERE code = ?", code);
    }

    private PromoCode findPromo(String sql, String value) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, value);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? objectMapper.readValue(resultSet.getString(1), PromoCode.class) : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] find promo failed: " + exception.getMessage());
            return null;
        }
    }

    public List<PromoCode> listPromoCodes() {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM promo_codes ORDER BY created_at DESC LIMIT 500"
        ); ResultSet resultSet = statement.executeQuery()) {
            List<PromoCode> items = new java.util.ArrayList<>();
            while (resultSet.next()) {
                items.add(objectMapper.readValue(resultSet.getString(1), PromoCode.class));
            }
            return items;
        } catch (Exception exception) {
            System.err.println("[db] list promos failed: " + exception.getMessage());
            return List.of();
        }
    }

    public boolean savePromoClaim(GuestPromoClaim claim) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO guest_promo_claims (id, user_id, payload, created_at) VALUES (?, ?, CAST(? AS jsonb), ?::timestamptz) "
                + "ON CONFLICT (id) DO UPDATE SET payload = EXCLUDED.payload"
        )) {
            statement.setString(1, claim.id());
            statement.setString(2, claim.userId());
            statement.setString(3, objectMapper.writeValueAsString(claim));
            statement.setString(4, claim.claimedAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] promo claim save failed: " + exception.getMessage());
            return false;
        }
    }

    public List<GuestPromoClaim> listPromoClaims(String userId) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM guest_promo_claims WHERE user_id = ? ORDER BY created_at DESC LIMIT 200"
        )) {
            statement.setString(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<GuestPromoClaim> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), GuestPromoClaim.class));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] list promo claims failed: " + exception.getMessage());
            return List.of();
        }
    }

    /** Replaces any existing share for the owner so only the newest token resolves. */
    public boolean replaceSavedShare(SavedShareRecord share) {
        if (!ready) return false;
        try (Connection connection = openConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement delete = connection.prepareStatement(
                "DELETE FROM saved_shares WHERE user_id = ?"
            ); PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO saved_shares (token, user_id, payload, created_at) VALUES (?, ?, CAST(? AS jsonb), ?::timestamptz)"
            )) {
                delete.setString(1, share.userId());
                delete.executeUpdate();
                insert.setString(1, share.token());
                insert.setString(2, share.userId());
                insert.setString(3, objectMapper.writeValueAsString(share));
                insert.setString(4, share.createdAt());
                insert.executeUpdate();
                connection.commit();
                return true;
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        } catch (Exception exception) {
            System.err.println("[db] saved share save failed: " + exception.getMessage());
            return false;
        }
    }

    public SavedShareRecord findSavedShare(String token) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM saved_shares WHERE token = ?"
        )) {
            statement.setString(1, token);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? objectMapper.readValue(resultSet.getString(1), SavedShareRecord.class) : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] find saved share failed: " + exception.getMessage());
            return null;
        }
    }

    public boolean savePriceAlert(PriceAlert alert) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO price_alerts (id, user_id, payload, created_at) VALUES (?, ?, CAST(? AS jsonb), ?::timestamptz) "
                + "ON CONFLICT (id) DO UPDATE SET payload = EXCLUDED.payload"
        )) {
            statement.setString(1, alert.id());
            statement.setString(2, alert.userId());
            statement.setString(3, objectMapper.writeValueAsString(alert));
            statement.setString(4, alert.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] price alert save failed: " + exception.getMessage());
            return false;
        }
    }

    public boolean deletePriceAlert(String id, String userId) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM price_alerts WHERE id = ? AND user_id = ?"
        )) {
            statement.setString(1, id);
            statement.setString(2, userId);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            System.err.println("[db] price alert delete failed: " + exception.getMessage());
            return false;
        }
    }

    public List<PriceAlert> listPriceAlerts(String userId) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM price_alerts WHERE user_id = ? ORDER BY created_at DESC LIMIT 200"
        )) {
            statement.setString(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<PriceAlert> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), PriceAlert.class));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] list price alerts failed: " + exception.getMessage());
            return List.of();
        }
    }

    public List<PriceAlert> listAllPriceAlerts(int limit) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM price_alerts ORDER BY created_at DESC LIMIT ?"
        )) {
            statement.setInt(1, limit);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<PriceAlert> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), PriceAlert.class));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] list all price alerts failed: " + exception.getMessage());
            return List.of();
        }
    }

    public boolean savePaymentCredit(PaymentCredit credit) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO payment_credits (id, user_id, booking_id, payload, created_at) VALUES (?, ?, ?, CAST(? AS jsonb), ?::timestamptz) "
                + "ON CONFLICT (id) DO UPDATE SET payload = EXCLUDED.payload"
        )) {
            statement.setString(1, credit.id());
            statement.setString(2, credit.userId());
            statement.setString(3, credit.bookingId());
            statement.setString(4, objectMapper.writeValueAsString(credit));
            statement.setString(5, credit.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] payment credit save failed: " + exception.getMessage());
            return false;
        }
    }

    public List<PaymentCredit> listPaymentCreditsForUser(String userId) {
        return listPayloads(
            "SELECT payload::text FROM payment_credits WHERE user_id = ? ORDER BY created_at DESC LIMIT 200",
            PaymentCredit.class,
            "payment credits",
            userId
        );
    }

    public List<PaymentCredit> listPaymentCreditsForBooking(String bookingId) {
        return listPayloads(
            "SELECT payload::text FROM payment_credits WHERE booking_id = ? ORDER BY created_at DESC LIMIT 200",
            PaymentCredit.class,
            "booking payment credits",
            bookingId
        );
    }

    public @Nullable PaymentCredit findPaymentCredit(String id) {
        List<PaymentCredit> items = listPayloads(
            "SELECT payload::text FROM payment_credits WHERE id = ?",
            PaymentCredit.class,
            "payment credit",
            id
        );
        return items.isEmpty() ? null : items.getFirst();
    }

    public List<PaymentCredit> listPaymentCredits(int limit) {
        return listPayloads(
            "SELECT payload::text FROM payment_credits ORDER BY created_at DESC LIMIT ?",
            PaymentCredit.class,
            "all payment credits",
            limit
        );
    }

    public @Nullable String findStripeCustomerId(String userId) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT stripe_customer_id FROM guest_billing WHERE user_id = ?"
        )) {
            statement.setString(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getString(1) : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] find stripe customer failed: " + exception.getMessage());
            return null;
        }
    }

    public boolean saveStripeCustomerId(String userId, String customerId) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO guest_billing (user_id, stripe_customer_id, updated_at) VALUES (?, ?, NOW()) "
                + "ON CONFLICT (user_id) DO UPDATE SET stripe_customer_id = EXCLUDED.stripe_customer_id, updated_at = NOW()"
        )) {
            statement.setString(1, userId);
            statement.setString(2, customerId);
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] save stripe customer failed: " + exception.getMessage());
            return false;
        }
    }

    public boolean saveBillingMethod(BillingMethod method) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO guest_billing_methods (id, user_id, payload, created_at) VALUES (?, ?, CAST(? AS jsonb), ?::timestamptz) "
                + "ON CONFLICT (id) DO UPDATE SET payload = EXCLUDED.payload"
        )) {
            statement.setString(1, method.id());
            statement.setString(2, method.userId());
            statement.setString(3, objectMapper.writeValueAsString(method));
            statement.setString(4, method.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] billing method save failed: " + exception.getMessage());
            return false;
        }
    }

    public List<BillingMethod> listBillingMethods(String userId) {
        return listPayloads(
            "SELECT payload::text FROM guest_billing_methods WHERE user_id = ? ORDER BY created_at ASC LIMIT 50",
            BillingMethod.class,
            "billing methods",
            userId
        );
    }

    public boolean deleteBillingMethod(String id, String userId) {
        return deleteOwned("DELETE FROM guest_billing_methods WHERE id = ? AND user_id = ?", id, userId, "billing method");
    }

    public boolean saveInquiryMessage(InquiryMessage message) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO inquiry_messages (id, booking_id, payload, created_at) VALUES (?, ?, CAST(? AS jsonb), ?::timestamptz) "
                + "ON CONFLICT (id) DO NOTHING"
        )) {
            statement.setString(1, message.id());
            statement.setString(2, message.bookingId());
            statement.setString(3, objectMapper.writeValueAsString(message));
            statement.setString(4, message.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] inquiry message save failed: " + exception.getMessage());
            return false;
        }
    }

    /** Newest {@code limit} messages, returned oldest-first for thread display. */
    public List<InquiryMessage> listInquiryMessages(String bookingId, int limit) {
        List<InquiryMessage> newest = listPayloads(
            "SELECT payload::text FROM inquiry_messages WHERE booking_id = ? ORDER BY created_at DESC LIMIT ?",
            InquiryMessage.class,
            "inquiry messages",
            bookingId,
            limit
        );
        List<InquiryMessage> ordered = new java.util.ArrayList<>(newest);
        java.util.Collections.reverse(ordered);
        return ordered;
    }

    public boolean saveBrowseEvent(BrowseEvent event) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO browse_events (id, user_id, payload, created_at) VALUES (?, ?, CAST(? AS jsonb), ?::timestamptz) "
                + "ON CONFLICT (id) DO UPDATE SET payload = EXCLUDED.payload, created_at = EXCLUDED.created_at"
        )) {
            statement.setString(1, event.id());
            statement.setString(2, event.userId());
            statement.setString(3, objectMapper.writeValueAsString(event));
            statement.setString(4, event.createdAt());
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] browse event save failed: " + exception.getMessage());
            return false;
        }
    }

    public List<BrowseEvent> listBrowseEvents(String userId, int limit) {
        return listPayloads(
            "SELECT payload::text FROM browse_events WHERE user_id = ? ORDER BY created_at DESC LIMIT ?",
            BrowseEvent.class,
            "browse events",
            userId,
            limit
        );
    }

    /** Keeps only the newest {@code keep} events for the user. */
    public void pruneBrowseEvents(String userId, int keep) {
        if (!ready) return;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM browse_events WHERE user_id = ? AND id NOT IN ("
                + "SELECT id FROM browse_events WHERE user_id = ? ORDER BY created_at DESC LIMIT ?)"
        )) {
            statement.setString(1, userId);
            statement.setString(2, userId);
            statement.setInt(3, keep);
            statement.executeUpdate();
        } catch (Exception exception) {
            System.err.println("[db] browse prune failed: " + exception.getMessage());
        }
    }

    public boolean saveGuestPreferences(GuestPreferences preferences) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO guest_preferences (user_id, payload, updated_at) VALUES (?, CAST(? AS jsonb), NOW()) "
                + "ON CONFLICT (user_id) DO UPDATE SET payload = EXCLUDED.payload, updated_at = NOW()"
        )) {
            statement.setString(1, preferences.userId());
            statement.setString(2, objectMapper.writeValueAsString(preferences));
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] guest preferences save failed: " + exception.getMessage());
            return false;
        }
    }

    public @Nullable GuestPreferences findGuestPreferences(String userId) {
        List<GuestPreferences> items = listPayloads(
            "SELECT payload::text FROM guest_preferences WHERE user_id = ?",
            GuestPreferences.class,
            "guest preferences",
            userId
        );
        return items.isEmpty() ? null : items.getFirst();
    }

    private <T> List<T> listPayloads(String sql, Class<T> type, String label, Object... params) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < params.length; index++) {
                statement.setObject(index + 1, params[index]);
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                List<T> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), type));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] list " + label + " failed: " + exception.getMessage());
            return List.of();
        }
    }

    private boolean deleteOwned(String sql, String id, String userId, String label) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            statement.setString(2, userId);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            System.err.println("[db] " + label + " delete failed: " + exception.getMessage());
            return false;
        }
    }

    private int count(String sql) {
        if (!ready) return 0;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(sql); ResultSet resultSet = statement.executeQuery()) {
            if (resultSet.next()) {
                return resultSet.getInt(1);
            }
        } catch (Exception exception) {
            System.err.println("[db] count failed: " + exception.getMessage());
        }
        return 0;
    }

    public boolean saveOpsEntity(String kind, String id, Object payload) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            """
            INSERT INTO ops_entities (id, kind, payload, updated_at)
            VALUES (?, ?, CAST(? AS jsonb), NOW())
            ON CONFLICT (id) DO UPDATE SET
              kind = EXCLUDED.kind,
              payload = EXCLUDED.payload,
              updated_at = NOW()
            """
        )) {
            statement.setString(1, id);
            statement.setString(2, kind);
            statement.setString(3, objectMapper.writeValueAsString(payload));
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] ops entity save failed: " + exception.getMessage());
            return false;
        }
    }

    public boolean deleteOpsEntity(String id) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM ops_entities WHERE id = ?"
        )) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        } catch (Exception exception) {
            System.err.println("[db] ops entity delete failed: " + exception.getMessage());
            return false;
        }
    }

    public <T> List<T> listOpsEntities(String kind, Class<T> type) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            """
            SELECT payload::text FROM ops_entities
            WHERE kind = ?
            ORDER BY updated_at DESC
            LIMIT 500
            """
        )) {
            statement.setString(1, kind);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<T> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), type));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] ops entity list failed: " + exception.getMessage());
            return List.of();
        }
    }

    public boolean saveMmqrRecord(String kind, String id, Object payload) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            """
            INSERT INTO mmqr_records (id, kind, payload, updated_at)
            VALUES (?, ?, CAST(? AS jsonb), NOW())
            ON CONFLICT (id) DO UPDATE SET payload = EXCLUDED.payload, updated_at = NOW()
            """
        )) {
            statement.setString(1, id);
            statement.setString(2, kind);
            statement.setString(3, objectMapper.writeValueAsString(payload));
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] mmqr save failed: " + exception.getMessage());
            return false;
        }
    }

    public <T> @Nullable T findMmqrRecord(String id, Class<T> type) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM mmqr_records WHERE id = ?"
        )) {
            statement.setString(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? objectMapper.readValue(resultSet.getString(1), type) : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] mmqr find failed: " + exception.getMessage());
            throw new ApiException(503, "Could not load payment details. Please try again.");
        }
    }

    public <T> List<T> listMmqrRecords(String kind, Class<T> type) {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM mmqr_records WHERE kind = ? ORDER BY updated_at DESC LIMIT 200"
        )) {
            statement.setString(1, kind);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<T> items = new java.util.ArrayList<>();
                while (resultSet.next()) {
                    items.add(objectMapper.readValue(resultSet.getString(1), type));
                }
                return items;
            }
        } catch (Exception exception) {
            System.err.println("[db] mmqr list failed: " + exception.getMessage());
            throw new ApiException(503, "Could not load payments. Please try again.");
        }
    }

    public void deleteMmqrRecord(String id) {
        if (!ready) return;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "DELETE FROM mmqr_records WHERE id = ?"
        )) {
            statement.setString(1, id);
            statement.executeUpdate();
        } catch (Exception exception) {
            System.err.println("[db] mmqr delete failed: " + exception.getMessage());
        }
    }

    // ------------------------------------------------------------ admin workspace

    record AdminRecordRow(String collection, String id, Map<String, Object> payload) {}

    record AdminFileRow(String id, String name, String contentType, boolean isPublic, String module, byte[] content) {}

    private static final com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>> MAP_TYPE =
        new com.fasterxml.jackson.core.type.TypeReference<>() {};

    List<AdminRecordRow> listAdminRecords() {
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT collection, id, payload::text FROM admin_records ORDER BY updated_at"
        ); ResultSet rs = statement.executeQuery()) {
            List<AdminRecordRow> rows = new java.util.ArrayList<>();
            while (rs.next()) {
                rows.add(new AdminRecordRow(rs.getString(1), rs.getString(2), objectMapper.readValue(rs.getString(3), MAP_TYPE)));
            }
            return rows;
        } catch (Exception exception) {
            System.err.println("[db] admin records load failed: " + exception.getMessage());
            throw new ApiException(503, "Could not load admin data. Please try again.");
        }
    }

    void saveAdminRecords(List<AdminRecordRow> rows, boolean replaceAll, List<String> keep) {
        try (Connection connection = openConnection()) {
            connection.setAutoCommit(false);
            try {
                if (replaceAll) {
                    try (PreparedStatement clear = connection.prepareStatement(
                        "DELETE FROM admin_records WHERE NOT (collection = ANY (?))"
                    )) {
                        clear.setArray(1, connection.createArrayOf("text", keep.toArray()));
                        clear.executeUpdate();
                    }
                }
                try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO admin_records (collection, id, payload, updated_at)
                    VALUES (?, ?, CAST(? AS jsonb), NOW())
                    ON CONFLICT (collection, id) DO UPDATE SET payload = EXCLUDED.payload, updated_at = NOW()
                    """)) {
                    for (AdminRecordRow row : rows) {
                        statement.setString(1, row.collection());
                        statement.setString(2, row.id());
                        statement.setString(3, objectMapper.writeValueAsString(row.payload()));
                        statement.addBatch();
                    }
                    statement.executeBatch();
                }
                connection.commit();
            } catch (Exception exception) {
                connection.rollback();
                throw exception;
            }
        } catch (Exception exception) {
            System.err.println("[db] admin records save failed: " + exception.getMessage());
            throw new ApiException(503, "Could not save changes. Please try again.");
        }
    }

    void deleteAdminRecord(String collection, String id) {
        executeAdmin("DELETE FROM admin_records WHERE collection = ? AND id = ?", collection, id);
    }

    void deleteAdminUser(String id) {
        executeAdmin("DELETE FROM admin_sessions WHERE admin_id = ?", id);
        executeAdmin("DELETE FROM admin_users WHERE id = ?", id);
    }

    void deleteAdminSessionsFor(String adminId) {
        executeAdmin("DELETE FROM admin_sessions WHERE admin_id = ?", adminId);
    }

    private void executeAdmin(String sql, String... args) {
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) statement.setString(i + 1, args[i]);
            statement.executeUpdate();
        } catch (Exception exception) {
            System.err.println("[db] admin delete failed: " + exception.getMessage());
            throw new ApiException(503, "Could not save changes. Please try again.");
        }
    }

    void saveAdminFile(AdminFileRow file) {
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO admin_files (id, name, content_type, is_public, module, content) VALUES (?, ?, ?, ?, ?, ?)"
        )) {
            statement.setString(1, file.id());
            statement.setString(2, file.name());
            statement.setString(3, file.contentType());
            statement.setBoolean(4, file.isPublic());
            statement.setString(5, file.module());
            statement.setBytes(6, file.content());
            statement.executeUpdate();
        } catch (Exception exception) {
            System.err.println("[db] file save failed: " + exception.getMessage());
            throw new ApiException(503, "Could not save the file. Please try again.");
        }
    }

    @Nullable AdminFileRow findAdminFile(String id) {
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT id, name, content_type, is_public, module, content FROM admin_files WHERE id = ?"
        )) {
            statement.setString(1, id);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) return null;
                return new AdminFileRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getString(5), rs.getBytes(6));
            }
        } catch (Exception exception) {
            System.err.println("[db] file load failed: " + exception.getMessage());
            throw new ApiException(503, "Could not load the file. Please try again.");
        }
    }

    void deleteAdminFile(String id) {
        executeAdmin("DELETE FROM admin_files WHERE id = ?", id);
    }

    private Connection openConnection() throws Exception {
        Properties properties = new Properties();
        if (!username.isBlank()) properties.setProperty("user", username);
        if (!password.isBlank()) properties.setProperty("password", password);
        return DriverManager.getConnection(jdbcUrl, properties);
    }
}
