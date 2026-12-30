package dev.tintwym.backend;

import java.util.Objects;
import java.util.Set;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/** Embedded Stripe Payment Element flow for deposits. */
@Service
public class StripeIntentService {
    private static final Set<String> REUSABLE = Set.of("requires_payment_method", "requires_confirmation", "requires_action");

    private final AppService appService;
    private final MemberService memberService;
    private final StripeDepositService stripe;
    private final MmqrService mmqrService;
    private final RateLimiter rateLimiter;

    public StripeIntentService(
        AppService appService,
        MemberService memberService,
        StripeDepositService stripe,
        MmqrService mmqrService,
        RateLimiter rateLimiter
    ) {
        this.appService = appService;
        this.memberService = memberService;
        this.stripe = stripe;
        this.mmqrService = mmqrService;
        this.rateLimiter = rateLimiter;
    }

    public StripeAdminStatus adminStatus() {
        return stripe.adminStatus();
    }

    public DepositIntentResponse start(String token, @Nullable String viewerUserId, String clientKey) {
        if (!stripe.cardCheckoutEnabled()) throw new ApiException(503, "Card payments are not configured");
        rateLimiter.check("deposit-intent:" + clientKey, 20, 60 * 60_000L);
        synchronized (appService) {
            BookingInquiry booking = appService.bookingByShareToken(token);
            appService.assertDepositPayable(booking);
            mmqrService.assertNotUnderReview(booking.id());
            String sessionId = booking.stripeCheckoutSessionId();
            if (sessionId != null && !sessionId.isBlank()) {
                String paid = stripe.paidCheckoutIntent(sessionId, booking.id());
                if (paid != null) {
                    markPaid(booking, paid);
                    throw new ApiException(409, "Deposit already paid");
                }
                stripe.retireCheckoutSession(sessionId, booking.id());
                booking = booking.withStripePayment(null, booking.stripePaymentIntentId(), null, booking.depositStatusOrNone());
                appService.saveBookingUpdate(booking);
            }
            int amountUsd = booking.depositAmountUsd() != null ? booking.depositAmountUsd() : stripe.defaultDepositUsd();
            String customerId = viewerUserId != null && viewerUserId.equals(booking.userId())
                ? memberService.savedCardCustomer(viewerUserId)
                : null;

            StripeDepositService.DepositIntent intent = null;
            String existingId = booking.stripePaymentIntentId();
            if (existingId != null && !existingId.isBlank()) {
                StripeDepositService.DepositIntent existing = stripe.retrieveDepositIntent(existingId);
                if ("succeeded".equals(existing.status())) {
                    markPaid(booking, existing.id());
                    throw new ApiException(409, "Deposit already paid");
                }
                if ("processing".equals(existing.status())) {
                    throw new ApiException(409, "Your payment is still processing");
                }
                if (REUSABLE.contains(existing.status())) {
                    if (existing.amountCents() == amountUsd * 100L && Objects.equals(existing.customerId(), customerId)) {
                        intent = existing;
                        if (!"pending".equals(booking.depositStatusOrNone())) {
                            appService.saveBookingUpdate(booking.withStripePayment(
                                booking.stripeCheckoutSessionId(), existing.id(), amountUsd, "pending"));
                        }
                    } else {
                        stripe.cancelDepositIntent(existing.id());
                    }
                }
            }
            if (intent == null) {
                intent = stripe.createDepositIntent(booking, amountUsd, customerId);
                if (intent.clientSecret().isBlank()) throw new ApiException(502, "Stripe payment incomplete");
                appService.saveBookingUpdate(booking.withStripePayment(
                    booking.stripeCheckoutSessionId(), intent.id(), amountUsd, "pending"));
            }

            String session = null;
            if (customerId != null) {
                try {
                    session = stripe.createCustomerSession(customerId);
                } catch (ApiException exception) {
                    System.err.println("[stripe] customer session failed: " + exception.getMessage());
                }
            }
            return new DepositIntentResponse(intent.clientSecret(), session, amountUsd);
        }
    }

    public DepositCheckoutResponse startCheckout(
        String token,
        @Nullable DepositCheckoutRequest body,
        @Nullable GuestUserRecord viewer,
        String clientKey
    ) {
        BookingInquiry booking = appService.bookingByShareToken(token);
        appService.assertDepositPayable(booking);
        mmqrService.assertNotUnderReview(booking.id());
        rateLimiter.check("deposit-checkout:" + clientKey, 20, 60 * 60_000L);
        // Shared quote links only expose saved cards to the signed-in owner.
        String customerId = viewer != null && appService.ownsBooking(viewer.id(), booking)
            ? memberService.checkoutCustomer(viewer)
            : null;
        synchronized (appService) {
            mmqrService.assertNotUnderReview(booking.id());
            return appService.startDepositCheckoutForShareToken(token, body, customerId);
        }
    }

