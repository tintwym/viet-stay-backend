package dev.tintwym.backend;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/** Phase B/C guest features: credits, saved cards, inquiry threads, browse history, recommendations. */
@Service
public class MemberService {
    private static final int ADMIN_CREDIT_LIMIT = 200;
    private static final int MAX_BILLING_METHODS_PER_USER = 10;
    private static final int MESSAGE_LIST_LIMIT = 200;
    private static final int RECOMMENDATION_LIMIT = 12;
    private static final int RECOMMENDATION_PER_KIND_CAP = 5;
    private static final Pattern PAYMENT_METHOD_ID = Pattern.compile("^pm_[A-Za-z0-9]{6,120}$");

    private final AppService appService;
    private final AccountService accountService;
    private final DatabaseStore databaseStore;
    private final StripeDepositService stripeDepositService;
    private final InquiryNotifier inquiryNotifier;
    private final RateLimiter rateLimiter;
    private final List<PaymentCredit> credits = new CopyOnWriteArrayList<>();
    private final List<BillingMethod> billingMethods = new CopyOnWriteArrayList<>();
    private final Map<String, String> stripeCustomerIds = new ConcurrentHashMap<>();
    private final List<InquiryMessage> messages = new CopyOnWriteArrayList<>();
    private final SecureRandom secureRandom = new SecureRandom();

    @org.springframework.beans.factory.annotation.Autowired
    private AdminStore adminStore;

    public MemberService(
        AppService appService,
        AccountService accountService,
        DatabaseStore databaseStore,
        StripeDepositService stripeDepositService,
        InquiryNotifier inquiryNotifier,
        RateLimiter rateLimiter
    ) {
        this.appService = appService;
        this.accountService = accountService;
        this.databaseStore = databaseStore;
        this.stripeDepositService = stripeDepositService;
        this.inquiryNotifier = inquiryNotifier;
        this.rateLimiter = rateLimiter;
    }

    // ---------------------------------------------------------------- credits

    public List<PaymentCredit> creditsForUser(String userId) {
        List<PaymentCredit> items = databaseStore.isReady()
            ? databaseStore.listPaymentCreditsForUser(userId)
            : credits.stream()
                .filter(item -> item.userId().equals(userId))
                .sorted(Comparator.comparing(PaymentCredit::createdAt).reversed())
                .toList();
        return items.stream().map(PaymentCredit::forGuest).toList();
    }

    public List<PaymentCredit> recentCredits() {
        if (databaseStore.isReady()) return databaseStore.listPaymentCredits(ADMIN_CREDIT_LIMIT);
        return credits.stream()
            .sorted(Comparator.comparing(PaymentCredit::createdAt).reversed())
            .limit(ADMIN_CREDIT_LIMIT)
            .toList();
    }

