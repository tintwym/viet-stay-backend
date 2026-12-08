package dev.tintwym.backend;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.springframework.stereotype.Service;

@Service
public class AccountService {
    private final DatabaseStore databaseStore;
    private final List<GuestUserRecord> users = new CopyOnWriteArrayList<>();
    private final Map<String, String> sessions = new ConcurrentHashMap<>();
    private final List<PointLedgerEntry> ledger = new CopyOnWriteArrayList<>();
    private final List<Redemption> redemptions = new CopyOnWriteArrayList<>();
    private final Map<String, List<SavedItem>> savedByUser = new ConcurrentHashMap<>();
    private final List<AdminUserRecord> adminUsers = new CopyOnWriteArrayList<>();
    private final Map<String, String> adminSessions = new ConcurrentHashMap<>();
    private final SecureRandom secureRandom = new SecureRandom();

    public AccountService(DatabaseStore databaseStore) {
        this.databaseStore = databaseStore;
    }

    public int pointsPerConfirmed() {
        try {
            return Math.max(0, Integer.parseInt(Env.get("POINTS_PER_CONFIRMED", "100").trim()));
        } catch (Exception exception) {
            return 100;
        }
    }

    public int pointsPerUsd() {
        try {
            return Math.max(1, Integer.parseInt(Env.get("POINTS_PER_USD", "10").trim()));
        } catch (Exception exception) {
            return 10;
        }
    }

    public GuestAuthResponse register(GuestRegisterRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (findUserByEmail(email) != null) {
            throw new ApiException(409, "Email already registered");
        }
        String salt = randomHex(16);
        String hash = hashPassword(request.password(), salt);
        String now = Instant.now().toString();
        GuestUserRecord user = new GuestUserRecord(
            "usr_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            request.name().trim(),
            email,
            trimToNull(request.phone()),
            hash,
            salt,
            true,
            now
        );
        users.add(0, user);
        if (databaseStore.isReady() && !databaseStore.saveUser(user)) {
            users.removeIf(item -> item.id().equals(user.id()));
            throw new ApiException(503, "Could not create account");
        }
        String token = createGuestSession(user.id());
        return new GuestAuthResponse(true, token, toProfile(user));
    }

    public GuestAuthResponse login(GuestLoginRequest request) {
        GuestUserRecord user = findUserByEmail(request.email().trim().toLowerCase(Locale.ROOT));
        if (user == null || !secureEquals(user.passwordHash(), hashPassword(request.password(), user.salt()))) {
            throw new ApiException(401, "Invalid email or password");
        }
        return new GuestAuthResponse(true, createGuestSession(user.id()), toProfile(user));
    }

    public void logout(String authorization) {
        String token = bearer(authorization);
        if (token.isBlank()) return;
        sessions.remove(token);
        databaseStore.deleteSession(token);
    }

    public GuestUserRecord requireGuest(String authorization) {
        String token = bearer(authorization);
        if (token.isBlank()) throw new ApiException(401, "Unauthorized");
        String userId = sessions.get(token);
        if (userId == null && databaseStore.isReady()) {
            userId = databaseStore.findSessionUserId(token);
            if (userId != null) sessions.put(token, userId);
        }
        if (userId == null) throw new ApiException(401, "Unauthorized");
        GuestUserRecord user = findUserById(userId);
        if (user == null) throw new ApiException(401, "Unauthorized");
        return user;
    }

    public GuestProfile profile(GuestUserRecord user) {
        return toProfile(user);
    }

    public List<PointLedgerEntry> ledgerFor(String userId) {
        if (databaseStore.isReady()) {
            List<PointLedgerEntry> items = databaseStore.listLedger(userId);
            if (!items.isEmpty() || databaseStore.sumLedger(userId) != 0) return items;
        }
        return ledger.stream()
            .filter(item -> item.userId().equals(userId))
            .sorted(Comparator.comparing(PointLedgerEntry::createdAt).reversed())
            .toList();
    }

    public int balance(String userId) {
        if (databaseStore.isReady()) {
            int sum = databaseStore.sumLedger(userId);
            // Prefer DB when ready even if zero
            if (databaseStore.findUserById(userId) != null || findUserById(userId) != null) {
                // merge memory-only entries when DB empty for that user
                int mem = ledger.stream().filter(item -> item.userId().equals(userId)).mapToInt(PointLedgerEntry::delta).sum();
                if (sum == 0 && mem != 0 && databaseStore.listLedger(userId).isEmpty()) return mem;
                return sum;
            }
        }
        return ledger.stream().filter(item -> item.userId().equals(userId)).mapToInt(PointLedgerEntry::delta).sum();
    }

