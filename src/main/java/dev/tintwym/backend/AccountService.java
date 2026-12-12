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
    private final SecureRandom secureRandom = new SecureRandom();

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
        return new GuestAuthResponse(true, createGuestSession(user.id()), toProfile(user));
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
        GuestPromoClaim existing = findClaim(userId, promo.id());
        return existing != null ? existing : claimPromo(userId, rawCode);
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
        Instant expires = Instant.now().plus(GUEST_SESSION_DAYS, ChronoUnit.DAYS);
        sessions.put(token, new SessionEntry(userId, expires));
        if (databaseStore.isReady()) databaseStore.saveSession(token, userId, expires.toString());
        return token;
    }

    private String createAdminSession(String adminId) {
        String token = randomHex(32);
        Instant expires = Instant.now().plus(ADMIN_SESSION_DAYS, ChronoUnit.DAYS);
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