    /**
     * Refunds against a paid Stripe deposit are sent to Stripe; everything else (or Stripe being off) is
     * recorded for ops to settle manually. Booking refundStatus/refundAmountUsd are recomputed afterwards.
     */
    public synchronized PaymentCredit issueCredit(AdminContext actor, String bookingId, AdminCreditRequest request) {
        String kind = request.kind().trim().toLowerCase(Locale.ROOT);
        if (!PaymentCredit.KINDS.contains(kind)) {
            throw new ApiException(400, "kind must be one of " + String.join(", ", PaymentCredit.KINDS));
        }
        BookingInquiry booking = appService.bookingById(bookingId);
        String userId = bookingOwnerId(booking);
        if (userId == null) {
            throw new ApiException(400, "Booking is not linked to a guest account");
        }
        int amount = request.amountUsd();
        String id = "crd_" + Instant.now().toEpochMilli() + "_" + randomHex(3);
        String status = "issued";
        String stripeRefundId = null;
        String opsNote = null;
        if ("refund".equals(kind)) {
            if ("paid".equals(booking.depositStatusOrNone())) {
                int paidUsd = booking.depositAmountUsd() != null
                    ? booking.depositAmountUsd()
                    : stripeDepositService.defaultDepositUsd();
                int alreadyRefunded = creditsForBooking(booking.id()).stream()
                    .filter(item -> "refund".equals(item.kind()) && item.isActive())
                    .mapToInt(PaymentCredit::amountUsd)
                    .sum();
                // Refunds completed in the workspace ledger have already gone back to the guest.
                // Recorded refunds are taken from ledger payments first.
                double fromDeposit = AdminLedger.completed(AdminLedger.refunds(adminStore, booking.id()))
                    - Math.max(0, AdminLedger.paid(adminStore, booking.id()));
                int recorded = (int) Math.ceil(fromDeposit - 0.001);
                int remaining = Math.max(0, paidUsd - alreadyRefunded - Math.max(0, recorded));
                if (amount > remaining) {
                    throw new ApiException(400, "Refund exceeds the paid deposit ($" + remaining + " refundable)");
                }
                String paymentIntentId = booking.stripePaymentIntentId();
                if (!stripeDepositService.stripeEnabled()) {
                    opsNote = "Stripe not configured — refund the guest manually";
                } else if (paymentIntentId == null || paymentIntentId.isBlank()) {
                    opsNote = "No Stripe payment on file — refund the guest manually";
                } else {
                    try {
                        StripeDepositService.RefundResult refund =
                            stripeDepositService.createRefund(paymentIntentId, amount, booking.id(), "refund-" + id);
                        stripeRefundId = refund.id();
                        if ("succeeded".equals(refund.status())) {
                            opsNote = "Stripe refund succeeded";
                        } else {
                            status = "pending";
                            opsNote = "Stripe refund status: " + refund.status();
                        }
                    } catch (ApiException exception) {
                        status = "pending";
                        opsNote = "Stripe refund failed (" + exception.getMessage() + ") — retry or refund manually";
                    }
                }
            } else {
                opsNote = "No paid card deposit — manual refund recorded";
            }
        }
        String now = Instant.now().toString();
        PaymentCredit credit = new PaymentCredit(
            id,
            userId,
            booking.id(),
            amount,
            kind,
            status,
            trimToNull(request.note()),
            stripeRefundId,
            now,
            now,
            opsNote
        );
        persistCredit(credit, "Could not record credit");
        if ("refund".equals(kind) && credit.isActive()) consumeRefundRequests(booking.id(), amount);
        syncBookingRefund(booking.id());
        appService.recordAudit(
            actor,
            "booking.credit",
            "booking",
            booking.id(),
            kind + " $" + amount + " " + status + (stripeRefundId == null ? "" : " " + stripeRefundId)
        );
        addMoneyMessage(booking.id(), creditSystemMessage(credit));
        return credit;
    }

    /** Settles open workspace refund requests with money refunded through credits. */
    private void consumeRefundRequests(String bookingId, int amount) {
        try {
            double left = amount;
            List<Map<String, Object>> open = AdminLedger.refunds(adminStore, bookingId).stream()
                .filter(AdminLedger::open)
                .sorted(Comparator.comparing((Map<String, Object> r) -> "approved".equals(AdminLedger.status(r)) ? 0 : 1)
                    .thenComparing(r -> AdminStore.str(r, "createdAt")))
                .toList();
            for (Map<String, Object> request : open) {
                if (left <= 0.001) break;
                String id = AdminStore.str(request, "id");
                double requested = AdminStore.num(request, "amount", 0);
                if (requested <= left + 0.001) {
                    adminStore.patch("refunds", id, Map.of("status", "rejected", "adminNote", "Settled through Credits"));
                    left -= requested;
                } else {
                    adminStore.patch("refunds", id, Map.of(
                        "amount", Math.round((requested - left) * 100) / 100.0,
                        "adminNote", "Partly settled through Credits"));
                    left = 0;
                }
            }
        } catch (RuntimeException exception) {
            // The credit (and any Stripe refund) already happened, so this must not fail the request.
            System.err.println("[refunds] could not settle requests for " + bookingId + ": " + exception.getMessage());
        }
    }

    /** Online cancellation. A paid deposit queues a refund request for finance. */
    public synchronized GuestBookingView cancelBookingForUser(String userId, String bookingId) {
        GuestBookingView view = appService.cancelBookingForUser(userId, bookingId);
        BookingInquiry booking = view.inquiry();
        if ("paid".equals(booking.depositStatusOrNone()) && "pending".equals(booking.refundStatusOrNone()) && adminStore != null) {
            try {
                int paidUsd = booking.depositAmountUsd() != null
                    ? booking.depositAmountUsd()
                    : stripeDepositService.defaultDepositUsd();
                int credited = creditsForBooking(booking.id()).stream()
                    .filter(item -> "refund".equals(item.kind()) && item.isActive())
                    .mapToInt(PaymentCredit::amountUsd)
                    .sum();
                double left = paidUsd - credited - AdminLedger.active(AdminLedger.refunds(adminStore, booking.id()));
                if (left > 0.001) {
                    boolean card = trimToNull(booking.stripePaymentIntentId()) != null
                        || trimToNull(booking.stripeCheckoutSessionId()) != null;
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("bookingId", booking.id());
                    row.put("amount", Math.round(left * 100) / 100.0);
                    row.put("reason", "Cancelled online by the customer");
                    row.put("method", card ? "card" : "other");
                    row.put("status", "pending");
                    row.put("createdBy", "customer");
                    adminStore.put("refunds", adminStore.newId("refu"), row);
                }
            } catch (RuntimeException exception) {
                System.err.println("[refunds] could not queue refund for " + booking.id() + ": " + exception.getMessage());
            }
        }
        return view;
    }