    public synchronized void awardForConfirmedBooking(BookingInquiry booking) {
        if (booking.userId() == null || booking.userId().isBlank()) return;
        if (booking.pointsAwarded() != null && booking.pointsAwarded() > 0) return;
        if (databaseStore.isReady() && databaseStore.ledgerExistsForBooking(booking.id())) return;
        boolean already = ledger.stream().anyMatch(item -> booking.id().equals(item.bookingId()));
        if (already) return;
        int points = pointsPerConfirmed();
        if (points <= 0) return;
        addLedger(booking.userId(), points, "Confirmed stay/tour", booking.id());
    }

    public synchronized PointLedgerEntry adjustPoints(String userId, int delta, String reason) {
        if (findUserById(userId) == null) throw new ApiException(404, "Guest not found");
        if (delta == 0) throw new ApiException(400, "Delta must not be zero");
        if (delta < 0 && balance(userId) + delta < 0) throw new ApiException(400, "Insufficient points");
        return addLedger(userId, delta, reason == null || reason.isBlank() ? "Admin adjustment" : reason.trim(), null);
    }

    public synchronized Redemption requestRedeem(GuestUserRecord user, RedeemRequestBody body) {
        int points = body.points();
        if (balance(user.id()) < points) throw new ApiException(400, "Insufficient points");
        String now = Instant.now().toString();
        int discountUsd = Math.max(1, points / pointsPerUsd());
        Redemption redemption = new Redemption(
            "rdm_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            user.id(),
            points,
            discountUsd,
            "pending",
            body.note() == null || body.note().isBlank() ? null : body.note().trim(),
            null,
            now,
            now
        );
        // Hold points immediately
        addLedger(user.id(), -points, "Redeem hold " + redemption.id(), null);
        redemptions.add(0, redemption);
        if (databaseStore.isReady() && !databaseStore.saveRedemption(redemption)) {
            addLedger(user.id(), points, "Redeem hold rollback " + redemption.id(), null);
            redemptions.removeIf(item -> item.id().equals(redemption.id()));
            throw new ApiException(503, "Could not create redemption");
        }
        return redemption;
    }

    public synchronized Redemption updateRedemption(String id, String status, Integer discountUsd) {
        String next = status.trim().toLowerCase(Locale.ROOT);
        if (!Redemption.STATUSES.contains(next)) throw new ApiException(400, "Invalid redemption status");
        Redemption current = findRedemption(id);
        if (current == null) throw new ApiException(404, "Redemption not found");
        if ("approved".equals(current.status()) || "applied".equals(current.status()) || "rejected".equals(current.status())) {
            if (!current.status().equals(next)) {
                // allow pending -> approved/rejected; approved -> applied
                if (!("pending".equals(current.status()) && ("approved".equals(next) || "rejected".equals(next)))
                    && !("approved".equals(current.status()) && "applied".equals(next))) {
                    throw new ApiException(400, "Invalid redemption transition");
                }
            }
        }
        if ("rejected".equals(next) && "pending".equals(current.status())) {
            addLedger(current.userId(), current.points(), "Redeem rejected refund " + current.id(), null);
        }
        int discount = discountUsd != null ? discountUsd : (current.discountUsd() == null ? Math.max(1, current.points() / pointsPerUsd()) : current.discountUsd());
        Redemption updated = new Redemption(
            current.id(), current.userId(), current.points(), discount, next, current.note(),
            current.bookingId(), current.createdAt(), Instant.now().toString()
        );
        redemptions.replaceAll(item -> item.id().equals(id) ? updated : item);
        if (databaseStore.isReady() && !databaseStore.saveRedemption(updated)) {
            throw new ApiException(503, "Could not update redemption");
        }
        return updated;
    }

