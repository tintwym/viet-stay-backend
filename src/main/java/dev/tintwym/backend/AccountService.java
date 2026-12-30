package dev.tintwym.backend;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

@Service
public class AccountService {
    private static final long GUEST_SESSION_DAYS = 30;
    private static final long ADMIN_SESSION_DAYS = 14;

    private final DatabaseStore databaseStore;
    private final InquiryNotifier inquiryNotifier;
    private final Map<String, EmailVerifyEntry> emailVerifyTokens = new ConcurrentHashMap<>();
    private final List<GuestUserRecord> users = new CopyOnWriteArrayList<>();
    private final Map<String, SessionEntry> sessions = new ConcurrentHashMap<>();
    private final List<PointLedgerEntry> ledger = new CopyOnWriteArrayList<>();
    private final List<Redemption> redemptions = new CopyOnWriteArrayList<>();
    private final Map<String, List<SavedItem>> savedByUser = new ConcurrentHashMap<>();
    private final List<AdminUserRecord> adminUsers = new CopyOnWriteArrayList<>();
    private final Map<String, SessionEntry> adminSessions = new ConcurrentHashMap<>();
    private final List<GuestTraveler> travelers = new CopyOnWriteArrayList<>();
    private final List<PromoCode> promoCodes = new CopyOnWriteArrayList<>();
    private final List<GuestPromoClaim> promoClaims = new CopyOnWriteArrayList<>();
    private final Map<String, SavedShareRecord> savedShares = new ConcurrentHashMap<>();
    private final List<PriceAlert> priceAlerts = new CopyOnWriteArrayList<>();
    private final Map<String, GuestPreferences> preferencesByUser = new ConcurrentHashMap<>();
    private final List<BrowseEvent> browseEvents = new CopyOnWriteArrayList<>();
    private final SecureRandom secureRandom = new SecureRandom();

    @org.springframework.beans.factory.annotation.Autowired
    private AdminStore adminStore;

    private static final int MAX_PREFERENCE_ITEMS = 20;
    private static final int MAX_PREFERENCE_ITEM_LENGTH = 40;
    static final int MAX_BROWSE_EVENTS_PER_USER = 500;
    private static final java.time.Duration BROWSE_DEDUPE_WINDOW = java.time.Duration.ofHours(1);
    private static final int MAX_TRAVELERS_PER_USER = 20;
    private static final int MAX_PRICE_ALERTS_PER_USER = 100;
    private static final int ADMIN_PRICE_ALERT_LIMIT = 200;
    private static final java.util.regex.Pattern PROMO_CODE_PATTERN = java.util.regex.Pattern.compile("^[A-Z0-9][A-Z0-9_-]{2,31}$");

    public AccountService(DatabaseStore databaseStore, InquiryNotifier inquiryNotifier) {
        this.databaseStore = databaseStore;
        this.inquiryNotifier = inquiryNotifier;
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
        assertPasswordPolicy(request.password());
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
            false,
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
        if (guestBlocked(user.id())) {
            throw new ApiException(403, "This account is not active. Please contact support.");
        }
        return new GuestAuthResponse(true, createGuestSession(user.id()), toProfile(user));
    }

    /** Always succeeds outwardly so callers cannot probe which emails are registered. */
    public void requestPasswordReset(String rawEmail) {
        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        if (email.isBlank()) return;
        GuestUserRecord user = findUserByEmail(email);
        if (user == null) return;
        String token = "pr_" + randomHex(24);
        Instant expires = Instant.now().plus(2, ChronoUnit.HOURS);
        emailVerifyTokens.put(token, new EmailVerifyEntry(user.id(), expires));
        if (databaseStore.isReady()) {
            databaseStore.saveEmailVerifyToken(token, user.id(), expires.toString());
        }
        String link = guestSiteUrl() + "/reset-password?token=" + token;
        try {
            inquiryNotifier.sendGuestMail(
                user.email(),
                "Reset your password — An Việt",
                """
                    Hi %s,

                    Reset your An Việt password with this link:

                    %s

                    This link expires in 2 hours. If you did not ask for a reset, you can ignore this email.

                    — An Việt team
                    """.formatted(user.name(), link)
            );
        } catch (ApiException exception) {
            // Keep response opaque; ops must configure RESEND for delivery.
            System.err.println("[auth] password reset email skipped: " + exception.getMessage());
        }
    }

