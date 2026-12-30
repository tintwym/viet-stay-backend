package dev.tintwym.backend;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ApiController {
    private final AppService appService;
    private final MemberService memberService;
    private final MmqrService mmqrService;
    private final StripeIntentService stripeIntentService;
    private final GeminiFaqAssistant faqAssistant;

    @org.springframework.beans.factory.annotation.Autowired
    private AdminStore adminStore;

    public ApiController(
        AppService appService,
        MemberService memberService,
        MmqrService mmqrService,
        StripeIntentService stripeIntentService,
        GeminiFaqAssistant faqAssistant
    ) {
        this.appService = appService;
        this.memberService = memberService;
        this.mmqrService = mmqrService;
        this.stripeIntentService = stripeIntentService;
        this.faqAssistant = faqAssistant;
    }

    @GetMapping("/health")
    public HealthResponse health() {
        return appService.health();
    }

    @GetMapping("/tours")
    public List<Tour> tours() {
        return AdminRules.publicList(adminStore, appService.tours(), t -> "tour:" + t.slug());
    }

    @GetMapping("/tours/{slug}")
    public Tour tour(@PathVariable String slug) {
        Tour tour = appService.getTour(slug);
        if (tour == null || !AdminRules.visible(adminStore, "tour:" + slug)) {
            throw new ApiException(404, "Tour not found");
        }
        return tour;
    }

    @GetMapping("/tours/{slug}/departures")
    public List<TourDeparturePublic> tourDepartures(@PathVariable String slug) {
        return appService.publicTourDepartures(slug);
    }

    @GetMapping("/tours/departures/upcoming")
    public List<TourUpcomingDeparture> upcomingTourDepartures() {
        return appService.publicUpcomingTourDepartures();
    }

    @GetMapping("/alerts")
    public List<AppAlert> alerts(
        @RequestParam(required = false) String from,
        @RequestParam(required = false) String to
    ) {
        return appService.publicAlerts(from, to);
    }

    @GetMapping("/homestays")
    public List<Homestay> homestays(
        @RequestParam(required = false) Integer guests,
        @RequestParam(required = false) Integer minPrice,
        @RequestParam(required = false) Integer maxPrice,
        @RequestParam(required = false) String neighborhood,
        @RequestParam(required = false) String tag,
        @RequestParam(required = false) String q,
        @RequestParam(required = false) String checkIn,
        @RequestParam(required = false) String checkOut,
        @RequestParam(required = false) String stayType
    ) {
        return AdminRules.publicList(adminStore, appService.publicHomestays(
            guests, minPrice, maxPrice, neighborhood, tag, q, checkIn, checkOut, stayType
        ), h -> "homestay:" + h.slug());
    }

    @GetMapping("/homestays/{slug}")
    public Homestay homestay(@PathVariable String slug) {
        Homestay stay = appService.publicHomestay(slug);
        if (stay == null || !AdminRules.visible(adminStore, "homestay:" + slug)) {
            throw new ApiException(404, "Homestay not found");
        }
        return stay;
    }

    @GetMapping("/packages")
    public List<TravelPackage> packages() {
        return AdminRules.publicList(adminStore, appService.packages(), p -> "package:" + p.slug());
    }

    @GetMapping("/packages/{slug}")
    public TravelPackage travelPackage(@PathVariable String slug) {
        TravelPackage pkg = appService.getPackage(slug);
        if (pkg == null || !AdminRules.visible(adminStore, "package:" + slug)) {
            throw new ApiException(404, "Package not found");
        }
        return pkg;
    }

    @GetMapping("/homestays/{slug}/availability")
    public Availability homestayAvailability(@PathVariable String slug) {
        return appService.availability(slug);
    }

    @GetMapping("/homestays/{slug}/reviews")
    public List<Review> homestayReviews(@PathVariable String slug) {
        return appService.reviews(slug);
    }

    @GetMapping("/booking-targets")
    public List<BookingTarget> bookingTargets() {
        return appService.bookingTargets().stream().filter(t -> AdminRules.visible(adminStore, t.value())).toList();
    }

    @PostMapping("/bookings")
    public Map<String, Object> createBooking(
        @Valid @RequestBody BookingRequest request,
        HttpServletRequest http,
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        BookingInquiry inquiry = appService.createBooking(
            request,
            clientKey(http),
            authorization,
            SessionCookies.readGuest(http)
        );
        return Map.of(
            "ok", true,
            "inquiry", Map.of("id", inquiry.id(), "createdAt", inquiry.createdAt())
        );
    }

    @PostMapping("/ai/trip-plan")
    public TripPlanResponse createTripPlan(
        @Valid @RequestBody TripPlanRequest request,
        HttpServletRequest http,
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        appService.checkTripPlanRate(tripPlanRateKey(http, authorization));
        return appService.createTripPlan(request, authorization, SessionCookies.readGuest(http));
    }

    @PostMapping("/ai/faq")
    public FaqResponse faq(
        @Valid @RequestBody FaqRequest request,
        HttpServletRequest http,
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        appService.checkFaqRate(tripPlanRateKey(http, authorization));
        return faqAssistant.answer(request);
    }

    @PostMapping("/ai/catalog-search")
    public CatalogSearchResponse catalogSearch(
        @Valid @RequestBody CatalogSearchRequest request,
        HttpServletRequest http,
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        appService.checkCatalogSearchRate(tripPlanRateKey(http, authorization));
        return appService.interpretCatalogSearch(request);
    }

    @GetMapping("/share/plan/{token}")
    public TripPlanResponse publicTripPlan(@PathVariable String token) {
        return appService.publicTripPlan(token);
    }

    @GetMapping("/share/quote/{token}")
    public PublicGuestQuote publicGuestQuote(@PathVariable String token) {
        return appService.publicGuestQuote(token);
    }

    @GetMapping("/deposit/config")
    public DepositPublicConfig depositConfig() {
        return appService.depositPublicConfig();
    }

    @PostMapping("/share/quote/{token}/deposit-checkout")
    public DepositCheckoutResponse shareQuoteDepositCheckout(
        @PathVariable String token,
        @RequestBody(required = false) DepositCheckoutRequest body,
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord viewer = null;
        try {
            viewer = requireGuest(http, authorization);
        } catch (ApiException ignored) {
            // Anonymous quote viewers pay without saved cards.
        }
        return stripeIntentService.startCheckout(token, body, viewer, clientKey(http));
    }

    @PostMapping("/share/quote/{token}/deposit-intent")
    public DepositIntentResponse shareQuoteDepositIntent(
        @PathVariable String token,
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        String viewer = null;
        try {
            viewer = requireGuest(http, authorization).id();
        } catch (ApiException ignored) {
            // Anonymous quote viewers pay without saved cards.
        }
        return stripeIntentService.start(token, viewer, clientKey(http));
    }

    @PostMapping("/share/quote/{token}/deposit-sync")
    public PublicGuestQuote shareQuoteDepositSync(@PathVariable String token, HttpServletRequest http) {
        return stripeIntentService.sync(token, clientKey(http));
    }

    @GetMapping("/share/quote/{token}/deposit-status")
    public Map<String, String> shareQuoteDepositStatus(@PathVariable String token, HttpServletRequest http) {
        return Map.of("status", stripeIntentService.checkoutStatus(token, clientKey(http)));
    }

    @PostMapping("/me/bookings/{id}/deposit-link")
    public ShareLinkResponse myBookingDepositLink(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @PathVariable String id
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return stripeIntentService.depositLink(user.id(), id);
    }

    @GetMapping("/admin/stripe/status")
    public StripeAdminStatus adminStripeStatus(
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        appService.requireAdmin(authorization);
        return stripeIntentService.adminStatus();
    }

    @GetMapping("/share/quote/{token}/mmqr")
    public MmqrGuestView shareQuoteMmqr(@PathVariable String token) {
        return mmqrService.guestView(token);
    }

    @PostMapping("/share/quote/{token}/mmqr/proof")
    public MmqrGuestView shareQuoteMmqrProof(
        @PathVariable String token,
        @Valid @RequestBody MmqrProofRequest body,
        HttpServletRequest http
    ) {
        return mmqrService.submitProof(token, clientKey(http), body);
    }

    @PostMapping("/webhooks/stripe")
    public Map<String, Boolean> stripeWebhook(
        @RequestBody String payload,
        @RequestHeader(value = "Stripe-Signature", required = false) String signature
    ) {
        stripeIntentService.handleWebhook(payload, signature);
        return Map.of("ok", true);
    }

    @PostMapping("/auth/register")
    public GuestAuthResponse register(
        @Valid @RequestBody GuestRegisterRequest request,
        HttpServletRequest http,
        HttpServletResponse response
    ) {
        appService.checkLoginRate(clientKey(http));
        GuestAuthResponse auth = appService.accounts().register(request);
        SessionCookies.writeGuest(response, auth.token());
        return auth;
    }

    @PostMapping("/auth/login")
    public GuestAuthResponse guestLogin(
        @Valid @RequestBody GuestLoginRequest request,
        HttpServletRequest http,
        HttpServletResponse response
    ) {
        appService.checkLoginRate(clientKey(http));
        GuestAuthResponse auth = appService.accounts().login(request);
        SessionCookies.writeGuest(response, auth.token());
        return auth;
    }

    @PostMapping("/auth/logout")
    public Map<String, Boolean> guestLogout(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        HttpServletResponse response
    ) {
        appService.accounts().logout(authorization, SessionCookies.readGuest(http));
        SessionCookies.clearGuest(response);
        return Map.of("ok", true);
    }

    @GetMapping("/auth/me")
    public GuestProfile me(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        return appService.accounts().profile(requireGuest(http, authorization));
    }

    @GetMapping("/me/bookings")
    public List<GuestBookingView> myBookings(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.guestBookingsForUser(user.id());
    }

    @PostMapping("/me/bookings/{id}/share")
    public ShareLinkResponse shareMyBooking(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @PathVariable String id
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.shareBookingForUser(user.id(), id);
    }

    @PostMapping("/me/bookings/{id}/cancel")
    public GuestBookingView cancelMyBooking(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @PathVariable String id
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return memberService.cancelBookingForUser(user.id(), id);
    }

    @PostMapping("/me/bookings/{id}/deposit-checkout")
    public DepositCheckoutResponse myBookingDepositCheckout(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @PathVariable String id,
        @RequestBody(required = false) DepositCheckoutRequest body
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return stripeIntentService.startCheckoutForUser(user, id, body);
    }

    @PostMapping("/me/bookings/{id}/review")
    public GuestBookingReviewResponse submitBookingReview(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @PathVariable String id,
        @Valid @RequestBody GuestBookingReviewRequest request
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.submitGuestBookingReview(user, id, request);
    }

    @GetMapping("/me/trip-plans")
    public List<TripPlanResponse> myTripPlans(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.tripPlansForUser(user.id());
    }

    @PostMapping("/me/trip-plans/{id}/share")
    public ShareLinkResponse shareMyTripPlan(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @PathVariable String id
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.shareTripPlan(user.id(), id);
    }

    @PostMapping("/auth/verify-email/request")
    public Map<String, Boolean> requestVerifyEmail(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        appService.accounts().requestEmailVerification(user);
        return Map.of("ok", true);
    }

    @PostMapping("/auth/verify-email/confirm")
    public VerifyEmailConfirmResponse confirmVerifyEmail(@RequestBody Map<String, String> body) {
        String token = body == null ? null : body.get("token");
        return appService.accounts().confirmEmailVerification(token);
    }

    @PostMapping("/auth/forgot-password")
    public Map<String, Boolean> forgotPassword(
        @Valid @RequestBody GuestForgotPasswordRequest request,
        HttpServletRequest http
    ) {
        appService.checkLoginRate(clientKey(http));
        appService.accounts().requestPasswordReset(request.email());
        return Map.of("ok", true);
    }

    @PostMapping("/auth/reset-password")
    public Map<String, Boolean> resetPassword(
        @Valid @RequestBody GuestResetPasswordRequest request,
        HttpServletRequest http
    ) {
        appService.checkLoginRate(clientKey(http));
        appService.accounts().resetPassword(request.token(), request.password());
        return Map.of("ok", true);
    }

    @GetMapping("/me/ledger")
    public List<PointLedgerEntry> myLedger(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().ledgerFor(user.id());
    }

    @GetMapping("/me/redemptions")
    public List<Redemption> myRedemptions(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().listRedemptionsForUser(user.id());
    }

    @PostMapping("/me/redeem")
    public Redemption redeem(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @Valid @RequestBody RedeemRequestBody body
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().requestRedeem(user, body);
    }

    @GetMapping("/me/saved")
    public List<SavedItem> mySaved(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().getSaved(user.id());
    }

    @PutMapping("/me/saved")
    public List<SavedItem> putSaved(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @Valid @RequestBody SavedItemsRequest body
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().putSaved(user.id(), body.items());
    }

    @PostMapping("/me/saved/share")
    public ShareLinkResponse shareMySaved(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().shareSaved(user);
    }

    @GetMapping("/share/saved/{token}")
    public PublicSavedShare publicSavedShare(@PathVariable String token) {
        return appService.accounts().publicSavedShare(token);
    }

    @GetMapping("/me/travelers")
    public List<GuestTraveler> myTravelers(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().listTravelers(user.id());
    }

    @PostMapping("/me/travelers")
    public GuestTraveler addTraveler(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @Valid @RequestBody GuestTravelerRequest body
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().addTraveler(user.id(), body);
    }

    @PatchMapping("/me/travelers/{id}")
    public GuestTraveler updateTraveler(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @PathVariable String id,
        @Valid @RequestBody GuestTravelerRequest body
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().updateTraveler(user.id(), id, body);
    }

    @DeleteMapping("/me/travelers/{id}")
    public Map<String, Boolean> deleteTraveler(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @PathVariable String id
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        appService.accounts().deleteTraveler(user.id(), id);
        return Map.of("ok", true);
    }

    @GetMapping("/me/promos")
    public List<Map<String, Object>> myPromos(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().listPromoClaims(user.id()).stream().map(appService.accounts()::promoClaimView).toList();
    }

    @PostMapping("/me/promos")
    public Map<String, Object> claimPromo(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @Valid @RequestBody ClaimPromoRequest body
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().promoClaimView(appService.accounts().claimPromo(user.id(), body.code()));
    }

    @GetMapping("/me/price-alerts")
    public List<PriceAlert> myPriceAlerts(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().listPriceAlerts(user.id());
    }

    @PostMapping("/me/price-alerts")
    public PriceAlert addPriceAlert(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @Valid @RequestBody PriceAlertRequest body
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        appService.requireCatalogItem(body.kind(), body.slug());
        return appService.accounts().addPriceAlert(user, body);
    }

    @DeleteMapping("/me/price-alerts/{id}")
    public Map<String, Boolean> deletePriceAlert(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @PathVariable String id
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        appService.accounts().deletePriceAlert(user.id(), id);
        return Map.of("ok", true);
    }

    @GetMapping("/me/loyalty")
    public LoyaltyStatus myLoyalty(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().loyalty(user.id());
    }

    @GetMapping("/me/credits")
    public List<PaymentCredit> myCredits(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return memberService.creditsForUser(user.id());
    }

    @PostMapping("/me/billing/setup-intent")
    public BillingSetupIntentResponse billingSetupIntent(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return memberService.createSetupIntent(user);
    }

    @GetMapping("/me/billing/methods")
    public List<BillingMethod> billingMethods(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return memberService.billingMethods(user.id());
    }

    @PostMapping("/me/billing/methods/confirm")
    public BillingMethod confirmBillingMethod(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @Valid @RequestBody BillingConfirmRequest body
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return memberService.confirmBillingMethod(user, body.paymentMethodId());
    }

    @DeleteMapping("/me/billing/methods/{id}")
    public Map<String, Boolean> deleteBillingMethod(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @PathVariable String id
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        memberService.deleteBillingMethod(user.id(), id);
        return Map.of("ok", true);
    }

    @GetMapping("/me/bookings/{id}/messages")
    public List<InquiryMessage> myBookingMessages(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @PathVariable String id
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return memberService.guestMessages(user, id);
    }

    @PostMapping("/me/bookings/{id}/messages")
    public InquiryMessage postMyBookingMessage(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @PathVariable String id,
        @Valid @RequestBody InquiryMessageRequest body
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return memberService.postGuestMessage(user, id, body.body());
    }

    @GetMapping("/me/browse")
    public List<BrowseEvent> myBrowse(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return memberService.recentBrowse(user.id());
    }

    @PostMapping("/me/browse")
    public BrowseEvent recordBrowse(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @Valid @RequestBody BrowseEventRequest body
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return memberService.recordBrowse(user, body);
    }

    @GetMapping("/me/recommendations")
    public RecommendationsResponse myRecommendations(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return memberService.recommendations(user);
    }

    @GetMapping("/me/preferences")
    public GuestPreferences myPreferences(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().preferences(user.id());
    }

    @PutMapping("/me/preferences")
    public GuestPreferences putPreferences(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        HttpServletRequest http,
        @Valid @RequestBody GuestPreferencesRequest body
    ) {
        GuestUserRecord user = requireGuest(http, authorization);
        return appService.accounts().savePreferences(user.id(), body);
    }

    @PostMapping("/admin/login")
    public AdminLoginResponse adminLogin(@Valid @RequestBody AdminLoginRequest request, HttpServletRequest http) {
        appService.checkAdminLoginRate(clientKey(http));
        return appService.login(request.email(), request.password());
    }

    @GetMapping("/admin/bookings")
    public List<BookingInquiry> adminBookings(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.requireAdmin(authorization);
        return appService.bookings();
    }

    @GetMapping("/admin/analytics")
    public AdminAnalyticsResponse adminAnalytics(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @RequestParam(value = "from", required = false) String from,
        @RequestParam(value = "to", required = false) String to
    ) {
        appService.requireAdmin(authorization);
        return appService.adminAnalytics(from, to);
    }

    @GetMapping("/admin/overview")
    public AdminOverviewResponse adminOverview(
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        appService.requireAdmin(authorization);
        return appService.adminOverview();
    }

    @PostMapping("/admin/bookings")
    public BookingInquiry createAdminBooking(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody AdminCreateBookingRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.createAdminBooking(actor, request);
    }

    @PatchMapping("/admin/bookings/{id}")
    public BookingInquiry updateBookingStatus(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody BookingStatusRequest request
    ) {
        AdminContext actor = appService.requireAdmin(authorization);
        if ("viewer".equals(actor.role())) {
            throw new ApiException(403, "Read-only admin role");
        }
        boolean wasRequested = Boolean.TRUE.equals(request.depositRequested())
            && appService.bookingById(id).isDepositRequested();
        BookingInquiry updated = appService.updateBookingStatus(
            actor,
            id,
            request.status(),
            request.hostItineraryNotes(),
            request.replyChannel(),
            request.confirmable(),
            request.depositRequested(),
            request.roomId(),
            request.guideId(),
            request.vehicleId()
        );
        if (Boolean.TRUE.equals(request.depositRequested()) && !wasRequested) {
            try {
                return mmqrService.onDepositRequested(updated);
            } catch (ApiException exception) {
                System.err.println("[mmqr] could not prepare deposit: " + exception.getMessage());
            }
        }
        return updated;
    }

    @GetMapping("/admin/mmqr/settings")
    public MmqrSettings adminMmqrSettings(
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        appService.requireAdmin(authorization);
        return mmqrService.settings();
    }

    @PutMapping("/admin/mmqr/settings")
    public MmqrSettings updateAdminMmqrSettings(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody MmqrSettings body
    ) {
        return mmqrService.updateSettings(requireMutation(authorization), body);
    }

    @GetMapping("/admin/mmqr/payments")
    public List<MmqrPayment> adminMmqrPayments(
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        appService.requireAdmin(authorization);
        return mmqrService.listPayments();
    }

    @GetMapping("/admin/bookings/{id}/mmqr")
    public MmqrAdminView adminBookingMmqr(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        appService.requireAdmin(authorization);
        return mmqrService.adminView(id);
    }

    @PutMapping("/admin/bookings/{id}/mmqr")
    public MmqrAdminView setAdminBookingMmqr(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody MmqrAmountRequest body
    ) {
        return mmqrService.setAmount(requireMutation(authorization), id, body.amountMmk());
    }

    @PostMapping("/admin/bookings/{id}/mmqr/review")
    public MmqrAdminView reviewAdminBookingMmqr(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody MmqrReviewRequest body
    ) {
        return mmqrService.review(requireMutation(authorization), id, body);
    }

    @PatchMapping("/admin/bookings/{id}/assignment")
    public BookingInquiry updateBookingAssignment(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody BookingAssignmentRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.updateBookingAssignment(actor, id, request);
    }

    @PostMapping("/admin/bookings/{id}/guest-share")
    public ShareLinkResponse adminBookingGuestShare(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        appService.requireAdminMutation(authorization);
        return appService.ensureBookingGuestShare(id);
    }

    @PostMapping("/admin/bookings/{id}/credit")
    public PaymentCredit issueBookingCredit(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody AdminCreditRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return memberService.issueCredit(actor, id, request);
    }

    @GetMapping("/admin/credits")
    public List<PaymentCredit> adminCredits(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.requireAdmin(authorization);
        return memberService.recentCredits();
    }

    @PatchMapping("/admin/credits/{id}")
    public PaymentCredit updateCreditStatus(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody AdminCreditStatusRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return memberService.updateCreditStatus(actor, id, request.status());
    }

    @GetMapping("/admin/bookings/{id}/messages")
    public List<InquiryMessage> adminBookingMessages(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        appService.requireAdmin(authorization);
        return memberService.adminMessages(id);
    }

    @PostMapping("/admin/bookings/{id}/messages")
    public InquiryMessage postAdminBookingMessage(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody InquiryMessageRequest body
    ) {
        AdminContext actor = requireMutation(authorization);
        return memberService.postAdminMessage(actor, id, body.body());
    }

    @DeleteMapping("/admin/bookings/{id}")
    public Map<String, Boolean> deleteBooking(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        appService.requireAdminMutation(authorization);
        appService.deleteBooking(id);
        appService.recordAudit(appService.requireAdmin(authorization), "booking.delete", "booking", id);
        mmqrService.deleteForBooking(id);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/trip-plans")
    public List<TripPlanResponse> adminTripPlans(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.requireAdmin(authorization);
        return appService.tripPlans();
    }

    @GetMapping("/admin/notify-channels")
    public Map<String, Boolean> adminNotifyChannels(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.requireAdmin(authorization);
        return appService.notifyChannels();
    }

    @GetMapping("/admin/guests")
    public List<GuestProfile> adminGuests(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.requireAdmin(authorization);
        return appService.accounts().listGuests();
    }

    @PostMapping("/admin/guests/{id}/points")
    public GuestProfile adjustGuestPoints(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody PointsAdjustRequest request
    ) {
        AdminContext actor = appService.requireAdmin(authorization);
        if (!"owner".equals(actor.role())) {
            throw new ApiException(403, "Owner role required");
        }
        appService.accounts().adjustPoints(id, request.delta(), request.reason());
        appService.recordAudit(actor, "guest.points", "guest", id, "delta=" + request.delta());
        GuestUserRecord user = appService.accounts().findUserById(id);
        if (user == null) throw new ApiException(404, "Guest not found");
        return appService.accounts().profile(user);
    }

    @GetMapping("/admin/audit-log")
    public List<AdminAuditEntry> adminAuditLog(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @RequestParam(defaultValue = "50") int limit
    ) {
        appService.requireAdmin(authorization);
        return appService.auditLog(limit);
    }

    @GetMapping("/admin/redemptions")
    public List<Redemption> adminRedemptions(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.requireAdmin(authorization);
        return appService.accounts().listRedemptions();
    }

    @PatchMapping("/admin/redemptions/{id}")
    public Redemption updateRedemption(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody RedemptionStatusRequest request
    ) {
        appService.requireAdminMutation(authorization);
        Redemption updated = appService.accounts().updateRedemption(id, request.status(), request.discountUsd());
        appService.recordAudit(appService.requireAdmin(authorization), "redemption.update", "redemption", id, request.status());
        return updated;
    }

    @GetMapping("/admin/promos")
    public List<PromoCode> adminPromos(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.requireAdmin(authorization);
        return appService.accounts().listPromoCodes();
    }

    @PostMapping("/admin/promos")
    public PromoCode createPromo(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody PromoCodeCreateRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        PromoCode promo = appService.accounts().createPromoCode(request);
        appService.recordAudit(actor, "promo.create", "promo", promo.id(), promo.code());
        return promo;
    }

    @PatchMapping("/admin/promos/{id}")
    public PromoCode updatePromo(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody PromoCodeUpdateRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        PromoCode promo = appService.accounts().updatePromoCode(id, request);
        appService.recordAudit(actor, "promo.update", "promo", promo.id(), promo.code());
        return promo;
    }

    @DeleteMapping("/admin/promos/{id}")
    public Map<String, Boolean> deletePromo(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.accounts().deletePromoCode(id);
        appService.recordAudit(actor, "promo.delete", "promo", id);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/price-alerts")
    public List<PriceAlert> adminPriceAlerts(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.requireAdmin(authorization);
        return appService.accounts().listAllPriceAlerts();
    }

    @GetMapping("/admin/calendar-blocks")
    public List<CalendarBlock> adminCalendarBlocks(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @RequestParam(required = false) String slug
    ) {
        appService.requireAdmin(authorization);
        return appService.listCalendarBlocks(slug);
    }

    @PostMapping("/admin/calendar-blocks")
    public CalendarBlock createCalendarBlock(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody CalendarBlockRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.createCalendarBlock(actor, request);
    }

    @PatchMapping("/admin/calendar-blocks/{id}")
    public CalendarBlock updateCalendarBlock(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody CalendarBlockRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.updateCalendarBlock(actor, id, request);
    }

    @DeleteMapping("/admin/calendar-blocks/{id}")
    public Map<String, Boolean> deleteCalendarBlock(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.deleteCalendarBlock(actor, id);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/alerts")
    public List<AppAlert> adminAlerts(
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        appService.requireAdmin(authorization);
        return appService.listAppAlertsAdmin();
    }

    @PostMapping("/admin/alerts")
    public AppAlert createAlert(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody AppAlertRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.createAppAlert(actor, request);
    }

    @PatchMapping("/admin/alerts/{id}")
    public AppAlert updateAlert(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody AppAlertRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.updateAppAlert(actor, id, request);
    }

    @DeleteMapping("/admin/alerts/{id}")
    public Map<String, Boolean> deleteAlert(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.deleteAppAlert(actor, id);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/tour-departures")
    public List<TourDepartureAdmin> adminTourDepartures(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @RequestParam(required = false) String tourSlug,
        @RequestParam(defaultValue = "false") boolean includePast
    ) {
        appService.requireAdmin(authorization);
        return appService.listTourDeparturesAdmin(tourSlug, includePast);
    }

    @PostMapping("/admin/tour-departures")
    public TourDepartureAdmin createTourDeparture(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody TourDepartureRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.createTourDeparture(actor, request);
    }

    @PatchMapping("/admin/tour-departures/{id}")
    public TourDepartureAdmin updateTourDeparture(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody TourDepartureRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.updateTourDeparture(actor, id, request);
    }

    @DeleteMapping("/admin/tour-departures/{id}")
    public Map<String, Boolean> deleteTourDeparture(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.deleteTourDeparture(actor, id);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/stay-reviews")
    public List<AdminStayReview> adminStayReviews(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @RequestParam(required = false) String slug
    ) {
        appService.requireAdmin(authorization);
        return appService.listStayReviewsAdmin(slug);
    }

    @PostMapping("/admin/stay-reviews")
    public ModeratedStayReview createStayReview(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody StayReviewUpsertRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.createStayReview(actor, request);
    }

    @PatchMapping("/admin/stay-reviews/{id}")
    public ModeratedStayReview updateStayReview(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody StayReviewUpsertRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.updateStayReview(actor, id, request);
    }

    @PatchMapping("/admin/stay-reviews/{id}/published")
    public ModeratedStayReview publishStayReview(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody StayReviewPublishRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.setStayReviewPublished(actor, id, request.published());
    }

    @DeleteMapping("/admin/stay-reviews/{id}")
    public Map<String, Boolean> deleteStayReview(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.deleteStayReview(actor, id);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/users")
    public List<AdminUserPublic> adminUsers(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.requireAdmin(authorization);
        return appService.accounts().listAdminUsers();
    }

    @PostMapping("/admin/users")
    public AdminUserPublic createAdminUser(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody AdminUserCreateRequest request
    ) {
        appService.requireAdminOwner(authorization);
        AdminUserPublic created = appService.accounts().createAdminUser(request);
        appService.recordAudit(appService.requireAdmin(authorization), "admin.create", "admin", created.id(), created.email() + " " + created.role());
        return created;
    }

    @PutMapping("/admin/catalog/tours/{slug}")
    public Tour upsertTour(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String slug,
        @Valid @RequestBody Tour tour
    ) {
        AdminContext actor = requireMutation(authorization);
        if (!slug.equals(tour.slug())) throw new ApiException(400, "Slug mismatch");
        return appService.upsertTour(actor, tour);
    }

    @DeleteMapping("/admin/catalog/tours/{slug}")
    public Map<String, Boolean> deleteTour(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String slug
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.deleteTour(actor, slug);
        return Map.of("ok", true);
    }

    @PutMapping("/admin/catalog/homestays/{slug}")
    public Homestay upsertHomestay(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String slug,
        @Valid @RequestBody Homestay stay
    ) {
        AdminContext actor = requireMutation(authorization);
        if (!slug.equals(stay.slug())) throw new ApiException(400, "Slug mismatch");
        return appService.upsertHomestay(actor, stay);
    }

    @DeleteMapping("/admin/catalog/homestays/{slug}")
    public Map<String, Boolean> deleteHomestay(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String slug
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.deleteHomestay(actor, slug);
        return Map.of("ok", true);
    }

    @PutMapping("/admin/catalog/packages/{slug}")
    public TravelPackage upsertPackage(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String slug,
        @Valid @RequestBody TravelPackage travelPackage
    ) {
        AdminContext actor = requireMutation(authorization);
        if (!slug.equals(travelPackage.slug())) throw new ApiException(400, "Slug mismatch");
        return appService.upsertPackage(actor, travelPackage);
    }

    @DeleteMapping("/admin/catalog/packages/{slug}")
    public Map<String, Boolean> deletePackage(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String slug
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.deletePackage(actor, slug);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/rooms")
    public List<StayRoom> adminRooms(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @RequestParam(required = false) String staySlug
    ) {
        appService.requireAdmin(authorization);
        return appService.listStayRoomsAdmin(staySlug);
    }

    @PostMapping("/admin/rooms")
    public StayRoom createRoom(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody StayRoomRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.createStayRoom(actor, request);
    }

    @PatchMapping("/admin/rooms/{id}")
    public StayRoom updateRoom(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody StayRoomRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.updateStayRoom(actor, id, request);
    }

    @DeleteMapping("/admin/rooms/{id}")
    public Map<String, Boolean> deleteRoom(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.deleteStayRoom(actor, id);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/guides")
    public List<TourGuide> adminGuides(
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        appService.requireAdmin(authorization);
        return appService.listTourGuidesAdmin();
    }

    @PostMapping("/admin/guides")
    public TourGuide createGuide(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody TourGuideRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.createTourGuide(actor, request);
    }

    @PatchMapping("/admin/guides/{id}")
    public TourGuide updateGuide(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody TourGuideRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.updateTourGuide(actor, id, request);
    }

    @DeleteMapping("/admin/guides/{id}")
    public Map<String, Boolean> deleteGuide(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.deleteTourGuide(actor, id);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/transport")
    public List<TransportVehicle> adminTransport(
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        appService.requireAdmin(authorization);
        return appService.listTransportVehiclesAdmin();
    }

    @PostMapping("/admin/transport")
    public TransportVehicle createTransport(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody TransportVehicleRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.createTransportVehicle(actor, request);
    }

    @PatchMapping("/admin/transport/{id}")
    public TransportVehicle updateTransport(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody TransportVehicleRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.updateTransportVehicle(actor, id, request);
    }

    @DeleteMapping("/admin/transport/{id}")
    public Map<String, Boolean> deleteTransport(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.deleteTransportVehicle(actor, id);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/expenses")
    public List<FinanceExpense> adminExpenses(
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        appService.requireAdmin(authorization);
        return appService.listFinanceExpensesAdmin();
    }

    @PostMapping("/admin/expenses")
    public FinanceExpense createExpense(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody FinanceExpenseRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.createFinanceExpense(actor, request);
    }

    @PatchMapping("/admin/expenses/{id}")
    public FinanceExpense updateExpense(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody FinanceExpenseRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.updateFinanceExpense(actor, id, request);
    }

    @DeleteMapping("/admin/expenses/{id}")
    public Map<String, Boolean> deleteExpense(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.deleteFinanceExpense(actor, id);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/support-tickets")
    public List<SupportTicket> adminSupportTickets(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @RequestParam(required = false) String status
    ) {
        appService.requireAdmin(authorization);
        return appService.listSupportTicketsAdmin(status);
    }

    @PostMapping("/admin/support-tickets")
    public SupportTicket createSupportTicket(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody SupportTicketRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.createSupportTicket(actor, request);
    }

    @PatchMapping("/admin/support-tickets/{id}")
    public SupportTicket updateSupportTicket(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody SupportTicketRequest request
    ) {
        AdminContext actor = requireMutation(authorization);
        return appService.updateSupportTicket(actor, id, request);
    }

    @DeleteMapping("/admin/support-tickets/{id}")
    public Map<String, Boolean> deleteSupportTicket(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        AdminContext actor = requireMutation(authorization);
        appService.deleteSupportTicket(actor, id);
        return Map.of("ok", true);
    }

    private GuestUserRecord requireGuest(HttpServletRequest http, String authorization) {
        return appService.accounts().requireGuest(authorization, SessionCookies.readGuest(http));
    }

    private AdminContext requireMutation(String authorization) {
        AdminContext context = appService.requireAdmin(authorization);
        if ("viewer".equals(context.role())) {
            throw new ApiException(403, "Read-only admin role");
        }
        return context;
    }

    private String tripPlanRateKey(HttpServletRequest http, String authorization) {
        try {
            GuestUserRecord user = requireGuest(http, authorization);
            return "user:" + user.id();
        } catch (ApiException ignored) {
            // Expired or invalid session — fall back to IP rate key.
        }
        return clientKey(http);
    }

    static String clientKey(HttpServletRequest http) {
        if ("true".equalsIgnoreCase(Env.get("TRUST_PROXY", "false"))) {
            String forwarded = http.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String[] hops = forwarded.split(",");
                for (String hop : hops) {
                    String candidate = hop.trim();
                    if (!candidate.isEmpty()) {
                        return candidate;
                    }
                }
            }
        }
        return http.getRemoteAddr();
    }
}