    public Redemption attachRedemptionToBooking(String redemptionId, String userId, String bookingId) {
        if (redemptionId == null || redemptionId.isBlank()) return null;
        Redemption redemption = findRedemption(redemptionId);
        if (redemption == null) throw new ApiException(400, "Unknown redemption");
        if (!redemption.userId().equals(userId)) throw new ApiException(403, "Redemption not yours");
        if (!"approved".equals(redemption.status()) && !"pending".equals(redemption.status())) {
            throw new ApiException(400, "Redemption not usable");
        }
        String status = "applied";
        if ("pending".equals(redemption.status())) {
            // auto-approve when guest attaches at booking
            status = "applied";
        }
        Redemption updated = new Redemption(
            redemption.id(), redemption.userId(), redemption.points(),
            redemption.discountUsd() == null ? Math.max(1, redemption.points() / pointsPerUsd()) : redemption.discountUsd(),
            status, redemption.note(), bookingId, redemption.createdAt(), Instant.now().toString()
        );
        redemptions.replaceAll(item -> item.id().equals(redemption.id()) ? updated : item);
        if (databaseStore.isReady()) databaseStore.saveRedemption(updated);
        return updated;
    }

    public List<Redemption> listRedemptions() {
        if (databaseStore.isReady()) {
            List<Redemption> items = databaseStore.listRedemptions();
            if (!items.isEmpty()) return items;
        }
        return redemptions.stream().sorted(Comparator.comparing(Redemption::createdAt).reversed()).toList();
    }

    public List<Redemption> listRedemptionsForUser(String userId) {
        if (databaseStore.isReady()) {
            List<Redemption> items = databaseStore.listRedemptionsForUser(userId);
            if (!items.isEmpty()) return items;
        }
        return redemptions.stream().filter(item -> item.userId().equals(userId))
            .sorted(Comparator.comparing(Redemption::createdAt).reversed()).toList();
    }

    public List<GuestProfile> listGuests() {
        List<GuestUserRecord> all = databaseStore.isReady() ? databaseStore.listUsers() : List.of();
        if (all.isEmpty()) all = users;
        Map<String, GuestUserRecord> merged = new java.util.LinkedHashMap<>();
        for (GuestUserRecord user : all) merged.put(user.id(), user);
        for (GuestUserRecord user : users) merged.putIfAbsent(user.id(), user);
        return merged.values().stream()
            .sorted(Comparator.comparing(GuestUserRecord::createdAt).reversed())
            .map(this::toProfile)
            .toList();
    }

    public List<SavedItem> getSaved(String userId) {
        if (databaseStore.isReady()) {
            List<SavedItem> items = databaseStore.listSavedItems(userId);
            if (!items.isEmpty() || !savedByUser.containsKey(userId)) return items;
        }
        return savedByUser.getOrDefault(userId, List.of());
    }

    public List<SavedItem> putSaved(String userId, List<SavedItem> items) {
        List<SavedItem> clean = items == null ? List.of() : items.stream()
            .filter(item -> item != null && item.kind() != null && item.slug() != null)
            .map(item -> new SavedItem(item.kind().trim().toLowerCase(Locale.ROOT), item.slug().trim()))
            .distinct()
            .limit(100)
            .toList();
        savedByUser.put(userId, clean);
        if (databaseStore.isReady()) databaseStore.saveSavedItems(userId, clean);
        return clean;
    }

    public GuestUserRecord findUserById(String id) {
        if (id == null) return null;
        if (databaseStore.isReady()) {
            GuestUserRecord user = databaseStore.findUserById(id);
            if (user != null) return user;
        }
        return users.stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
    }

    public GuestUserRecord findUserByEmail(String email) {
        if (databaseStore.isReady()) {
            GuestUserRecord user = databaseStore.findUserByEmail(email);
            if (user != null) return user;
        }
        return users.stream().filter(item -> item.email().equalsIgnoreCase(email)).findFirst().orElse(null);
    }

    public AdminLoginResponse adminLogin(String email, String password) {
        String envPassword = Env.get("ADMIN_PASSWORD", "").trim();
        // Bootstrap: shared env password (optional email)
        if (!envPassword.isBlank() && envPassword.equals(password)
            && (email == null || email.isBlank() || "admin@anviet.local".equalsIgnoreCase(email.trim()))) {
            String token = legacyAdminToken(envPassword);
            adminSessions.put(token, "env-admin");
            return new AdminLoginResponse(true, token, "owner", email == null || email.isBlank() ? "admin@anviet.local" : email.trim().toLowerCase(Locale.ROOT));
        }
        if (email == null || email.isBlank()) {
            throw new ApiException(401, "Invalid credentials");
        }
        AdminUserRecord admin = findAdminByEmail(email.trim().toLowerCase(Locale.ROOT));
        if (admin == null || !secureEquals(admin.passwordHash(), hashPassword(password, admin.salt()))) {
            throw new ApiException(401, "Invalid credentials");
        }
        String token = randomHex(32);
        adminSessions.put(token, admin.id());
        return new AdminLoginResponse(true, token, admin.role(), admin.email());
    }