    public DepositCheckoutResponse startCheckoutForUser(
        GuestUserRecord user,
        String bookingId,
        @Nullable DepositCheckoutRequest body
    ) {
        BookingInquiry booking = appService.bookingById(bookingId);
        if (!appService.ownsBooking(user.id(), booking)) throw new ApiException(403, "Not your inquiry");
        appService.assertDepositPayable(booking);
        mmqrService.assertNotUnderReview(bookingId);
        rateLimiter.check("deposit-checkout:" + user.id(), 20, 60 * 60_000L);
        String customerId = memberService.checkoutCustomer(user);
        synchronized (appService) {
            mmqrService.assertNotUnderReview(bookingId);
            return appService.startDepositCheckoutForUser(user.id(), bookingId, body, customerId);
        }
    }

    public void handleWebhook(String payload, @Nullable String signature) {
        String bookingId = appService.handleStripeWebhook(payload, signature);
        if (bookingId == null) return;
        try {
            BookingInquiry booking = appService.bookingById(bookingId);
            if ("paid".equals(booking.depositStatusOrNone())) memberService.recordCheckoutCard(booking);
        } catch (ApiException ignored) {
            // Unknown bookings are ignored by the webhook.
        }
    }

    public PublicGuestQuote sync(String token, String clientKey) {
        BookingInquiry found = appService.bookingByShareToken(token);
        if (!stripe.stripeEnabled() || !"pending".equals(found.depositStatusOrNone())) {
            return appService.publicGuestQuote(token);
        }
        rateLimiter.check("deposit-sync:" + clientKey, 60, 60 * 60_000L);
        PublicGuestQuote quote = syncLocked(found.id(), token);
        if ("paid".equals(quote.depositStatus())) {
            // The quote can also show "paid" for ledger payments, which have no card behind them.
            BookingInquiry booking = appService.bookingById(found.id());
            if ("paid".equals(booking.depositStatusOrNone())) memberService.recordCheckoutCard(booking);
        }
        return quote;
    }

    /** Status of the booking's Checkout Session after a redirect back from Stripe. */
    public String checkoutStatus(String token, String clientKey) {
        BookingInquiry booking = appService.bookingByShareToken(token);
        if ("paid".equals(booking.depositStatusOrNone())) return "complete";
        String sessionId = booking.stripeCheckoutSessionId();
        if (!stripe.stripeEnabled() || sessionId == null || sessionId.isBlank()) return "open";
        rateLimiter.check("deposit-status:" + clientKey, 60, 60 * 60_000L);
        return stripe.checkoutSessionStatus(sessionId, booking.id());
    }

    private PublicGuestQuote syncLocked(String bookingId, String token) {
        synchronized (appService) {
            BookingInquiry booking = appService.bookingById(bookingId);
            if ("pending".equals(booking.depositStatusOrNone())) {
                String intentId = booking.stripePaymentIntentId();
                if (intentId != null && !intentId.isBlank()) {
                    StripeDepositService.DepositIntent intent = stripe.retrieveDepositIntent(intentId);
                    if ("succeeded".equals(intent.status()) && booking.id().equals(intent.bookingId())) {
                        markPaid(booking, intent.id());
                        return appService.publicGuestQuote(token);
                    }
                }
                String sessionId = booking.stripeCheckoutSessionId();
                if (sessionId != null && !sessionId.isBlank()) {
                    String paid = stripe.paidCheckoutIntent(sessionId, booking.id());
                    if (paid != null) markPaid(booking, paid);
                }
            }
            return appService.publicGuestQuote(token);
        }
    }

    public ShareLinkResponse depositLink(String userId, String bookingId) {
        synchronized (appService) {
            BookingInquiry booking = appService.bookingById(bookingId);
            if (!appService.ownsBooking(userId, booking)) throw new ApiException(403, "Not your inquiry");
            appService.assertDepositPayable(booking);
            return appService.ensureBookingGuestShare(bookingId);
        }
    }

    private void markPaid(BookingInquiry booking, String intentId) {
        appService.saveBookingUpdate(booking.withStripePayment(
            booking.stripeCheckoutSessionId(), intentId, booking.depositAmountUsd(), "paid"));
    }
}