    /** pending → issued | void; issued → applied | void. */
    public synchronized PaymentCredit updateCreditStatus(AdminContext actor, String creditId, String rawStatus) {
        String next = rawStatus.trim().toLowerCase(Locale.ROOT);
        if (!PaymentCredit.STATUSES.contains(next)) throw new ApiException(400, "Invalid credit status");
        PaymentCredit current = findCredit(creditId);
        if (current == null) throw new ApiException(404, "Credit not found");
        if (current.status().equals(next)) return current;
        boolean allowed = ("pending".equals(current.status()) && ("issued".equals(next) || "void".equals(next)))
            || ("issued".equals(current.status()) && ("applied".equals(next) || "void".equals(next)));
        if (!allowed) throw new ApiException(400, "Invalid credit transition");
        PaymentCredit updated = current.withStatus(next, Instant.now().toString());
        persistCredit(updated, "Could not update credit");
        if (current.bookingId() != null) syncBookingRefund(current.bookingId());
        appService.recordAudit(actor, "credit.status", "credit", creditId, current.status() + "→" + next);
        return updated;
    }

    synchronized void syncBookingRefund(String bookingId) {
        BookingInquiry booking = appService.bookingById(bookingId);
        List<PaymentCredit> active = creditsForBooking(bookingId).stream().filter(PaymentCredit::isActive).toList();
        List<Map<String, Object>> recorded = AdminLedger.refunds(adminStore, bookingId);
        double recordedTotal = AdminLedger.completed(recorded);
        int settledTotal = active.stream().filter(PaymentCredit::isSettled).mapToInt(PaymentCredit::amountUsd).sum()
            + (int) Math.round(recordedTotal);
        String refundStatus;
        if (active.stream().anyMatch(item -> "refund".equals(item.kind()) && "pending".equals(item.status()))
            || recorded.stream().anyMatch(AdminLedger::open)) {
            refundStatus = "pending";
        } else if (recordedTotal > 0 || active.stream().anyMatch(item -> "refund".equals(item.kind()) && item.isSettled())) {
            refundStatus = "refunded";
        } else if (active.stream().anyMatch(PaymentCredit::isSettled)) {
            refundStatus = "credited";
        } else if (recorded.stream().anyMatch(r -> "rejected".equals(AdminLedger.status(r)))) {
            refundStatus = "none";
        } else if ("canceled".equals(booking.statusOrNew()) && "paid".equals(booking.depositStatusOrNone())) {
            refundStatus = "pending";
        } else {
            refundStatus = "none";
        }
        appService.saveBookingUpdate(booking.withRefund(refundStatus, settledTotal > 0 ? settledTotal : null));
    }

    private static String creditSystemMessage(PaymentCredit credit) {
        String amount = "$" + credit.amountUsd();
        return switch (credit.kind()) {
            case "refund" -> "issued".equals(credit.status())
                ? "A refund of " + amount + " has been issued."
                : "A refund of " + amount + " is being processed.";
            case "credit" -> "A travel credit of " + amount + " was added to your account.";
            default -> "An adjustment of " + amount + " was applied to this booking.";
        };
    }

    private List<PaymentCredit> creditsForBooking(String bookingId) {
        if (databaseStore.isReady()) return databaseStore.listPaymentCreditsForBooking(bookingId);
        return credits.stream().filter(item -> bookingId.equals(item.bookingId())).toList();
    }

    private @Nullable PaymentCredit findCredit(String id) {
        if (databaseStore.isReady()) {
            PaymentCredit stored = databaseStore.findPaymentCredit(id);
            if (stored != null) return stored;
        }
        return credits.stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
    }

    private void persistCredit(PaymentCredit credit, String failureMessage) {
        if (databaseStore.isReady() && !databaseStore.savePaymentCredit(credit)) {
            throw new ApiException(503, failureMessage);
        }
        credits.removeIf(item -> item.id().equals(credit.id()));
        credits.add(0, credit);
    }

    private @Nullable String bookingOwnerId(BookingInquiry booking) {
        if (booking.userId() != null && !booking.userId().isBlank()) return booking.userId();
        if (booking.email() == null || booking.email().isBlank()) return null;
        GuestUserRecord byEmail = accountService.findUserByEmail(booking.email().trim().toLowerCase(Locale.ROOT));
        return byEmail == null ? null : byEmail.id();
    }

