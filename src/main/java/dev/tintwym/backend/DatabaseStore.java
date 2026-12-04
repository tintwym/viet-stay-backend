package dev.tintwym.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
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
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS sessions (
                      token TEXT PRIMARY KEY,
                      user_id TEXT NOT NULL,
                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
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
            "SELECT payload::text FROM bookings ORDER BY created_at DESC LIMIT 300"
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
                + "AND payload->>'selection' LIKE 'homestay:%' AND payload->>'checkOut' >= ?"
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

    public int countBookings() {
        return count("SELECT COUNT(*) FROM bookings");
    }

    public int countTripPlans() {
        return count("SELECT COUNT(*) FROM trip_plans");
    }

    public boolean saveUser(GuestUserRecord user) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO users (id, payload, email, created_at) VALUES (?, CAST(? AS jsonb), ?, ?::timestamptz) ON CONFLICT (id) DO UPDATE SET payload = CAST(? AS jsonb), email = EXCLUDED.email"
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
            System.err.println("[db] user save failed: " + exception.getMessage());
            return false;
        }
    }

    public GuestUserRecord findUserByEmail(String email) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM users WHERE email = ?"
        )) {
            statement.setString(1, email.toLowerCase());
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? objectMapper.readValue(resultSet.getString(1), GuestUserRecord.class) : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] find user email failed: " + exception.getMessage());
            return null;
        }
    }

    public GuestUserRecord findUserById(String id) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM users WHERE id = ?"
        )) {
            statement.setString(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? objectMapper.readValue(resultSet.getString(1), GuestUserRecord.class) : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] find user id failed: " + exception.getMessage());
            return null;
        }
    }

    public List<GuestUserRecord> listUsers() {
        if (!ready) return List.of();
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT payload::text FROM users ORDER BY created_at DESC LIMIT 500"
        ); ResultSet resultSet = statement.executeQuery()) {
            List<GuestUserRecord> items = new java.util.ArrayList<>();
            while (resultSet.next()) {
                items.add(objectMapper.readValue(resultSet.getString(1), GuestUserRecord.class));
            }
            return items;
        } catch (Exception exception) {
            System.err.println("[db] list users failed: " + exception.getMessage());
            return List.of();
        }
    }

    public boolean saveSession(String token, String userId) {
        if (!ready) return false;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO sessions (token, user_id) VALUES (?, ?) ON CONFLICT (token) DO UPDATE SET user_id = EXCLUDED.user_id"
        )) {
            statement.setString(1, token);
            statement.setString(2, userId);
            statement.executeUpdate();
            return true;
        } catch (Exception exception) {
            System.err.println("[db] session save failed: " + exception.getMessage());
            return false;
        }
    }

    public String findSessionUserId(String token) {
        if (!ready) return null;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "SELECT user_id FROM sessions WHERE token = ?"
        )) {
            statement.setString(1, token);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getString(1) : null;
            }
        } catch (Exception exception) {
            System.err.println("[db] session find failed: " + exception.getMessage());
            return null;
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

    private Connection openConnection() throws Exception {
        Properties properties = new Properties();
        if (!username.isBlank()) properties.setProperty("user", username);
        if (!password.isBlank()) properties.setProperty("password", password);
        return DriverManager.getConnection(jdbcUrl, properties);
    }
}
