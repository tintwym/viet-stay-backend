package dev.tintwym.backend;

import jakarta.servlet.http.HttpServletRequest;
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

    public ApiController(AppService appService) {
        this.appService = appService;
    }

    @GetMapping("/health")
    public HealthResponse health() {
        return appService.health();
    }

    @GetMapping("/tours")
    public List<Tour> tours() {
        return appService.tours();
    }

    @GetMapping("/tours/{slug}")
    public Tour tour(@PathVariable String slug) {
        Tour tour = appService.getTour(slug);
        if (tour == null) {
            throw new ApiException(404, "Tour not found");
        }
        return tour;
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
        @RequestParam(required = false) String checkOut
    ) {
        return appService.searchHomestays(guests, minPrice, maxPrice, neighborhood, tag, q, checkIn, checkOut);
    }

    @GetMapping("/homestays/{slug}")
    public Homestay homestay(@PathVariable String slug) {
        Homestay stay = appService.getHomestay(slug);
        if (stay == null) {
            throw new ApiException(404, "Homestay not found");
        }
        return stay;
    }

    @GetMapping("/packages")
    public List<TravelPackage> packages() {
        return appService.packages();
    }

    @GetMapping("/packages/{slug}")
    public TravelPackage travelPackage(@PathVariable String slug) {
        TravelPackage pkg = appService.getPackage(slug);
        if (pkg == null) {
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
        return appService.bookingTargets();
    }

    @PostMapping("/bookings")
    public Map<String, Object> createBooking(
        @Valid @RequestBody BookingRequest request,
        HttpServletRequest http,
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        BookingInquiry inquiry = appService.createBooking(request, clientKey(http), authorization);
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
        return appService.createTripPlan(request, authorization);
    }

    @GetMapping("/share/plan/{token}")
    public TripPlanResponse publicTripPlan(@PathVariable String token) {
        return appService.publicTripPlan(token);
    }

    @GetMapping("/share/quote/{token}")
    public PublicGuestQuote publicGuestQuote(@PathVariable String token) {
        return appService.publicGuestQuote(token);
    }

    @PostMapping("/auth/register")
    public GuestAuthResponse register(@Valid @RequestBody GuestRegisterRequest request, HttpServletRequest http) {
        appService.checkLoginRate(clientKey(http));
        return appService.accounts().register(request);
    }

    @PostMapping("/auth/login")
    public GuestAuthResponse guestLogin(@Valid @RequestBody GuestLoginRequest request, HttpServletRequest http) {
        appService.checkLoginRate(clientKey(http));
        return appService.accounts().login(request);
    }

    @PostMapping("/auth/logout")
    public Map<String, Boolean> guestLogout(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.accounts().logout(authorization);
        return Map.of("ok", true);
    }

    @GetMapping("/auth/me")
    public GuestProfile me(@RequestHeader(value = "Authorization", required = false) String authorization) {
        GuestUserRecord user = appService.accounts().requireGuest(authorization);
        return appService.accounts().profile(user);
    }

    @GetMapping("/me/bookings")
    public List<BookingInquiry> myBookings(@RequestHeader(value = "Authorization", required = false) String authorization) {
        GuestUserRecord user = appService.accounts().requireGuest(authorization);
        return appService.bookingsForUser(user.id());
    }

    @GetMapping("/me/trip-plans")
    public List<TripPlanResponse> myTripPlans(@RequestHeader(value = "Authorization", required = false) String authorization) {
        GuestUserRecord user = appService.accounts().requireGuest(authorization);
        return appService.tripPlansForUser(user.id());
    }

    @PostMapping("/me/trip-plans/{id}/share")
    public ShareLinkResponse shareMyTripPlan(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        GuestUserRecord user = appService.accounts().requireGuest(authorization);
        return appService.shareTripPlan(user.id(), id);
    }

    @PostMapping("/auth/verify-email/request")
    public Map<String, Boolean> requestVerifyEmail(
        @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        GuestUserRecord user = appService.accounts().requireGuest(authorization);
        appService.accounts().requestEmailVerification(user);
        return Map.of("ok", true);
    }

    @PostMapping("/auth/verify-email/confirm")
    public VerifyEmailConfirmResponse confirmVerifyEmail(@RequestBody Map<String, String> body) {
        String token = body == null ? null : body.get("token");
        return appService.accounts().confirmEmailVerification(token);
    }

    @GetMapping("/me/ledger")
    public List<PointLedgerEntry> myLedger(@RequestHeader(value = "Authorization", required = false) String authorization) {
        GuestUserRecord user = appService.accounts().requireGuest(authorization);
        return appService.accounts().ledgerFor(user.id());
    }

    @GetMapping("/me/redemptions")
    public List<Redemption> myRedemptions(@RequestHeader(value = "Authorization", required = false) String authorization) {
        GuestUserRecord user = appService.accounts().requireGuest(authorization);
        return appService.accounts().listRedemptionsForUser(user.id());
    }

    @PostMapping("/me/redeem")
    public Redemption redeem(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody RedeemRequestBody body
    ) {
        GuestUserRecord user = appService.accounts().requireGuest(authorization);
        return appService.accounts().requestRedeem(user, body);
    }

    @GetMapping("/me/saved")
    public List<SavedItem> mySaved(@RequestHeader(value = "Authorization", required = false) String authorization) {
        GuestUserRecord user = appService.accounts().requireGuest(authorization);
        return appService.accounts().getSaved(user.id());
    }

    @PutMapping("/me/saved")
    public List<SavedItem> putSaved(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @Valid @RequestBody SavedItemsRequest body
    ) {
        GuestUserRecord user = appService.accounts().requireGuest(authorization);
        return appService.accounts().putSaved(user.id(), body.items());
    }

    @PostMapping("/admin/login")
    public AdminLoginResponse adminLogin(@Valid @RequestBody AdminLoginRequest request, HttpServletRequest http) {
        appService.checkLoginRate(clientKey(http));
        return appService.login(request.email(), request.password());
    }

    @GetMapping("/admin/bookings")
    public List<BookingInquiry> adminBookings(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.requireAdmin(authorization);
        return appService.bookings();
    }

    @PatchMapping("/admin/bookings/{id}")
    public BookingInquiry updateBookingStatus(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody BookingStatusRequest request
    ) {
        appService.requireAdminMutation(authorization);
        return appService.updateBookingStatus(id, request.status(), request.hostItineraryNotes());
    }

    @PostMapping("/admin/bookings/{id}/guest-share")
    public ShareLinkResponse adminBookingGuestShare(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        appService.requireAdminMutation(authorization);
        return appService.ensureBookingGuestShare(id);
    }

    @DeleteMapping("/admin/bookings/{id}")
    public Map<String, Boolean> deleteBooking(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        appService.requireAdminMutation(authorization);
        appService.deleteBooking(id);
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
        appService.requireAdminOwner(authorization);
        appService.accounts().adjustPoints(id, request.delta(), request.reason());
        GuestUserRecord user = appService.accounts().findUserById(id);
        if (user == null) throw new ApiException(404, "Guest not found");
        return appService.accounts().profile(user);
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
        return appService.accounts().updateRedemption(id, request.status(), request.discountUsd());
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
        appService.requireAdminMutation(authorization);
        return appService.createCalendarBlock(request);
    }

    @PatchMapping("/admin/calendar-blocks/{id}")
    public CalendarBlock updateCalendarBlock(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id,
        @Valid @RequestBody CalendarBlockRequest request
    ) {
        appService.requireAdminMutation(authorization);
        return appService.updateCalendarBlock(id, request);
    }

    @DeleteMapping("/admin/calendar-blocks/{id}")
    public Map<String, Boolean> deleteCalendarBlock(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String id
    ) {
        appService.requireAdminMutation(authorization);
        appService.deleteCalendarBlock(id);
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
        return appService.accounts().createAdminUser(request);
    }

    @PutMapping("/admin/catalog/tours/{slug}")
    public Tour upsertTour(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String slug,
        @Valid @RequestBody Tour tour
    ) {
        appService.requireAdminMutation(authorization);
        if (!slug.equals(tour.slug())) throw new ApiException(400, "Slug mismatch");
        return appService.upsertTour(tour);
    }

    @DeleteMapping("/admin/catalog/tours/{slug}")
    public Map<String, Boolean> deleteTour(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String slug
    ) {
        appService.requireAdminMutation(authorization);
        appService.deleteTour(slug);
        return Map.of("ok", true);
    }

    @PutMapping("/admin/catalog/homestays/{slug}")
    public Homestay upsertHomestay(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String slug,
        @Valid @RequestBody Homestay stay
    ) {
        appService.requireAdminMutation(authorization);
        if (!slug.equals(stay.slug())) throw new ApiException(400, "Slug mismatch");
        return appService.upsertHomestay(stay);
    }

    @DeleteMapping("/admin/catalog/homestays/{slug}")
    public Map<String, Boolean> deleteHomestay(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String slug
    ) {
        appService.requireAdminMutation(authorization);
        appService.deleteHomestay(slug);
        return Map.of("ok", true);
    }

    @PutMapping("/admin/catalog/packages/{slug}")
    public TravelPackage upsertPackage(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String slug,
        @Valid @RequestBody TravelPackage travelPackage
    ) {
        appService.requireAdminMutation(authorization);
        if (!slug.equals(travelPackage.slug())) throw new ApiException(400, "Slug mismatch");
        return appService.upsertPackage(travelPackage);
    }

    @DeleteMapping("/admin/catalog/packages/{slug}")
    public Map<String, Boolean> deletePackage(
        @RequestHeader(value = "Authorization", required = false) String authorization,
        @PathVariable String slug
    ) {
        appService.requireAdminMutation(authorization);
        appService.deletePackage(slug);
        return Map.of("ok", true);
    }

    private String tripPlanRateKey(HttpServletRequest http, String authorization) {
        if (authorization != null && !authorization.isBlank()) {
            try {
                GuestUserRecord user = appService.accounts().requireGuest(authorization);
                return "user:" + user.id();
            } catch (ApiException ignored) {
                // Expired or invalid session — fall back to IP rate key.
            }
        }
        return clientKey(http);
    }

    private static String clientKey(HttpServletRequest http) {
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