    // ---------------------------------------------------------------- billing methods

    public synchronized BillingSetupIntentResponse createSetupIntent(GuestUserRecord user) {
        requireStripeBilling();
        rateLimiter.check("billing-setup:" + user.id(), 10, 60 * 60_000L);
        if (billingMethods(user.id()).size() >= MAX_BILLING_METHODS_PER_USER) {
            throw new ApiException(400, "You can save up to " + MAX_BILLING_METHODS_PER_USER + " cards");
        }
        String customerId = ensureStripeCustomer(user);
        return new BillingSetupIntentResponse(stripeDepositService.createSetupIntent(customerId, user.id()), customerId);
    }

    public List<BillingMethod> billingMethods(String userId) {
        if (databaseStore.isReady()) return databaseStore.listBillingMethods(userId);
        return billingMethods.stream()
            .filter(item -> item.userId().equals(userId))
            .sorted(Comparator.comparing(BillingMethod::createdAt))
            .toList();
    }

    public synchronized BillingMethod confirmBillingMethod(GuestUserRecord user, String rawPaymentMethodId) {
        requireStripeBilling();
        String paymentMethodId = rawPaymentMethodId.trim();
        if (!PAYMENT_METHOD_ID.matcher(paymentMethodId).matches()) {
            throw new ApiException(400, "Invalid payment method id");
        }
        List<BillingMethod> mine = billingMethods(user.id());
        BillingMethod existing = mine.stream()
            .filter(item -> paymentMethodId.equals(item.stripePaymentMethodId()))
            .findFirst()
            .orElse(null);
        if (existing != null) return existing;
        if (mine.size() >= MAX_BILLING_METHODS_PER_USER) {
            throw new ApiException(400, "You can save up to " + MAX_BILLING_METHODS_PER_USER + " cards");
        }
        String customerId = ensureStripeCustomer(user);
        StripeDepositService.PaymentMethodInfo info = stripeDepositService.retrievePaymentMethod(paymentMethodId);
        if (!"card".equals(info.type())) {
            throw new ApiException(400, "Only cards can be saved");
        }
        if (info.customerId() == null) {
            info = stripeDepositService.attachPaymentMethod(paymentMethodId, customerId);
        } else if (!customerId.equals(info.customerId())) {
            throw new ApiException(403, "Payment method belongs to another account");
        }
        BillingMethod method = new BillingMethod(
            "bpm_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            user.id(),
            info.id(),
            info.brand(),
            info.last4(),
            info.expMonth(),
            info.expYear(),
            Instant.now().toString()
        );
        if (databaseStore.isReady() && !databaseStore.saveBillingMethod(method)) {
            throw new ApiException(503, "Could not save card");
        }
        billingMethods.add(method);
        return method;
    }

    public synchronized void deleteBillingMethod(String userId, String id) {
        BillingMethod method = billingMethods(userId).stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElseThrow(() -> new ApiException(404, "Card not found"));
        if (stripeDepositService.stripeEnabled() && method.stripePaymentMethodId() != null) {
            try {
                stripeDepositService.detachPaymentMethod(method.stripePaymentMethodId());
            } catch (ApiException exception) {
                System.err.println("[billing] detach failed for " + method.id() + ": " + exception.getMessage());
            }
        }
        if (databaseStore.isReady() && !databaseStore.deleteBillingMethod(id, userId)) {
            throw new ApiException(503, "Could not remove card");
        }
        billingMethods.removeIf(item -> item.id().equals(id) && item.userId().equals(userId));
    }

    public @Nullable String savedCardCustomer(String userId) {
        if (billingMethods(userId).isEmpty()) return null;
        String stored = databaseStore.isReady() ? databaseStore.findStripeCustomerId(userId) : null;
        return stored != null ? stored : stripeCustomerIds.get(userId);
    }

    /** Stripe customer for a signed-in guest paying a deposit, or null when Stripe is off. */
    public synchronized @Nullable String checkoutCustomer(GuestUserRecord user) {
        if (!stripeDepositService.stripeEnabled()) return null;
        try {
            return ensureStripeCustomer(user);
        } catch (ApiException exception) {
            System.err.println("[billing] checkout customer failed: " + exception.getMessage());
            return null;
        }
    }

