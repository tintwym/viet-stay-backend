package dev.tintwym.backend;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/** Manual MMQR deposit flow: the guest submits proof and an admin confirms the transfer. */
@Service
public class MmqrService {
    static final int MAX_IMAGE_CHARS = 1_400_000;
    private static final int MAX_IMAGE_BYTES = 1_000_000;
    private static final String SETTINGS_ID = "settings";
    private static final Pattern TRANSACTION_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9 _\\-/.]{3,63}");
    private static final Pattern PHONE = Pattern.compile("[0-9+() \\-]{5,40}");

    private final AppService appService;
    private final DatabaseStore databaseStore;
    private final StripeDepositService stripeDepositService;
    private final RateLimiter rateLimiter;
    private final Map<String, Object> memory = new ConcurrentHashMap<>();

    public MmqrService(
        AppService appService,
        DatabaseStore databaseStore,
        StripeDepositService stripeDepositService,
        RateLimiter rateLimiter
    ) {
        this.appService = appService;
        this.databaseStore = databaseStore;
        this.stripeDepositService = stripeDepositService;
        this.rateLimiter = rateLimiter;
    }

    public MmqrSettings settings() {
        MmqrSettings stored = load(SETTINGS_ID, MmqrSettings.class);
        return stored == null ? MmqrSettings.empty() : stored;
    }

    public MmqrSettings updateSettings(AdminContext actor, MmqrSettings body) {
        if (!"owner".equals(actor.role())) {
            throw new ApiException(403, "Only the owner can change MMQR payment details");
        }
        String merchant = trim(body.merchantName());
        String image = trim(body.qrImage());
        String phone = trim(body.walletPhone());
        String label = trim(body.walletLabel());
        if (!image.isEmpty()) image = validateImage(image);
        if (!phone.isEmpty() && !PHONE.matcher(phone).matches()) {
            throw new ApiException(400, "Enter a valid wallet phone number");
        }
        if (body.enabled() && (merchant.isEmpty() || image.isEmpty())) {
            throw new ApiException(400, "Add the recipient name and MMQR image before enabling MMQR");
        }
        MmqrSettings next = new MmqrSettings(
            body.enabled(),
            merchant,
            image,
            label.isEmpty() ? "KBZPay" : label,
            phone,
            Math.max(0, body.mmkPerUsd())
        );
        save("settings", SETTINGS_ID, next);
        appService.recordAudit(actor, "mmqr.settings", "settings", SETTINGS_ID,
            (next.enabled() ? "enabled" : "disabled") + ", rate " + next.mmkPerUsd());
        return next;
    }

    /** Snapshots an MMK amount when an admin newly requests a deposit. */
    public BookingInquiry onDepositRequested(BookingInquiry booking) {
        synchronized (appService) {
            BookingInquiry current = appService.bookingById(booking.id());
            if (!current.isDepositRequested() || "paid".equals(current.depositStatusOrNone())) {
                return current;
            }
            MmqrSettings settings = settings();
            if (!configured(settings)) {
                if (!stripeDepositService.cardCheckoutEnabled()) return current;
                appService.ensureBookingGuestShare(current.id());
                return appService.bookingById(current.id());
            }
            MmqrPayment existing = load(paymentId(current.id()), MmqrPayment.class);
            if (existing == null) {
                long suggested = suggestedMmk(current, settings);
                if (suggested <= 0) return current;
                savePayment(newPayment(current.id(), suggested, settings.mmkPerUsd()));
            }
            appService.ensureBookingGuestShare(current.id());
            return appService.bookingById(current.id());
        }
    }

    public List<MmqrPayment> listPayments() {
        List<MmqrPayment> rows;
        if (databaseStore.isReady()) {
            rows = databaseStore.listMmqrRecords("payment", MmqrPayment.class);
        } else {
            rows = new ArrayList<>();
            for (Object value : memory.values()) {
                if (value instanceof MmqrPayment payment) rows.add(payment);
            }
        }
        List<MmqrPayment> sorted = new ArrayList<>(rows);
        sorted.sort(Comparator
            .comparing((MmqrPayment p) -> "review".equals(p.status()) ? 0 : 1)
            .thenComparing(MmqrPayment::updatedAt, Comparator.nullsLast(Comparator.reverseOrder())));
        return sorted;
    }

    public MmqrAdminView adminView(String bookingId) {
        BookingInquiry booking = appService.bookingById(bookingId);
        MmqrSettings settings = settings();
        MmqrPayment payment = load(paymentId(bookingId), MmqrPayment.class);
        MmqrProof proof = payment == null ? null : load(proofId(bookingId), MmqrProof.class);
        return new MmqrAdminView(
            configured(settings),
            suggestedMmk(booking, settings),
            payment,
            proof == null ? null : proof.image(),
            booking
        );
    }

    public MmqrAdminView setAmount(AdminContext actor, String bookingId, long amountMmk) {
        synchronized (appService) {
            BookingInquiry booking = appService.bookingById(bookingId);
            MmqrSettings settings = settings();
            if (!configured(settings)) {
                throw new ApiException(400, "Set up MMQR in Finance first");
            }
            assertOpen(booking);
            MmqrPayment existing = load(paymentId(bookingId), MmqrPayment.class);
            if (existing != null && ("review".equals(existing.status()) || "paid".equals(existing.status()))) {
                throw new ApiException(409, "This payment is already submitted or paid");
            }
            MmqrPayment next = existing == null
                ? newPayment(bookingId, amountMmk, settings.mmkPerUsd())
                : new MmqrPayment(
                    bookingId, existing.reference(), amountMmk, existing.mmkPerUsd(), existing.status(),
                    existing.transactionId(), existing.submittedAt(), existing.reviewedAt(),
                    existing.reviewedBy(), existing.rejectReason(), now());
            savePayment(next);
            if (!booking.isDepositRequested()) {
                appService.saveBookingUpdate(booking.withDepositRequested(true));
            }
            appService.ensureBookingGuestShare(bookingId);
            appService.recordAudit(actor, "mmqr.amount", "booking", bookingId, amountMmk + " MMK");
            return adminView(bookingId);
        }
    }

    public MmqrAdminView review(AdminContext actor, String bookingId, MmqrReviewRequest body) {
        synchronized (appService) {
            BookingInquiry booking = appService.bookingById(bookingId);
            MmqrPayment payment = load(paymentId(bookingId), MmqrPayment.class);
            if (payment == null) throw new ApiException(404, "No MMQR payment for this booking");
            String action = body.action().trim().toLowerCase(Locale.ROOT);
            String reviewer = actor.email() == null || actor.email().isBlank() ? actor.adminId() : actor.email();
            String now = now();
            switch (action) {
                case "approve" -> {
                    assertOpen(booking);
                    if (!booking.isDepositRequested()) {
                        throw new ApiException(400, "No deposit requested for this inquiry");
                    }
                    Integer usd = booking.depositAmountUsd();
                    if (usd == null) {
                        usd = payment.mmkPerUsd() > 0
                            ? (int) Math.max(1, Math.round((double) payment.amountMmk() / payment.mmkPerUsd()))
                            : stripeDepositService.defaultDepositUsd();
                    }
                    String intentId = booking.stripePaymentIntentId();
                    if (intentId != null && !intentId.isBlank() && stripeDepositService.stripeEnabled()) {
                        StripeDepositService.DepositIntent intent = stripeDepositService.retrieveDepositIntent(intentId);
                        if ("succeeded".equals(intent.status()) || "processing".equals(intent.status())) {
                            throw new ApiException(409, "A card payment for this deposit is already in progress or paid");
                        }
                        if (!"canceled".equals(intent.status())) stripeDepositService.cancelDepositIntent(intentId);
                    }
                    retireCheckout(booking);
                    appService.saveBookingUpdate(booking.withStripePayment(null, null, usd, "paid"));
                    savePayment(new MmqrPayment(
                        bookingId, payment.reference(), payment.amountMmk(), payment.mmkPerUsd(), "paid",
                        payment.transactionId(), payment.submittedAt(), now, reviewer, null, now));
                    appService.recordAudit(actor, "mmqr.approve", "booking", bookingId, payment.amountMmk() + " MMK");
                }
                case "reject" -> {
                    if (!"review".equals(payment.status())) {
                        throw new ApiException(409, "There is no submitted payment to reject");
                    }
                    String reason = trim(body.reason());
                    savePayment(new MmqrPayment(
                        bookingId, payment.reference(), payment.amountMmk(), payment.mmkPerUsd(), "rejected",
                        payment.transactionId(), payment.submittedAt(), now, reviewer,
                        reason.isEmpty() ? null : reason, now));
                    appService.recordAudit(actor, "mmqr.reject", "booking", bookingId, reason.isEmpty() ? null : reason);
                }
                default -> throw new ApiException(400, "Invalid review action");
            }
            return adminView(bookingId);
        }
    }

    public MmqrGuestView guestView(String token) {
        BookingInquiry booking = appService.bookingByShareToken(token);
        MmqrPayment payment = load(paymentId(booking.id()), MmqrPayment.class);
        if (payment == null) return MmqrGuestView.unavailable();
        return toGuestView(booking, payment, settings());
    }

    public MmqrGuestView submitProof(String token, String clientKey, MmqrProofRequest body) {
        rateLimiter.check("mmqr-proof:" + clientKey, 10, 60 * 60 * 1000L);
        BookingInquiry found = appService.bookingByShareToken(token);
        String transactionId = trim(body.transactionId());
        if (!TRANSACTION_ID.matcher(transactionId).matches()) {
            throw new ApiException(400, "Enter a valid transaction ID");
        }
        String image = validateImage(body.image());
        synchronized (appService) {
            BookingInquiry booking = appService.bookingById(found.id());
            MmqrSettings settings = settings();
            MmqrPayment payment = load(paymentId(booking.id()), MmqrPayment.class);
            if (payment == null || !configured(settings)) {
                throw new ApiException(400, "MMQR payment is not available for this booking");
            }
            assertOpen(booking);
            appService.assertDepositPayable(booking);
            if ("review".equals(payment.status()) || "paid".equals(payment.status())) {
                throw new ApiException(409, "Your payment proof is already under review");
            }
            String intentId = booking.stripePaymentIntentId();
            if (intentId != null && !intentId.isBlank() && stripeDepositService.stripeEnabled()) {
                StripeDepositService.DepositIntent intent = stripeDepositService.retrieveDepositIntent(intentId);
                if ("succeeded".equals(intent.status()) || "processing".equals(intent.status())) {
                    throw new ApiException(409, "A card payment for this deposit is already in progress or paid");
                }
                if (!"canceled".equals(intent.status())) stripeDepositService.cancelDepositIntent(intentId);
                booking = booking.withStripePayment(booking.stripeCheckoutSessionId(), null, null, "requested");
                appService.saveBookingUpdate(booking);
            }
            if (retireCheckout(booking)) {
                booking = booking.withStripePayment(null, booking.stripePaymentIntentId(), null, "requested");
                appService.saveBookingUpdate(booking);
            }
            String now = now();
            save("proof", proofId(booking.id()), new MmqrProof(image));
            MmqrPayment next = new MmqrPayment(
                booking.id(), payment.reference(), payment.amountMmk(), payment.mmkPerUsd(), "review",
                transactionId, now, null, null, null, now);
            savePayment(next);
            return toGuestView(booking, next, settings);
        }
    }

    private boolean retireCheckout(BookingInquiry booking) {
        String sessionId = booking.stripeCheckoutSessionId();
        if (sessionId == null || sessionId.isBlank() || !stripeDepositService.stripeEnabled()) return false;
        stripeDepositService.retireCheckoutSession(sessionId, booking.id());
        return true;
    }

    public void assertNotUnderReview(String bookingId) {
        if (isUnderReview(bookingId)) {
            throw new ApiException(409, "An MMQR payment is already under review for this booking");
        }
    }

    public boolean isUnderReview(String bookingId) {
        MmqrPayment payment = load(paymentId(bookingId), MmqrPayment.class);
        return payment != null && "review".equals(payment.status());
    }

    public void deleteForBooking(String bookingId) {
        delete(paymentId(bookingId));
        delete(proofId(bookingId));
    }

    private MmqrGuestView toGuestView(BookingInquiry booking, MmqrPayment payment, MmqrSettings settings) {
        if ("paid".equals(booking.depositStatusOrNone())) {
            if (!"paid".equals(payment.status())) return MmqrGuestView.unavailable();
            return new MmqrGuestView(true, "paid", payment.reference(), payment.amountMmk(),
                settings.merchantName(), null, null, null, payment.transactionId(), null);
        }
        if (!booking.isDepositRequested() || isClosed(booking)) {
            return MmqrGuestView.unavailable();
        }
        if (!configured(settings)) {
            if (!"review".equals(payment.status())) return MmqrGuestView.unavailable();
            return new MmqrGuestView(true, "review", payment.reference(), payment.amountMmk(),
                settings.merchantName(), null, null, null, payment.transactionId(), null);
        }
        return new MmqrGuestView(
            true, payment.status(), payment.reference(), payment.amountMmk(),
            settings.merchantName(), settings.qrImage(), settings.walletLabel(), settings.walletPhone(),
            payment.transactionId(), payment.rejectReason());
    }

    private static void assertOpen(BookingInquiry booking) {
        if (isClosed(booking)) throw new ApiException(400, "This booking is closed");
        if ("paid".equals(booking.depositStatusOrNone())) throw new ApiException(409, "Deposit already paid");
    }

    private static boolean isClosed(BookingInquiry booking) {
        String status = booking.statusOrNew();
        return "closed".equals(status) || "canceled".equals(status);
    }

    private static boolean configured(MmqrSettings settings) {
        return StripeDepositService.manualPaymentsEnabled()
            && settings.enabled()
            && !trim(settings.merchantName()).isEmpty()
            && !trim(settings.qrImage()).isEmpty();
    }

    private long suggestedMmk(BookingInquiry booking, MmqrSettings settings) {
        if (settings.mmkPerUsd() <= 0) return 0;
        int usd = booking.depositAmountUsd() != null ? booking.depositAmountUsd() : stripeDepositService.defaultDepositUsd();
        return (long) usd * settings.mmkPerUsd();
    }

    private static MmqrPayment newPayment(String bookingId, long amountMmk, int rate) {
        return new MmqrPayment(bookingId, reference(bookingId), amountMmk, rate, "awaiting",
            null, null, null, null, null, now());
    }

    static String reference(String bookingId) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bookingId.getBytes(StandardCharsets.UTF_8));
            String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
            StringBuilder out = new StringBuilder("AV-");
            for (int i = 0; i < 6; i++) out.append(alphabet.charAt((digest[i] & 0xff) % alphabet.length()));
            return out.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String validateImage(String raw) {
        String value = trim(raw);
        if (value.length() > MAX_IMAGE_CHARS) throw new ApiException(413, "Image is too large");
        int comma = value.indexOf(',');
        if (comma < 0) throw new ApiException(400, "Upload a PNG, JPEG, or WebP image");
        String header = value.substring(0, comma).toLowerCase(Locale.ROOT);
        if (!List.of("data:image/png;base64", "data:image/jpeg;base64", "data:image/webp;base64").contains(header)) {
            throw new ApiException(400, "Upload a PNG, JPEG, or WebP image");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(value.substring(comma + 1));
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "Upload a PNG, JPEG, or WebP image");
        }
        if (bytes.length > MAX_IMAGE_BYTES) throw new ApiException(413, "Image is too large");
        String type = detectType(bytes);
        if (type == null) throw new ApiException(400, "Upload a PNG, JPEG, or WebP image");
        return "data:" + type + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    private static @Nullable String detectType(byte[] b) {
        if (b.length >= 8 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length >= 3 && (b[0] & 0xff) == 0xff && (b[1] & 0xff) == 0xd8 && (b[2] & 0xff) == 0xff) return "image/jpeg";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
            && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return null;
    }

    private void savePayment(MmqrPayment payment) {
        save("payment", paymentId(payment.bookingId()), payment);
    }

    private <T> @Nullable T load(String id, Class<T> type) {
        if (databaseStore.isReady()) return databaseStore.findMmqrRecord(id, type);
        Object value = memory.get(id);
        return value == null ? null : type.cast(value);
    }

    private void save(String kind, String id, Object value) {
        if (databaseStore.isReady()) {
            if (!databaseStore.saveMmqrRecord(kind, id, value)) {
                throw new ApiException(503, "Could not save payment details. Please try again.");
            }
            return;
        }
        memory.put(id, value);
    }

    private void delete(String id) {
        if (databaseStore.isReady()) databaseStore.deleteMmqrRecord(id);
        else memory.remove(id);
    }

    private static String paymentId(String bookingId) { return "payment:" + bookingId; }
    private static String proofId(String bookingId) { return "proof:" + bookingId; }
    private static String trim(@Nullable String value) { return value == null ? "" : value.trim(); }
    private static String now() { return Instant.now().toString(); }
}
