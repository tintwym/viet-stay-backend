package dev.tintwym.backend;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
    public Map<String, Object> createBooking(@Valid @RequestBody BookingRequest request, HttpServletRequest http) {
        BookingInquiry inquiry = appService.createBooking(request, clientKey(http));
        return Map.of(
            "ok", true,
            "inquiry", Map.of("id", inquiry.id(), "createdAt", inquiry.createdAt())
        );
    }

    @PostMapping("/ai/trip-plan")
    public TripPlanResponse createTripPlan(@Valid @RequestBody TripPlanRequest request, HttpServletRequest http) {
        appService.checkTripPlanRate(clientKey(http));
        return appService.createTripPlan(request);
    }

    @PostMapping("/admin/login")
    public AdminLoginResponse adminLogin(@Valid @RequestBody AdminLoginRequest request, HttpServletRequest http) {
        appService.checkLoginRate(clientKey(http));
        return new AdminLoginResponse(true, appService.login(request.password()));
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
        appService.requireAdmin(authorization);
        return appService.updateBookingStatus(id, request.status());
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

    private static String clientKey(HttpServletRequest http) {
        // Only trust X-Forwarded-For behind a reverse proxy (set TRUST_PROXY=true on Render).
        // Clients can otherwise spoof the header to bypass rate limits.
        if ("true".equalsIgnoreCase(Env.get("TRUST_PROXY", "false"))) {
            String forwarded = http.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String[] hops = forwarded.split(",");
                return hops[hops.length - 1].trim();
            }
        }
        return http.getRemoteAddr();
    }
}
