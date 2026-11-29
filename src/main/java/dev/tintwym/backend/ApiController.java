package dev.tintwym.backend;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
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
        @RequestParam(required = false) String q
    ) {
        return appService.searchHomestays(guests, minPrice, maxPrice, neighborhood, tag, q);
    }

    @GetMapping("/homestays/{slug}")
    public Homestay homestay(@PathVariable String slug) {
        Homestay stay = appService.getHomestay(slug);
        if (stay == null) {
            throw new ApiException(404, "Homestay not found");
        }
        return stay;
    }

    @GetMapping("/booking-targets")
    public List<BookingTarget> bookingTargets() {
        return appService.bookingTargets();
    }

    @PostMapping("/bookings")
    public Map<String, Object> createBooking(@Valid @RequestBody BookingRequest request) {
        BookingInquiry inquiry = appService.createBooking(request);
        return Map.of(
            "ok", true,
            "inquiry", Map.of("id", inquiry.id(), "createdAt", inquiry.createdAt())
        );
    }

    @PostMapping("/ai/trip-plan")
    public TripPlanResponse createTripPlan(@Valid @RequestBody TripPlanRequest request) {
        return appService.createTripPlan(request);
    }

    @PostMapping("/admin/login")
    public AdminLoginResponse adminLogin(@Valid @RequestBody AdminLoginRequest request) {
        return new AdminLoginResponse(true, appService.login(request.password()));
    }

    @GetMapping("/admin/bookings")
    public List<BookingInquiry> adminBookings(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.requireAdmin(authorization);
        return appService.bookings();
    }

    @GetMapping("/admin/trip-plans")
    public List<TripPlanResponse> adminTripPlans(@RequestHeader(value = "Authorization", required = false) String authorization) {
        appService.requireAdmin(authorization);
        return appService.tripPlans();
    }
}