    public void resetPassword(String rawToken, String newPassword) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new ApiException(400, "Invalid or expired token");
        }
        if (newPassword == null
            || !newPassword.matches("^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9\\s]).{8,128}$")) {
            throw new ApiException(
                400,
                "Password must include upper, lower, number, and symbol (8+ characters)"
            );
        }
        assertPasswordPolicy(newPassword);
        String token = rawToken.trim();
        if (!token.startsWith("pr_")) {
            throw new ApiException(400, "Invalid or expired token");
        }
        String userId = resolveEmailVerifyUserId(token);
        if (userId == null) {
            throw new ApiException(400, "Invalid or expired token");
        }
        GuestUserRecord user = findUserById(userId);
        if (user == null) {
            throw new ApiException(404, "User not found");
        }
        String salt = randomHex(16);
        GuestUserRecord updated = new GuestUserRecord(
            user.id(),
            user.name(),
            user.email(),
            user.phone(),
            hashPassword(newPassword, salt),
            salt,
            user.emailVerified(),
            user.createdAt()
        );
        replaceUser(updated);
        revokeGuestSessionsForUser(user.id());
    }

    boolean guestBlocked(String userId) {
        Map<String, Object> ext = adminStore.get("customers", userId);
        return List.of("inactive", "suspended").contains(AdminStore.str(ext, "status"))
            || AdminStore.bool(ext, "accessLocked", false);
    }

    private void assertPasswordPolicy(String password) {
        int min = (int) AdminStore.num(adminStore.settings(), "passwordMinLength", 8);
        if (min > 8 && (password == null || password.length() < Math.min(min, 64))) {
            throw new ApiException(400, "Password must be at least " + Math.min(min, 64) + " characters");
        }
    }

    private void assertPromoEligible(PromoCode promo, String userId) {
        Map<String, Object> ext = adminStore.get("promos", promo.id());
        if (ext.isEmpty()) return;
        String status = AdminStore.str(ext, "status", "active");
        if (!"active".equals(status)) throw new ApiException(400, "Invalid promo code");
        String start = AdminStore.str(ext, "startDate");
        // Same calendar day the public site uses to show promotions.
        if (!start.isEmpty() && java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toString().compareTo(start) < 0) {
            throw new ApiException(400, "This promo code is not active yet");
        }
        String group = AdminStore.str(ext, "eligibility", "all");
        if ("all".equals(group)) return;
        String tier = AdminStore.str(adminStore.get("customers", userId), "group", "standard");
        boolean ok = group.equals(tier) || group.equals("loyalty_" + loyalty(userId).tier());
        if (!ok) throw new ApiException(400, "This promo code is not available for your account");
    }

    /** Guest-facing claim that also carries the percentage of percent-off promos. */
    Map<String, Object> promoClaimView(GuestPromoClaim claim) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("id", claim.id());
        out.put("userId", claim.userId());
        out.put("promoId", claim.promoId());
        out.put("code", claim.code());
        out.put("discountUsd", claim.discountUsd());
        out.put("claimedAt", claim.claimedAt());
        Map<String, Object> ext = adminStore.get("promos", claim.promoId());
        if ("percent".equals(AdminStore.str(ext, "type"))) out.put("percent", AdminStore.num(ext, "percent", 0));
        return out;
    }

    PromoCode usablePromo(String code) {
        return requireUsablePromo(code);
    }

    void checkPromoEligible(PromoCode promo, String userId) {
        assertPromoEligible(promo, userId);
    }

    /** Admin-created accounts get a random password; the customer sets one through the reset link. */
    GuestProfile adminCreateGuest(String name, String email, String phone) {
        String normalized = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (name == null || name.isBlank() || name.length() > 120) throw new ApiException(400, "Enter a name");
        if (!normalized.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw new ApiException(400, "Enter a valid email");
        if (findUserByEmail(normalized) != null) throw new ApiException(409, "Email already registered");
        String salt = randomHex(16);
        GuestUserRecord user = new GuestUserRecord(
            "usr_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            name.trim(), normalized, trimToNull(phone), hashPassword(randomHex(24), salt), salt, false,
            Instant.now().toString()
        );
        if (databaseStore.isReady() && !databaseStore.saveUser(user)) throw new ApiException(503, "Could not create account");
        users.add(0, user);
        return toProfile(user);
    }

    GuestProfile adminUpdateGuest(String id, String name, String email, String phone, Boolean verified) {
        GuestUserRecord user = findUserById(id);
        if (user == null) throw new ApiException(404, "Customer not found");
        String nextName = trimToNull(name) == null ? user.name() : name.trim();
        if (nextName.length() > 120) throw new ApiException(400, "Name is too long");
        String nextEmail = trimToNull(email) == null ? user.email() : email.trim().toLowerCase(Locale.ROOT);
        if (!nextEmail.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw new ApiException(400, "Enter a valid email");
        GuestUserRecord other = findUserByEmail(nextEmail);
        if (other != null && !other.id().equals(id)) throw new ApiException(409, "Email already registered");
        GuestUserRecord updated = new GuestUserRecord(
            id, nextName, nextEmail, phone == null ? user.phone() : trimToNull(phone),
            user.passwordHash(), user.salt(), verified == null ? user.emailVerified() : verified, user.createdAt()
        );
        if (databaseStore.isReady() && !databaseStore.saveUser(updated)) throw new ApiException(503, "Could not update customer");
        users.replaceAll(item -> item.id().equals(id) ? updated : item);
        return toProfile(updated);
    }

    void adminSignOutGuest(String id) {
        revokeGuestSessionsForUser(id);
    }

    AdminUserPublic adminUpdateAdmin(AdminContext actor, String id, String role, String password) {
        AdminUserRecord admin = findAdminById(id);
        if (admin == null) throw new ApiException(404, "Admin not found");
        String nextRole = trimToNull(role) == null ? admin.role() : role.trim().toLowerCase(Locale.ROOT);
        if (!AdminAccess.ROLES.contains(nextRole)) throw new ApiException(400, "Invalid role");
        if (id.equals(actor.adminId()) && !nextRole.equals(admin.role())) {
            throw new ApiException(400, "You cannot change your own role");
        }
        String salt = admin.salt();
        String hash = admin.passwordHash();
        boolean newPassword = password != null && !password.isEmpty();
        if (newPassword || (!"owner".equals(nextRole) && !nextRole.equals(admin.role()))) {
            assertNotBootstrapAdmin(admin);
        }
        if (newPassword) {
            if (password.length() < 8 || password.length() > 128) throw new ApiException(400, "Password must be 8-128 characters");
            assertPasswordPolicy(password);
            salt = randomHex(16);
            hash = hashPassword(password, salt);
        }
        AdminUserRecord updated = new AdminUserRecord(id, admin.email(), hash, salt, nextRole, admin.createdAt());
        if (databaseStore.isReady() && !databaseStore.saveAdminUser(updated)) throw new ApiException(503, "Could not update admin");
        adminUsers.removeIf(item -> item.id().equals(id));
        adminUsers.add(updated);
        if (newPassword && !id.equals(actor.adminId())) {
            adminSessions.entrySet().removeIf(entry -> id.equals(entry.getValue().subjectId()));
            if (databaseStore.isReady()) databaseStore.deleteAdminSessionsFor(id);
        }
        return new AdminUserPublic(id, updated.email(), nextRole, updated.createdAt());
    }

    void adminDeleteAdmin(AdminContext actor, String id) {
        if (id.equals(actor.adminId())) throw new ApiException(400, "You cannot remove your own account");
        AdminUserRecord admin = findAdminById(id);
        if (admin == null) throw new ApiException(404, "Admin not found");
        assertNotBootstrapAdmin(admin);
        if (databaseStore.isReady()) databaseStore.deleteAdminUser(id);
        adminUsers.removeIf(item -> item.id().equals(id));
        adminSessions.entrySet().removeIf(entry -> id.equals(entry.getValue().subjectId()));
    }

    /** adminLogin accepts ADMIN_PASSWORD for this account, so changing it here would not revoke access. */
    private static void assertNotBootstrapAdmin(AdminUserRecord admin) {
        if ("admin@anviet.local".equalsIgnoreCase(admin.email()) && !Env.get("ADMIN_PASSWORD", "").isBlank()) {
            throw new ApiException(400,
                "This account is controlled by the ADMIN_PASSWORD setting on the server. Change or remove ADMIN_PASSWORD there.");
        }
    }

    void adminLogout(String authorization) {
        String token = bearer(authorization);
        if (token.isBlank()) return;
        adminSessions.remove(token);
        databaseStore.deleteAdminSession(token);
    }

    private void revokeGuestSessionsForUser(String userId) {
        sessions.entrySet().removeIf(entry -> userId.equals(entry.getValue().subjectId()));
        if (databaseStore.isReady()) {
            databaseStore.deleteSessionsForUser(userId);
        }
    }

    public void logout(String authorization, @Nullable String cookieToken) {
        String token = resolvePresentedToken(authorization, cookieToken);
        if (token.isBlank()) return;
        sessions.remove(token);
        databaseStore.deleteSession(token);
    }

    /** @deprecated Prefer {@link #logout(String, String)} with cookie support. */
    public void logout(String authorization) {
        logout(authorization, null);
    }

    public GuestUserRecord requireGuest(String authorization, @Nullable String cookieToken) {
        String token = resolvePresentedToken(authorization, cookieToken);
        if (token.isBlank()) throw new ApiException(401, "Unauthorized");
        String userId = resolveGuestSessionUserId(token);
        if (userId == null) throw new ApiException(401, "Unauthorized");
        GuestUserRecord user = findUserById(userId);
        if (user == null) throw new ApiException(401, "Unauthorized");
        if (guestBlocked(user.id())) throw new ApiException(401, "Unauthorized");
        return user;
    }

    /** Bearer-only overload for call sites that already resolved the token channel. */
    public GuestUserRecord requireGuest(String authorization) {
        return requireGuest(authorization, null);
    }

    private static String resolvePresentedToken(String authorization, @Nullable String cookieToken) {
        String token = bearer(authorization);
        if (!token.isBlank()) return token;
        return cookieToken == null ? "" : cookieToken.trim();
    }

    public GuestProfile profile(GuestUserRecord user) {
        return toProfile(user);
    }

    public void requestEmailVerification(GuestUserRecord user) {
        if (user.emailVerified()) {
            throw new ApiException(400, "Email already verified");
        }
        String token = "ev_" + randomHex(24);
        Instant expires = Instant.now().plus(2, ChronoUnit.DAYS);
        emailVerifyTokens.put(token, new EmailVerifyEntry(user.id(), expires));
        if (databaseStore.isReady()) {
            databaseStore.saveEmailVerifyToken(token, user.id(), expires.toString());
        }
        String site = guestSiteUrl();
        String link = site + "/account?verify=" + token;
        inquiryNotifier.sendGuestMail(
            user.email(),
            "Verify your email — An Việt",
            """
                Hi %s,

                Confirm your email for An Việt:

                %s

                This link expires in 48 hours. If you did not create an account, you can ignore this email.

                — An Việt team
                """.formatted(user.name(), link)
        );
    }

    public VerifyEmailConfirmResponse confirmEmailVerification(String token) {
        if (token == null || token.isBlank()) {
            throw new ApiException(400, "Invalid token");
        }
        String userId = resolveEmailVerifyUserId(token.trim());
        if (userId == null) {
            throw new ApiException(400, "Invalid or expired token");
        }
        GuestUserRecord user = findUserById(userId);
        if (user == null) {
            throw new ApiException(404, "User not found");
        }
        if (user.emailVerified()) {
            return new VerifyEmailConfirmResponse(true, true);
        }
        GuestUserRecord verified = new GuestUserRecord(
            user.id(),
            user.name(),
            user.email(),
            user.phone(),
            user.passwordHash(),
            user.salt(),
            true,
            user.createdAt()
        );
        replaceUser(verified);
        return new VerifyEmailConfirmResponse(true, true);
    }

    private String resolveEmailVerifyUserId(String token) {
        EmailVerifyEntry cached = emailVerifyTokens.get(token);
        if (cached != null) {
            if (cached.isExpired()) {
                emailVerifyTokens.remove(token);
                return null;
            }
            emailVerifyTokens.remove(token);
            return cached.userId();
        }
        return databaseStore.isReady() ? databaseStore.consumeEmailVerifyToken(token) : null;
    }

    private void replaceUser(GuestUserRecord user) {
        users.replaceAll(item -> item.id().equals(user.id()) ? user : item);
        if (databaseStore.isReady()) databaseStore.saveUser(user);
    }

    private static String guestSiteUrl() {
        String raw = Env.get("GUEST_SITE_URL", Env.get("NEXT_PUBLIC_SITE_URL", "http://localhost:3847")).trim();
        if (raw.isBlank()) return "http://localhost:3847";
        return raw.replaceAll("/$", "");
    }

    private record EmailVerifyEntry(String userId, Instant expiresAt) {
        boolean isExpired() {
            return Instant.now().isAfter(expiresAt);
        }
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

    /** Snapshots the wishlist behind a new token; any previous token for the user stops resolving. */
    public synchronized ShareLinkResponse shareSaved(GuestUserRecord user) {
        List<SavedItem> items = getSaved(user.id());
        if (items.isEmpty()) throw new ApiException(400, "Nothing saved to share");
        String token = "svs_" + randomHex(24);
        SavedShareRecord share = new SavedShareRecord(
            token,
            user.id(),
            List.copyOf(items),
            firstName(user.name()),
            Instant.now().toString()
        );
        List<String> previous = savedShares.values().stream()
            .filter(item -> item.userId().equals(user.id()))
            .map(SavedShareRecord::token)
            .toList();
        savedShares.put(token, share);
        if (databaseStore.isReady() && !databaseStore.replaceSavedShare(share)) {
            savedShares.remove(token);
            throw new ApiException(503, "Could not create share link");
        }
        previous.forEach(savedShares::remove);
        return new ShareLinkResponse(token, "/share/saved/" + token);
    }

    public PublicSavedShare publicSavedShare(String token) {
        String key = token == null ? "" : token.trim();
        if (key.isEmpty()) throw new ApiException(404, "Shared list not found");
        SavedShareRecord share = databaseStore.isReady() ? databaseStore.findSavedShare(key) : savedShares.get(key);
        if (share == null) throw new ApiException(404, "Shared list not found");
        return new PublicSavedShare(
            share.ownerFirstName(),
            share.items() == null ? List.of() : share.items(),
            share.createdAt()
        );
    }

    public List<GuestTraveler> listTravelers(String userId) {
        if (databaseStore.isReady()) return databaseStore.listGuestTravelers(userId);
        return travelers.stream()
            .filter(item -> item.userId().equals(userId))
            .sorted(Comparator.comparing(GuestTraveler::createdAt))
            .toList();
    }

    public synchronized GuestTraveler addTraveler(String userId, GuestTravelerRequest request) {
        if (listTravelers(userId).size() >= MAX_TRAVELERS_PER_USER) {
            throw new ApiException(400, "You can save up to " + MAX_TRAVELERS_PER_USER + " travelers");
        }
        GuestTraveler traveler = new GuestTraveler(
            "trv_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            userId,
            request.name().trim(),
            request.email().trim().toLowerCase(Locale.ROOT),
            trimToNull(request.phone()),
            Instant.now().toString()
        );
        travelers.add(traveler);
        if (databaseStore.isReady() && !databaseStore.saveGuestTraveler(traveler)) {
            travelers.removeIf(item -> item.id().equals(traveler.id()));
            throw new ApiException(503, "Could not save traveler");
        }
        return traveler;
    }

    public synchronized GuestTraveler updateTraveler(String userId, String id, GuestTravelerRequest request) {
        GuestTraveler current = requireTraveler(userId, id);
        GuestTraveler updated = new GuestTraveler(
            current.id(),
            current.userId(),
            request.name().trim(),
            request.email().trim().toLowerCase(Locale.ROOT),
            trimToNull(request.phone()),
            current.createdAt()
        );
        if (databaseStore.isReady() && !databaseStore.saveGuestTraveler(updated)) {
            throw new ApiException(503, "Could not update traveler");
        }
        travelers.removeIf(item -> item.id().equals(id));
        travelers.add(updated);
        return updated;
    }

    public synchronized void deleteTraveler(String userId, String id) {
        requireTraveler(userId, id);
        if (databaseStore.isReady() && !databaseStore.deleteGuestTraveler(id, userId)) {
            throw new ApiException(503, "Could not delete traveler");
        }
        travelers.removeIf(item -> item.id().equals(id) && item.userId().equals(userId));
    }

    private GuestTraveler requireTraveler(String userId, String id) {
        return listTravelers(userId).stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElseThrow(() -> new ApiException(404, "Traveler not found"));
    }

    public List<PromoCode> listPromoCodes() {
        if (databaseStore.isReady()) return databaseStore.listPromoCodes();
        return promoCodes.stream().sorted(Comparator.comparing(PromoCode::createdAt).reversed()).toList();
    }

    public synchronized PromoCode createPromoCode(PromoCodeCreateRequest request) {
        String code = normalizePromoCode(request.code());
        if (!PROMO_CODE_PATTERN.matcher(code).matches()) {
            throw new ApiException(400, "Promo code must be 3-32 letters, digits, '-' or '_'");
        }
        if (findPromoByCode(code) != null) throw new ApiException(409, "Promo code already exists");
        PromoCode promo = new PromoCode(
            "prm_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            code,
            request.discountUsd(),
            request.maxRedemptions(),
            0,
            request.active() == null || request.active(),
            parseExpiresAt(request.expiresAt()),
            trimToNull(request.note()),
            Instant.now().toString()
        );
        promoCodes.add(0, promo);
        if (databaseStore.isReady() && !databaseStore.savePromoCode(promo)) {
            promoCodes.removeIf(item -> item.id().equals(promo.id()));
            throw new ApiException(503, "Could not create promo code");
        }
        return promo;
    }

    public synchronized PromoCode updatePromoCode(String id, PromoCodeUpdateRequest request) {
        PromoCode current = findPromoById(id);
        if (current == null) throw new ApiException(404, "Promo code not found");
        int maxRedemptions = request.maxRedemptions() != null ? request.maxRedemptions() : current.maxRedemptions();
        if (maxRedemptions < current.usedCount()) {
            throw new ApiException(400, "maxRedemptions cannot be below usedCount (" + current.usedCount() + ")");
        }
        String expiresAt = request.expiresAt() == null ? current.expiresAt() : parseExpiresAt(request.expiresAt());
        String note = request.note() == null ? current.note() : trimToNull(request.note());
        PromoCode updated = new PromoCode(
            current.id(),
            current.code(),
            request.discountUsd() != null ? request.discountUsd() : current.discountUsd(),
            maxRedemptions,
            current.usedCount(),
            request.active() != null ? request.active() : current.active(),
            expiresAt,
            note,
            current.createdAt()
        );
        savePromo(updated, "Could not update promo code");
        return updated;
    }

    public synchronized void deletePromoCode(String id) {
        if (findPromoById(id) == null) throw new ApiException(404, "Promo code not found");
        if (databaseStore.isReady() && !databaseStore.deletePromoCode(id)) {
            throw new ApiException(503, "Could not delete promo code");
        }
        promoCodes.removeIf(item -> item.id().equals(id));
    }

    public List<GuestPromoClaim> listPromoClaims(String userId) {
        if (databaseStore.isReady()) return databaseStore.listPromoClaims(userId);
        return promoClaims.stream()
            .filter(item -> item.userId().equals(userId))
            .sorted(Comparator.comparing(GuestPromoClaim::claimedAt).reversed())
            .toList();
    }

    public synchronized GuestPromoClaim claimPromo(String userId, String rawCode) {
        PromoCode promo = requireUsablePromo(rawCode);
        if (findClaim(userId, promo.id()) != null) throw new ApiException(409, "Promo code already claimed");
        assertPromoEligible(promo, userId);
        if (promo.usedCount() >= promo.maxRedemptions()) throw new ApiException(400, "Promo code is fully redeemed");
        PromoCode incremented = new PromoCode(
            promo.id(), promo.code(), promo.discountUsd(), promo.maxRedemptions(), promo.usedCount() + 1,
            promo.active(), promo.expiresAt(), promo.note(), promo.createdAt()
        );
        GuestPromoClaim claim = new GuestPromoClaim(
            "pcl_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            userId,
            promo.id(),
            promo.code(),
            promo.discountUsd(),
            Instant.now().toString()
        );
        savePromo(incremented, "Could not claim promo code");
        promoClaims.add(0, claim);
        if (databaseStore.isReady() && !databaseStore.savePromoClaim(claim)) {
            promoClaims.removeIf(item -> item.id().equals(claim.id()));
            savePromo(promo, "Could not claim promo code");
            throw new ApiException(503, "Could not claim promo code");
        }
        return claim;
    }

    /** Reuses the guest's existing claim for the code, or claims it now. The promo must still be active and unexpired. */
    public synchronized GuestPromoClaim promoClaimForBooking(String userId, String rawCode) {
        PromoCode promo = requireUsablePromo(rawCode);
        assertPromoEligible(promo, userId);
        GuestPromoClaim existing = findClaim(userId, promo.id());
        return existing != null ? existing : claimPromo(userId, rawCode);
    }

    /** Counts a coupon applied by staff. Linked customers reuse their claim; walk-ins consume one redemption. */
    synchronized String redeemPromoForAdminBooking(@Nullable String userId, String rawCode) {
        if (userId != null) return promoClaimForBooking(userId, rawCode).code();
        PromoCode promo = requireUsablePromo(rawCode);
        if (!"all".equals(AdminStore.str(adminStore.get("promos", promo.id()), "eligibility", "all"))) {
            throw new ApiException(400, "Enter the email of an eligible customer");
        }
        assertPromoEligible(promo, "");
        if (promo.usedCount() >= promo.maxRedemptions()) throw new ApiException(400, "Promo code is fully redeemed");
        savePromo(new PromoCode(
            promo.id(), promo.code(), promo.discountUsd(), promo.maxRedemptions(), promo.usedCount() + 1,
            promo.active(), promo.expiresAt(), promo.note(), promo.createdAt()
        ), "Could not redeem promo code");
        return promo.code();
    }

    private PromoCode requireUsablePromo(String rawCode) {
        String code = normalizePromoCode(rawCode);
        PromoCode promo = code.isEmpty() ? null : findPromoByCode(code);
        if (promo == null || !promo.active()) throw new ApiException(400, "Invalid promo code");
        if (promo.expiresAt() != null && Instant.now().isAfter(Instant.parse(promo.expiresAt()))) {
            throw new ApiException(400, "Promo code has expired");
        }
        return promo;
    }

    private GuestPromoClaim findClaim(String userId, String promoId) {
        return listPromoClaims(userId).stream()
            .filter(item -> promoId.equals(item.promoId()))
            .findFirst()
            .orElse(null);
    }

    private PromoCode findPromoById(String id) {
        if (databaseStore.isReady()) return databaseStore.findPromoCode(id);
        return promoCodes.stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
    }

    private PromoCode findPromoByCode(String code) {
        if (databaseStore.isReady()) return databaseStore.findPromoCodeByCode(code);
        return promoCodes.stream().filter(item -> item.code().equals(code)).findFirst().orElse(null);
    }

    private void savePromo(PromoCode promo, String failureMessage) {
        if (databaseStore.isReady() && !databaseStore.savePromoCode(promo)) {
            throw new ApiException(503, failureMessage);
        }
        promoCodes.removeIf(item -> item.id().equals(promo.id()));
        promoCodes.add(0, promo);
    }

    private static String normalizePromoCode(String raw) {
        return raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
    }

    private static String parseExpiresAt(String raw) {
        String value = trimToNull(raw);
        if (value == null) return null;
        try {
            return Instant.parse(value).toString();
        } catch (Exception ignored) {
            // fall through to other ISO shapes
        }
        try {
            return java.time.OffsetDateTime.parse(value).toInstant().toString();
        } catch (Exception ignored) {
            // fall through to date-only
        }
        try {
            return java.time.LocalDate.parse(value)
                .plusDays(1)
                .atStartOfDay(java.time.ZoneOffset.UTC)
                .toInstant()
                .minusSeconds(1)
                .toString();
        } catch (Exception ignored) {
            throw new ApiException(400, "expiresAt must be an ISO date or timestamp");
        }
    }

    public List<PriceAlert> listPriceAlerts(String userId) {
        if (databaseStore.isReady()) return databaseStore.listPriceAlerts(userId);
        return priceAlerts.stream()
            .filter(item -> item.userId().equals(userId))
            .sorted(Comparator.comparing(PriceAlert::createdAt).reversed())
            .toList();
    }

    public List<PriceAlert> listAllPriceAlerts() {
        if (databaseStore.isReady()) return databaseStore.listAllPriceAlerts(ADMIN_PRICE_ALERT_LIMIT);
        return priceAlerts.stream()
            .sorted(Comparator.comparing(PriceAlert::createdAt).reversed())
            .limit(ADMIN_PRICE_ALERT_LIMIT)
            .toList();
    }

    /** Idempotent per (kind, slug): an existing alert is reactivated and its email refreshed. */
    public synchronized PriceAlert addPriceAlert(GuestUserRecord user, PriceAlertRequest request) {
        String kind = request.kind().trim().toLowerCase(Locale.ROOT);
        if (!PriceAlert.KINDS.contains(kind)) throw new ApiException(400, "Invalid alert kind");
        String slug = request.slug().trim();
        String requestedEmail = trimToNull(request.email());
        String email = requestedEmail == null ? user.email() : requestedEmail.toLowerCase(Locale.ROOT);
        List<PriceAlert> mine = listPriceAlerts(user.id());
        PriceAlert existing = mine.stream()
            .filter(item -> kind.equals(item.kind()) && slug.equals(item.slug()))
            .findFirst()
            .orElse(null);
        if (existing != null) {
            if (existing.active() && email.equals(existing.email())) return existing;
            PriceAlert refreshed = new PriceAlert(
                existing.id(), existing.userId(), kind, slug, email, existing.createdAt(), true
            );
            if (databaseStore.isReady() && !databaseStore.savePriceAlert(refreshed)) {
                throw new ApiException(503, "Could not update price alert");
            }
            priceAlerts.removeIf(item -> item.id().equals(existing.id()));
            priceAlerts.add(0, refreshed);
            return refreshed;
        }
        if (mine.size() >= MAX_PRICE_ALERTS_PER_USER) {
            throw new ApiException(400, "You can keep up to " + MAX_PRICE_ALERTS_PER_USER + " price alerts");
        }
        PriceAlert alert = new PriceAlert(
            "pal_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            user.id(),
            kind,
            slug,
            email,
            Instant.now().toString(),
            true
        );
        priceAlerts.add(0, alert);
        if (databaseStore.isReady() && !databaseStore.savePriceAlert(alert)) {
            priceAlerts.removeIf(item -> item.id().equals(alert.id()));
            throw new ApiException(503, "Could not create price alert");
        }
        return alert;
    }

    public synchronized void deletePriceAlert(String userId, String id) {
        boolean owned = listPriceAlerts(userId).stream().anyMatch(item -> item.id().equals(id));
        if (!owned) throw new ApiException(404, "Price alert not found");
        if (databaseStore.isReady() && !databaseStore.deletePriceAlert(id, userId)) {
            throw new ApiException(503, "Could not delete price alert");
        }
        priceAlerts.removeIf(item -> item.id().equals(id) && item.userId().equals(userId));
    }

    private static String firstName(String name) {
        if (name == null || name.isBlank()) return "Guest";
        return name.trim().split("\\s+", 2)[0];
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
        String normalizedEmail = email == null || email.isBlank()
            ? "admin@anviet.local"
            : email.trim().toLowerCase(Locale.ROOT);
        // Bootstrap: shared env password (optional email) issues a normal random session.
        if (!envPassword.isBlank() && envPassword.equals(password)
            && (email == null || email.isBlank() || "admin@anviet.local".equalsIgnoreCase(email.trim()))) {
            AdminUserRecord admin = ensureBootstrapAdmin(normalizedEmail, envPassword);
            String token = createAdminSession(admin.id());
            return new AdminLoginResponse(true, token, admin.role(), admin.email());
        }
        if (email == null || email.isBlank()) {
            throw new ApiException(401, "Invalid credentials");
        }
        AdminUserRecord admin = findAdminByEmail(normalizedEmail);
        if (admin == null || !secureEquals(admin.passwordHash(), hashPassword(password, admin.salt()))) {
            throw new ApiException(401, "Invalid credentials");
        }
        String token = createAdminSession(admin.id());
        return new AdminLoginResponse(true, token, admin.role(), admin.email());
    }

    public AdminContext requireAdmin(String authorizationHeader) {
        String token = bearer(authorizationHeader);
        if (token.isBlank()) throw new ApiException(401, "Unauthorized");
        String adminId = resolveAdminSessionAdminId(token);
        if (adminId == null) throw new ApiException(401, "Unauthorized");
        AdminUserRecord admin = findAdminById(adminId);
        if (admin == null) {
            adminSessions.remove(token);
            databaseStore.deleteAdminSession(token);
            throw new ApiException(401, "Unauthorized");
        }
        return new AdminContext(admin.id(), admin.role(), admin.email());
    }

    public AdminUserPublic createAdminUser(AdminUserCreateRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String role = request.role().trim().toLowerCase(Locale.ROOT);
        if (!AdminAccess.ROLES.contains(role)) {
            throw new ApiException(400, "Invalid role");
        }
        assertPasswordPolicy(request.password());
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

    private AdminUserRecord findAdminById(String id) {
        if (id == null) return null;
        if (databaseStore.isReady()) {
            for (AdminUserRecord user : databaseStore.listAdminUsers()) {
                if (user.id().equals(id)) return user;
            }
        }
        return adminUsers.stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
    }

    private AdminUserRecord ensureBootstrapAdmin(String email, String password) {
        AdminUserRecord existing = findAdminByEmail(email);
        if (existing != null) return existing;
        String salt = randomHex(16);
        AdminUserRecord user = new AdminUserRecord(
            "adm_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            email,
            hashPassword(password, salt),
            salt,
            "owner",
            Instant.now().toString()
        );
        adminUsers.add(0, user);
        if (databaseStore.isReady() && !databaseStore.saveAdminUser(user)) {
            adminUsers.removeIf(item -> item.id().equals(user.id()));
            throw new ApiException(503, "Could not create bootstrap admin");
        }
        return user;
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
        int balance = balance(user.id());
        LoyaltyStatus loyalty = loyaltyFor(user.id(), balance);
        return new GuestProfile(
            user.id(),
            user.name(),
            user.email(),
            user.phone(),
            user.emailVerified(),
            balance,
            user.createdAt(),
            loyalty.tier(),
            loyalty.pointsToNextTier(),
            loyalty.lifetimePoints()
        );
    }

    public LoyaltyStatus loyalty(String userId) {
        return loyaltyFor(userId, balance(userId));
    }

    private LoyaltyStatus loyaltyFor(String userId, int balance) {
        int lifetime = Math.max(lifetimePoints(userId), Math.max(0, balance));
        int silverAt = loyaltyThreshold("LOYALTY_SILVER_POINTS", 200);
        int goldAt = Math.max(silverAt, loyaltyThreshold("LOYALTY_GOLD_POINTS", 500));
        String tier;
        String nextTier;
        Integer nextTierAt;
        if (lifetime >= goldAt) {
            tier = "gold";
            nextTier = null;
            nextTierAt = null;
        } else if (lifetime >= silverAt) {
            tier = "silver";
            nextTier = "gold";
            nextTierAt = goldAt;
        } else {
            tier = "bronze";
            nextTier = "silver";
            nextTierAt = silverAt;
        }
        int toNext = nextTierAt == null ? 0 : Math.max(0, nextTierAt - lifetime);
        return new LoyaltyStatus(tier, lifetime, toNext, memberDiscountPercent(tier), nextTier, nextTierAt);
    }

    public int memberDiscountPercent(String tier) {
        return switch (tier == null ? "" : tier) {
            case "gold" -> loyaltyThreshold("LOYALTY_GOLD_DISCOUNT_PCT", 10);
            case "silver" -> loyaltyThreshold("LOYALTY_SILVER_DISCOUNT_PCT", 5);
            default -> 0;
        };
    }

    /** Positive earnings only; redemption hold rollbacks and rejected-redeem refunds are not earnings. */
    private int lifetimePoints(String userId) {
        int memory = ledger.stream()
            .filter(item -> item.userId().equals(userId) && item.delta() > 0)
            .filter(item -> item.reason() == null || !item.reason().startsWith("Redeem "))
            .mapToInt(PointLedgerEntry::delta)
            .sum();
        if (databaseStore.isReady()) {
            int stored = databaseStore.sumLifetimeLedger(userId);
            return stored == 0 ? memory : stored;
        }
        return memory;
    }

    private static int loyaltyThreshold(String key, int fallback) {
        try {
            return Math.max(0, Integer.parseInt(Env.get(key, String.valueOf(fallback)).trim()));
        } catch (Exception exception) {
            return fallback;
        }
    }

    /** Claws back points awarded for a booking the guest later canceled (never below a zero balance). */
    public synchronized void reversePointsForCanceledBooking(BookingInquiry booking) {
        if (booking.userId() == null || booking.pointsAwarded() == null || booking.pointsAwarded() <= 0) return;
        String reason = "Canceled booking " + booking.id();
        // Points are awarded once per booking, so a reopened booking must not be charged twice.
        if (ledgerFor(booking.userId()).stream().anyMatch(item -> item.delta() < 0 && reason.equals(item.reason()))) return;
        int deduct = Math.min(booking.pointsAwarded(), Math.max(0, balance(booking.userId())));
        if (deduct <= 0) return;
        addLedger(booking.userId(), -deduct, reason, null);
    }

    public GuestPreferences preferences(String userId) {
        GuestPreferences stored = databaseStore.isReady() ? databaseStore.findGuestPreferences(userId) : null;
        if (stored == null) stored = preferencesByUser.get(userId);
        if (stored != null) return stored;
        return new GuestPreferences(userId, List.of(), List.of(), null, null, null, "USD", null, null);
    }

    public synchronized GuestPreferences savePreferences(String userId, GuestPreferencesRequest request) {
        String currency = trimToNull(request.currency());
        currency = currency == null ? "USD" : currency.toUpperCase(Locale.ROOT);
        if (!GuestPreferences.CURRENCIES.contains(currency)) {
            throw new ApiException(400, "currency must be one of " + String.join(", ", GuestPreferences.CURRENCIES));
        }
        String stayType = trimToNull(request.preferredStayType());
        GuestPreferences preferences = new GuestPreferences(
            userId,
            cleanPreferenceList(request.dietary(), "dietary"),
            cleanPreferenceList(request.accessibility(), "accessibility"),
            request.defaultGuests(),
            stayType == null ? null : stayType.toLowerCase(Locale.ROOT),
            trimToNull(request.preferredNeighborhood()),
            currency,
            trimToNull(request.notes()),
            Instant.now().toString()
        );
        if (databaseStore.isReady() && !databaseStore.saveGuestPreferences(preferences)) {
            throw new ApiException(503, "Could not save preferences");
        }
        preferencesByUser.put(userId, preferences);
        return preferences;
    }

    private static List<String> cleanPreferenceList(List<String> raw, String field) {
        if (raw == null) return List.of();
        List<String> clean = raw.stream()
            .filter(java.util.Objects::nonNull)
            .map(String::trim)
            .filter(value -> !value.isEmpty())
            .distinct()
            .toList();
        if (clean.size() > MAX_PREFERENCE_ITEMS) {
            throw new ApiException(400, field + " can have at most " + MAX_PREFERENCE_ITEMS + " items");
        }
        if (clean.stream().anyMatch(value -> value.length() > MAX_PREFERENCE_ITEM_LENGTH)) {
            throw new ApiException(400, field + " items must be at most " + MAX_PREFERENCE_ITEM_LENGTH + " characters");
        }
        return clean;
    }

    public List<BrowseEvent> browseEvents(String userId, int limit) {
        int cap = Math.min(Math.max(limit, 1), MAX_BROWSE_EVENTS_PER_USER);
        if (databaseStore.isReady()) return databaseStore.listBrowseEvents(userId, cap);
        return browseEvents.stream()
            .filter(item -> item.userId().equals(userId))
            .sorted(Comparator.comparing(BrowseEvent::createdAt).reversed())
            .limit(cap)
            .toList();
    }

    /** Same kind+slug within the dedupe window refreshes the existing event instead of appending. */
    public synchronized BrowseEvent recordBrowse(String userId, String kind, String slug) {
        String now = Instant.now().toString();
        Instant cutoff = Instant.now().minus(BROWSE_DEDUPE_WINDOW);
        BrowseEvent recent = browseEvents(userId, 50).stream()
            .filter(item -> kind.equals(item.kind()) && slug.equals(item.slug()))
            .filter(item -> parseInstant(item.createdAt()).isAfter(cutoff))
            .findFirst()
            .orElse(null);
        BrowseEvent event = new BrowseEvent(
            recent != null ? recent.id() : "brw_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            userId,
            kind,
            slug,
            now
        );
        if (databaseStore.isReady()) {
            if (!databaseStore.saveBrowseEvent(event)) throw new ApiException(503, "Could not record browse event");
            if (recent == null) databaseStore.pruneBrowseEvents(userId, MAX_BROWSE_EVENTS_PER_USER);
        }
        browseEvents.removeIf(item -> item.id().equals(event.id()));
        browseEvents.add(0, event);
        List<BrowseEvent> mine = browseEvents.stream().filter(item -> item.userId().equals(userId)).toList();
        if (mine.size() > MAX_BROWSE_EVENTS_PER_USER) {
            java.util.Set<String> drop = mine.stream()
                .sorted(Comparator.comparing(BrowseEvent::createdAt).reversed())
                .skip(MAX_BROWSE_EVENTS_PER_USER)
                .map(BrowseEvent::id)
                .collect(java.util.stream.Collectors.toSet());
            browseEvents.removeIf(item -> drop.contains(item.id()));
        }
        return event;
    }

    private static Instant parseInstant(String raw) {
        try {
            return Instant.parse(raw);
        } catch (Exception exception) {
            return Instant.EPOCH;
        }
    }

    private String createGuestSession(String userId) {
        String token = randomHex(32);
        long days = (long) AdminStore.num(adminStore.settings(), "guestSessionDays", GUEST_SESSION_DAYS);
        Instant expires = Instant.now().plus(Math.max(1, Math.min(90, days)), ChronoUnit.DAYS);
        sessions.put(token, new SessionEntry(userId, expires));
        if (databaseStore.isReady()) databaseStore.saveSession(token, userId, expires.toString());
        return token;
    }

    private String createAdminSession(String adminId) {
        String token = randomHex(32);
        long hours = (long) AdminStore.num(adminStore.settings(), "adminSessionHours", ADMIN_SESSION_DAYS * 24);
        Instant expires = Instant.now().plus(Math.max(1, Math.min(720, hours)), ChronoUnit.HOURS);
        adminSessions.put(token, new SessionEntry(adminId, expires));
        if (databaseStore.isReady()) databaseStore.saveAdminSession(token, adminId, expires.toString());
        return token;
    }

    private String resolveGuestSessionUserId(String token) {
        SessionEntry cached = sessions.get(token);
        if (cached != null) {
            if (cached.isExpired()) {
                sessions.remove(token);
                databaseStore.deleteSession(token);
                return null;
            }
            return cached.subjectId();
        }
        DatabaseStore.SessionBinding binding = databaseStore.isReady() ? databaseStore.findGuestSession(token) : null;
        if (binding == null) {
            databaseStore.deleteSession(token);
            return null;
        }
        Instant expires = binding.expiresAt() != null
            ? binding.expiresAt()
            : Instant.now().plus(GUEST_SESSION_DAYS, ChronoUnit.DAYS);
        sessions.put(token, new SessionEntry(binding.subjectId(), expires));
        return binding.subjectId();
    }

    private String resolveAdminSessionAdminId(String token) {
        SessionEntry cached = adminSessions.get(token);
        if (cached != null) {
            if (cached.isExpired()) {
                adminSessions.remove(token);
                databaseStore.deleteAdminSession(token);
                return null;
            }
            return cached.subjectId();
        }
        DatabaseStore.SessionBinding binding = databaseStore.isReady() ? databaseStore.findAdminSession(token) : null;
        if (binding == null) {
            databaseStore.deleteAdminSession(token);
            return null;
        }
        Instant expires = binding.expiresAt() != null
            ? binding.expiresAt()
            : Instant.now().plus(ADMIN_SESSION_DAYS, ChronoUnit.DAYS);
        adminSessions.put(token, new SessionEntry(binding.subjectId(), expires));
        return binding.subjectId();
    }

    private record SessionEntry(String subjectId, Instant expiresAt) {
        boolean isExpired() {
            return expiresAt != null && Instant.now().isAfter(expiresAt);
        }
    }

    private static String bearer(String authorization) {
        if (authorization != null && authorization.startsWith("Bearer ")) {
            return authorization.substring(7).trim();
        }
        return "";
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