    /** Records a card the guest saved during deposit checkout. */
    public void recordCheckoutCard(BookingInquiry booking) {
        String userId = bookingOwnerId(booking);
        String intentId = booking.stripePaymentIntentId();
        if (userId == null || userId.isBlank() || intentId == null || intentId.isBlank()) return;
        if (!stripeDepositService.stripeEnabled()) return;
        String customerId = databaseStore.isReady() ? databaseStore.findStripeCustomerId(userId) : null;
        if (customerId == null) customerId = stripeCustomerIds.get(userId);
        if (customerId == null) return;
        GuestUserRecord user = accountService.findUserById(userId);
        if (user == null) return;
        try {
            StripeDepositService.PaymentMethodInfo info = stripeDepositService.savedCardFromIntent(intentId, customerId);
            if (info != null) confirmBillingMethod(user, info.id());
        } catch (ApiException exception) {
            System.err.println("[billing] could not record checkout card: " + exception.getMessage());
        }
    }

    private void requireStripeBilling() {
        if (!stripeDepositService.stripeEnabled()) {
            throw new ApiException(503, "Saved cards are unavailable: card payments are not configured");
        }
    }

    private String ensureStripeCustomer(GuestUserRecord user) {
        String existing = databaseStore.isReady() ? databaseStore.findStripeCustomerId(user.id()) : null;
        if (existing == null) existing = stripeCustomerIds.get(user.id());
        if (existing != null) return existing;
        String created = stripeDepositService.createCustomer(user.id(), user.email(), user.name());
        if (databaseStore.isReady() && !databaseStore.saveStripeCustomerId(user.id(), created)) {
            throw new ApiException(503, "Could not save billing profile");
        }
        stripeCustomerIds.put(user.id(), created);
        return created;
    }

    // ---------------------------------------------------------------- inquiry messages

    public List<InquiryMessage> guestMessages(GuestUserRecord user, String bookingId) {
        return listMessages(requireOwnedBooking(user, bookingId).id());
    }

    public InquiryMessage postGuestMessage(GuestUserRecord user, String bookingId, String body) {
        BookingInquiry booking = requireOwnedBooking(user, bookingId);
        rateLimiter.check("inquiry-message:" + user.id(), 20, 10 * 60_000L);
        InquiryMessage message = saveMessage(booking.id(), "guest", body, null);
        inquiryNotifier.notifyInquiryMessage(booking, message, appService.bookingSelectionLabel(booking.selection()));
        return message;
    }

    public List<InquiryMessage> adminMessages(String bookingId) {
        return listMessages(appService.bookingById(bookingId).id());
    }

    public InquiryMessage postAdminMessage(AdminContext actor, String bookingId, String body) {
        appService.bookingById(bookingId);
        String adminEmail = actor.email() == null || actor.email().isBlank() ? actor.adminId() : actor.email();
        InquiryMessage message = saveMessage(bookingId, "admin", body, adminEmail);
        BookingInquiry booking = appService.markAdminMessageReply(bookingId);
        appService.recordAudit(actor, "booking.message", "booking", bookingId, message.body().length() + " chars");
        inquiryNotifier.notifyInquiryMessage(booking, message, appService.bookingSelectionLabel(booking.selection()));
        return message;
    }

    /** Refund and credit notices. Guests cannot open threads on canceled bookings, so those also reach the inbox. */
    void addMoneyMessage(String bookingId, String body) {
        addSystemMessage(bookingId, body);
        if (adminStore == null) return;
        try {
            BookingInquiry booking = appService.bookingById(bookingId);
            if (!"canceled".equals(booking.statusOrNew())) return;
            if (!AdminStore.bool(adminStore.settings(), "notifyWebsite", true)) return;
            String userId = bookingOwnerId(booking);
            if (userId == null) return;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("kind", "refund");
            row.put("subject", "Refund and credit update");
            row.put("body", body);
            row.put("email", booking.email() == null ? "" : booking.email());
            row.put("customerId", userId);
            row.put("bookingId", booking.id());
            row.put("ticketId", "");
            row.put("delivery", "website");
            row.put("inbox", true);
            row.put("sentBy", "system");
            adminStore.put("messages", adminStore.newId("msg"), row);
        } catch (RuntimeException exception) {
            System.err.println("[messages] inbox message failed for " + bookingId + ": " + exception.getMessage());
        }
    }

    void addSystemMessage(String bookingId, String body) {
        try {
            saveMessage(bookingId, "system", body, null);
        } catch (ApiException exception) {
            System.err.println("[messages] system message failed for " + bookingId + ": " + exception.getMessage());
        }
    }

