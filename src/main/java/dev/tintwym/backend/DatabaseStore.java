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
        if (!isEnabled() || initialized.getAndSet(true)) {
            return;
        }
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
            ready = true;
        } catch (Exception exception) {
            ready = false;
            System.err.println("[db] init failed, using memory fallback: " + exception.getMessage());
        }
    }

    public void saveBooking(BookingInquiry inquiry) {
        if (!ready) return;
        try (Connection connection = openConnection(); PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO bookings (id, payload, created_at) VALUES (?, CAST(? AS jsonb), ?::timestamptz) ON CONFLICT (id) DO NOTHING"
        )) {
            statement.setString(1, inquiry.id());
            statement.setString(2, objectMapper.writeValueAsString(inquiry));
            statement.setString(3, inquiry.createdAt());
            statement.executeUpdate();
        } catch (Exception exception) {
            System.err.println("[db] booking save failed: " + exception.getMessage());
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
            "SELECT payload::text FROM bookings ORDER BY created_at DESC LIMIT 100"
        ); ResultSet resultSet = statement.executeQuery()) {
            List<BookingInquiry> items = new java.util.ArrayList<>();
            while (resultSet.next()) {
                items.add(objectMapper.readValue(resultSet.getString(1), BookingInquiry.class));
            }
            return items;
        } catch (Exception exception) {
            System.err.println("[db] list bookings failed: " + exception.getMessage());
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