    public void requireAdmin(String authorizationHeader) {
        String token = bearer(authorizationHeader);
        if (token.isBlank()) throw new ApiException(401, "Unauthorized");
        if (adminSessions.containsKey(token)) return;
        String envPassword = Env.get("ADMIN_PASSWORD", "").trim();
        if (!envPassword.isBlank()) {
            String legacy = legacyAdminToken(envPassword);
            if (secureEquals(legacy, token)) {
                adminSessions.put(token, "env-admin");
                return;
            }
        }
        throw new ApiException(401, "Unauthorized");
    }

    public AdminUserPublic createAdminUser(AdminUserCreateRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String role = request.role().trim().toLowerCase(Locale.ROOT);
        if (!List.of("owner", "ops", "viewer").contains(role)) {
            throw new ApiException(400, "Invalid role");
        }
        if (findAdminByEmail(email) != null) throw new ApiException(409, "Admin email exists");
        String salt = randomHex(16);
        AdminUserRecord user = new AdminUserRecord(
            "adm_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            email,
            hashPassword(request.password(), salt),
            salt,
            role,
            Instant.now().toString()
        );
        adminUsers.add(0, user);
        if (databaseStore.isReady() && !databaseStore.saveAdminUser(user)) {
            adminUsers.removeIf(item -> item.id().equals(user.id()));
            throw new ApiException(503, "Could not create admin user");
        }
        return new AdminUserPublic(user.id(), user.email(), user.role(), user.createdAt());
    }

    public List<AdminUserPublic> listAdminUsers() {
        List<AdminUserRecord> all = databaseStore.isReady() ? databaseStore.listAdminUsers() : List.of();
        if (all.isEmpty()) all = adminUsers;
        Map<String, AdminUserRecord> merged = new java.util.LinkedHashMap<>();
        for (AdminUserRecord user : all) merged.put(user.id(), user);
        for (AdminUserRecord user : adminUsers) merged.putIfAbsent(user.id(), user);
        return merged.values().stream()
            .map(user -> new AdminUserPublic(user.id(), user.email(), user.role(), user.createdAt()))
            .toList();
    }

    private AdminUserRecord findAdminByEmail(String email) {
        if (databaseStore.isReady()) {
            AdminUserRecord user = databaseStore.findAdminByEmail(email);
            if (user != null) return user;
        }
        return adminUsers.stream().filter(item -> item.email().equalsIgnoreCase(email)).findFirst().orElse(null);
    }

    private Redemption findRedemption(String id) {
        if (databaseStore.isReady()) {
            Redemption item = databaseStore.findRedemption(id);
            if (item != null) return item;
        }
        return redemptions.stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
    }

    private PointLedgerEntry addLedger(String userId, int delta, String reason, String bookingId) {
        PointLedgerEntry entry = new PointLedgerEntry(
            "pts_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            userId,
            delta,
            reason,
            bookingId,
            Instant.now().toString()
        );
        ledger.add(0, entry);
        if (databaseStore.isReady()) databaseStore.saveLedger(entry);
        return entry;
    }

    private GuestProfile toProfile(GuestUserRecord user) {
        return new GuestProfile(
            user.id(),
            user.name(),
            user.email(),
            user.phone(),
            user.emailVerified(),
            balance(user.id()),
            user.createdAt()
        );
    }

    private String createGuestSession(String userId) {
        String token = randomHex(32);
        sessions.put(token, userId);
        if (databaseStore.isReady()) databaseStore.saveSession(token, userId);
        return token;
    }

    private static String bearer(String authorization) {
        if (authorization != null && authorization.startsWith("Bearer ")) {
            return authorization.substring(7).trim();
        }
        return "";
    }

    private static String legacyAdminToken(String adminPassword) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(adminPassword.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal("tintwym-admin-session".getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not create admin token", exception);
        }
    }

    private String hashPassword(String password, String salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt.getBytes(StandardCharsets.UTF_8), 120_000, 256);
            byte[] hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return HexFormat.of().formatHex(hash);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not hash password", exception);
        }
    }

    private String randomHex(int bytes) {
        byte[] buffer = new byte[bytes];
        secureRandom.nextBytes(buffer);
        return HexFormat.of().formatHex(buffer);
    }

    private static boolean secureEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