    private InquiryMessage saveMessage(String bookingId, String sender, String rawBody, @Nullable String adminEmail) {
        String body = rawBody == null ? "" : rawBody.trim();
        if (body.isEmpty()) throw new ApiException(400, "Message cannot be empty");
        if (body.length() > 2000) throw new ApiException(400, "Message must be at most 2000 characters");
        InquiryMessage message = new InquiryMessage(
            "msg_" + Instant.now().toEpochMilli() + "_" + randomHex(3),
            bookingId,
            sender,
            body,
            Instant.now().toString(),
            adminEmail
        );
        if (databaseStore.isReady() && !databaseStore.saveInquiryMessage(message)) {
            throw new ApiException(503, "Could not send message");
        }
        messages.add(message);
        return message;
    }

    private List<InquiryMessage> listMessages(String bookingId) {
        if (databaseStore.isReady()) return databaseStore.listInquiryMessages(bookingId, MESSAGE_LIST_LIMIT);
        List<InquiryMessage> thread = messages.stream()
            .filter(item -> bookingId.equals(item.bookingId()))
            .sorted(Comparator.comparing(InquiryMessage::createdAt))
            .toList();
        return thread.size() <= MESSAGE_LIST_LIMIT ? thread : thread.subList(thread.size() - MESSAGE_LIST_LIMIT, thread.size());
    }

    /** Owners see their thread; any other booking id reads as not found. */
    private BookingInquiry requireOwnedBooking(GuestUserRecord user, String bookingId) {
        BookingInquiry booking = appService.bookingById(bookingId);
        boolean owns = user.id().equals(booking.userId())
            || (booking.userId() == null && booking.email() != null && booking.email().equalsIgnoreCase(user.email()));
        if (!owns) throw new ApiException(404, "Booking not found");
        return booking;
    }

    // ---------------------------------------------------------------- browse + recommendations

    public BrowseEvent recordBrowse(GuestUserRecord user, BrowseEventRequest request) {
        String kind = request.kind().trim().toLowerCase(Locale.ROOT);
        if (!BrowseEvent.KINDS.contains(kind)) {
            throw new ApiException(400, "kind must be one of " + String.join(", ", BrowseEvent.KINDS));
        }
        String slug = request.slug().trim();
        rateLimiter.check("browse:" + user.id(), 120, 10 * 60_000L);
        appService.requireCatalogItem(kind, slug);
        return accountService.recordBrowse(user.id(), kind, slug);
    }

    public List<BrowseEvent> recentBrowse(String userId) {
        return accountService.browseEvents(userId, 50);
    }

    public RecommendationsResponse recommendations(GuestUserRecord user) {
        Map<String, Homestay> stays = new LinkedHashMap<>();
        appService.homestays().forEach(stay -> stays.put(stay.slug(), stay));
        Map<String, Tour> tours = new LinkedHashMap<>();
        appService.tours().forEach(tour -> tours.put(tour.slug(), tour));
        Map<String, TravelPackage> packages = new LinkedHashMap<>();
        appService.packages().stream()
            .filter(pkg -> pkg.inquiryOpen() == null || pkg.inquiryOpen())
            .forEach(pkg -> packages.put(pkg.slug(), pkg));

        TasteProfile taste = new TasteProfile(stays, tours, packages);
        appService.bookingsForUser(user.id()).stream()
            .filter(booking -> !"canceled".equals(booking.statusOrNew()))
            .limit(20)
            .forEach(booking -> {
                String[] parts = splitSelection(booking.selection());
                if (parts != null) taste.absorb(parts[0], parts[1], 3.0, true);
            });
        accountService.getSaved(user.id()).forEach(item -> taste.absorb(item.kind(), item.slug(), 2.0, true));
        accountService.browseEvents(user.id(), 100).forEach(event -> taste.absorb(event.kind(), event.slug(), 1.0, true));
        GuestPreferences preferences = accountService.preferences(user.id());
        if (preferences.preferredNeighborhood() != null) {
            taste.neighborhoods.merge(key(preferences.preferredNeighborhood()), 2.0, Double::sum);
        }
        if (preferences.preferredStayType() != null) {
            taste.stayTypes.merge(key(preferences.preferredStayType()), 1.5, Double::sum);
        }

        Map<String, Integer> popularity = popularityBySelection();
        List<Scored> scored = new ArrayList<>();
        stays.values().stream()
            .filter(stay -> !taste.seen.contains("homestay:" + stay.slug()))
            .forEach(stay -> scored.add(taste.scoreHomestay(stay, popularity)));
        tours.values().stream()
            .filter(tour -> !taste.seen.contains("tour:" + tour.slug()))
            .forEach(tour -> scored.add(taste.scoreTour(tour, popularity)));
        packages.values().stream()
            .filter(pkg -> !taste.seen.contains("package:" + pkg.slug()))
            .forEach(pkg -> scored.add(taste.scorePackage(pkg, popularity)));

        List<Recommendation> items = new ArrayList<>();
        Set<String> picked = new HashSet<>();
        Map<String, Integer> perKind = new HashMap<>();
        scored.stream()
            .filter(item -> item.score() > 0)
            .sorted(Comparator.comparingDouble(Scored::score).reversed().thenComparing(Comparator.comparingInt(Scored::popularity).reversed()))
            .forEach(item -> {
                if (items.size() >= RECOMMENDATION_LIMIT) return;
                if (perKind.getOrDefault(item.kind(), 0) >= RECOMMENDATION_PER_KIND_CAP) return;
                perKind.merge(item.kind(), 1, Integer::sum);
                picked.add(item.kind() + ":" + item.slug());
                items.add(new Recommendation(item.kind(), item.slug(), item.reason()));
            });

        List<Scored> fallback = new ArrayList<>();
        packages.values().forEach(pkg -> fallback.add(popularFill("package", pkg.slug(), popularity)));
        tours.values().forEach(tour -> fallback.add(popularFill("tour", tour.slug(), popularity)));
        fallback.stream()
            .filter(item -> !taste.seen.contains(item.kind() + ":" + item.slug()))
            .filter(item -> !picked.contains(item.kind() + ":" + item.slug()))
            .sorted(Comparator.comparingInt(Scored::popularity).reversed())
            .forEach(item -> {
                if (items.size() >= RECOMMENDATION_LIMIT) return;
                picked.add(item.kind() + ":" + item.slug());
                items.add(new Recommendation(item.kind(), item.slug(), item.reason()));
            });
        return new RecommendationsResponse(items);
    }

    private Map<String, Integer> popularityBySelection() {
        Map<String, Integer> counts = new HashMap<>();
        try {
            appService.bookings().stream()
                .filter(booking -> !"canceled".equals(booking.statusOrNew()))
                .map(BookingInquiry::selection)
                .filter(selection -> selection != null && !selection.isBlank())
                .forEach(selection -> counts.merge(selection, 1, Integer::sum));
        } catch (ApiException exception) {
            // Popularity is a tiebreaker only; recommendations still work without it.
        }
        return counts;
    }

    private static Scored popularFill(String kind, String slug, Map<String, Integer> popularity) {
        int count = popularity.getOrDefault(kind + ":" + slug, 0);
        return new Scored(kind, slug, 0, count, count > 0 ? "Popular with travelers" : "Featured " + kind);
    }

    private static @Nullable String[] splitSelection(@Nullable String selection) {
        if (selection == null) return null;
        int colon = selection.indexOf(':');
        if (colon <= 0 || colon == selection.length() - 1) return null;
        return new String[] {selection.substring(0, colon), selection.substring(colon + 1)};
    }

    /** Lowercase ASCII slug so "Đà Nẵng", "Da Nang" and the tour hub "da-nang" compare equal. */
    static String key(@Nullable String raw) {
        if (raw == null) return "";
        String ascii = Normalizer.normalize(raw.replace('Đ', 'D').replace('đ', 'd'), Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "");
        return ascii.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    private static @Nullable String en(@Nullable LocalizedString value) {
        return value == null || value.en() == null || value.en().isBlank() ? null : value.en();
    }

    private record Scored(String kind, String slug, double score, int popularity, String reason) {}

    /** Weighted interests derived from bookings (3), saved items (2), browse events (1), and preferences. */
    private static final class TasteProfile {
        final Map<String, Homestay> stays;
        final Map<String, Tour> tours;
        final Map<String, TravelPackage> packages;
        final Set<String> seen = new HashSet<>();
        final Map<String, Double> neighborhoods = new HashMap<>();
        final Map<String, Double> places = new HashMap<>();
        final Map<String, Double> tags = new HashMap<>();
        final Map<String, Double> stayTypes = new HashMap<>();
        final Map<String, Double> regions = new HashMap<>();
        final Map<String, String> seenTitles = new HashMap<>();

        TasteProfile(Map<String, Homestay> stays, Map<String, Tour> tours, Map<String, TravelPackage> packages) {
            this.stays = stays;
            this.tours = tours;
            this.packages = packages;
        }

        void absorb(@Nullable String rawKind, @Nullable String rawSlug, double weight, boolean markSeen) {
            if (rawKind == null || rawSlug == null) return;
            String kind = rawKind.trim().toLowerCase(Locale.ROOT);
            String slug = rawSlug.trim();
            if (markSeen) seen.add(kind + ":" + slug);
            switch (kind) {
                case "homestay" -> {
                    Homestay stay = stays.get(slug);
                    if (stay == null) return;
                    if (markSeen && en(stay.title()) != null) seenTitles.put(kind + ":" + slug, en(stay.title()));
                    add(neighborhoods, en(stay.neighborhood()), weight);
                    add(places, en(stay.city()), weight);
                    add(stayTypes, AppService.resolvedStayType(stay), weight);
                    if (stay.tags() != null) stay.tags().forEach(tag -> add(tags, tag, weight));
                }
                case "tour" -> {
                    Tour tour = tours.get(slug);
                    if (tour == null) return;
                    if (markSeen && en(tour.title()) != null) seenTitles.put(kind + ":" + slug, en(tour.title()));
                    add(regions, en(tour.region()), weight);
                    add(places, tour.baseCity(), weight);
                }
                case "package" -> {
                    TravelPackage pkg = packages.get(slug);
                    if (pkg == null) return;
                    if (markSeen && en(pkg.title()) != null) seenTitles.put(kind + ":" + slug, en(pkg.title()));
                    add(regions, en(pkg.region()), weight);
                    if (pkg.items() != null) {
                        pkg.items().forEach(item -> absorb(item.kind(), item.slug(), weight * 0.5, false));
                    }
                }
                default -> {
                    // Unknown kinds carry no taste signal.
                }
            }
        }

        Scored scoreHomestay(Homestay stay, Map<String, Integer> popularity) {
            Best best = new Best();
            String neighborhood = en(stay.neighborhood());
            String city = en(stay.city());
            best.offer(weight(neighborhoods, neighborhood) * 1.5, "In " + neighborhood + ", like stays you picked");
            best.offer(weight(places, city), "More stays in " + city);
            if (stay.tags() != null) {
                for (String tag : stay.tags()) {
                    best.offer(weight(tags, tag) * 0.6, "Matches your interest in " + tag);
                }
            }
            best.offer(weight(stayTypes, AppService.resolvedStayType(stay)) * 0.4, "A " + AppService.resolvedStayType(stay) + " like ones you liked");
            return best.toScored("homestay", stay.slug(), popularity);
        }

        Scored scoreTour(Tour tour, Map<String, Integer> popularity) {
            Best best = new Best();
            String region = en(tour.region());
            best.offer(weight(regions, region) * 1.5, "Tour in " + region + ", where you're looking");
            best.offer(weight(places, tour.baseCity()), "Pairs well with your stay plans");
            return best.toScored("tour", tour.slug(), popularity);
        }

        Scored scorePackage(TravelPackage pkg, Map<String, Integer> popularity) {
            Best best = new Best();
            String region = en(pkg.region());
            best.offer(weight(regions, region) * 1.5, "Package covering " + region);
            if (pkg.items() != null) {
                for (PackageItem item : pkg.items()) {
                    String itemKey = item.kind() + ":" + item.slug();
                    String title = seenTitles.get(itemKey);
                    if (title != null) {
                        best.offer(4.0, "Includes " + title);
                        continue;
                    }
                    if ("homestay".equals(item.kind()) && stays.get(item.slug()) != null) {
                        Homestay stay = stays.get(item.slug());
                        best.offer(weight(neighborhoods, en(stay.neighborhood())) + weight(places, en(stay.city())) * 0.5,
                            "Bundles a stay in " + en(stay.city()));
                    } else if ("tour".equals(item.kind()) && tours.get(item.slug()) != null) {
                        Tour tour = tours.get(item.slug());
                        best.offer(weight(regions, en(tour.region())) * 0.8, "Bundles a tour in " + en(tour.region()));
                    }
                }
            }
            return best.toScored("package", pkg.slug(), popularity);
        }

        private static void add(Map<String, Double> bucket, @Nullable String raw, double weight) {
            String k = key(raw);
            if (!k.isEmpty()) bucket.merge(k, weight, Double::sum);
        }

        private static double weight(Map<String, Double> bucket, @Nullable String raw) {
            String k = key(raw);
            return k.isEmpty() ? 0 : bucket.getOrDefault(k, 0.0);
        }
    }

    /** Sums component scores and keeps the reason of the strongest one. */
    private static final class Best {
        double total;
        double top;
        String reason = "";

        void offer(double score, String why) {
            if (score <= 0) return;
            total += score;
            if (score > top) {
                top = score;
                reason = why;
            }
        }

        Scored toScored(String kind, String slug, Map<String, Integer> popularity) {
            return new Scored(kind, slug, total, popularity.getOrDefault(kind + ":" + slug, 0), reason);
        }
    }

    private String randomHex(int bytes) {
        byte[] buffer = new byte[bytes];
        secureRandom.nextBytes(buffer);
        return HexFormat.of().formatHex(buffer);
    }

    private static @Nullable String trimToNull(@Nullable String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
