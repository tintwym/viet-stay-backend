package dev.tintwym.backend;

import org.springframework.lang.Nullable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

@Service
public class AppService {
    private static final String DEFAULT_ADMIN_OR_ERROR = "";

    private final List<Tour> tours = CatalogData.tours();
    private final List<Homestay> homestays = CatalogData.homestays();
    private final List<BookingInquiry> bookings = new CopyOnWriteArrayList<>();
    private final List<TripPlanResponse> tripPlans = new CopyOnWriteArrayList<>();
    private final DatabaseStore databaseStore;
    private final GeminiTripPlanner geminiTripPlanner;

    public AppService(DatabaseStore databaseStore, GeminiTripPlanner geminiTripPlanner) {
        this.databaseStore = databaseStore;
        this.geminiTripPlanner = geminiTripPlanner;
    }

    public HealthResponse health() {
        return new HealthResponse(
            true,
            "an-viet-api",
            tours.size(),
            homestays.size(),
            databaseStore.isReady() ? databaseStore.countBookings() : bookings.size(),
            databaseStore.isReady() ? databaseStore.countTripPlans() : tripPlans.size(),
            hasAiKey(),
            databaseStore.isReady()
        );
    }

    public List<Tour> tours() {
        return tours;
    }

    public List<Homestay> homestays() {
        return searchHomestays(null, null, null, null, null, null);
    }

    public List<Homestay> searchHomestays(
        @Nullable Integer guests,
        @Nullable Integer minPrice,
        @Nullable Integer maxPrice,
        @Nullable String neighborhood,
        @Nullable String tag,
        @Nullable String q
    ) {
        String neighborhoodKey = neighborhood == null ? "" : neighborhood.trim().toLowerCase(Locale.ROOT);
        String tagKey = tag == null ? "" : tag.trim().toLowerCase(Locale.ROOT);
        String query = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);

        return homestays.stream()
            .filter(stay -> guests == null || stay.maxGuests() >= guests)
            .filter(stay -> minPrice == null || stay.priceFromUsd() >= minPrice)
            .filter(stay -> maxPrice == null || stay.priceFromUsd() <= maxPrice)
            .filter(stay -> neighborhoodKey.isBlank()
                || stay.neighborhood().en().toLowerCase(Locale.ROOT).contains(neighborhoodKey)
                || stay.neighborhood().my().toLowerCase(Locale.ROOT).contains(neighborhoodKey))
            .filter(stay -> tagKey.isBlank()
                || stay.tags().stream().anyMatch(value -> value.equalsIgnoreCase(tagKey)))
            .filter(stay -> query.isBlank()
                || stay.title().en().toLowerCase(Locale.ROOT).contains(query)
                || stay.title().my().toLowerCase(Locale.ROOT).contains(query)
                || stay.summary().en().toLowerCase(Locale.ROOT).contains(query)
                || stay.neighborhood().en().toLowerCase(Locale.ROOT).contains(query)
                || stay.propertyType().toLowerCase(Locale.ROOT).contains(query))
            .toList();
    }

    public @Nullable Tour getTour(String slug) {
        return tours.stream().filter(item -> item.slug().equals(slug)).findFirst().orElse(null);
    }

    public @Nullable Homestay getHomestay(String slug) {
        return homestays.stream().filter(item -> item.slug().equals(slug)).findFirst().orElse(null);
    }

    public List<BookingTarget> bookingTargets() {
        List<BookingTarget> targets = new ArrayList<>();
        tours.forEach(tour -> targets.add(new BookingTarget("tour:" + tour.slug(), "tour", tour.title())));
        homestays.forEach(stay -> targets.add(new BookingTarget("homestay:" + stay.slug(), "homestay", stay.title())));
        return targets;
    }

    public BookingInquiry createBooking(BookingRequest request) {
        validateDateRange(request.checkIn(), request.checkOut());
        if (!List.of("tour", "homestay", "both").contains(request.interest())) {
            throw new ApiException(400, "Invalid booking interest");
        }
        BookingInquiry inquiry = new BookingInquiry(
            "bk_" + Instant.now().toEpochMilli(),
            request.name().trim(),
            request.email().trim(),
            trimToNull(request.phone()),
            request.interest(),
            trimToNull(request.selection()),
            request.checkIn(),
            request.checkOut(),
            request.guests(),
            trimToNull(request.message()),
            Instant.now().toString()
        );
        bookings.add(0, inquiry);
        databaseStore.saveBooking(inquiry);
        return inquiry;
    }

    public TripPlanResponse createTripPlan(TripPlanRequest request) {
        validateDateRange(request.checkIn(), request.checkOut());

        TripPlanResponse aiPlan = geminiTripPlanner.generate(request, tours, homestays);
        if (aiPlan != null) {
            TripPlanResponse sanitizedAiPlan = sanitizePlan(aiPlan);
            tripPlans.add(0, sanitizedAiPlan);
            databaseStore.saveTripPlan(sanitizedAiPlan);
            return sanitizedAiPlan;
        }

        int nights = Math.max(1, (int) ChronoUnit.DAYS.between(LocalDate.parse(request.checkIn()), LocalDate.parse(request.checkOut())));
        int daysWanted = Math.min(5, Math.max(2, nights));
        int budget = request.budgetUsd() != null ? request.budgetUsd() : 900;
        Set<String> interests = request.interests().stream().filter(Objects::nonNull).map(value -> value.toLowerCase(Locale.ROOT)).collect(java.util.stream.Collectors.toSet());

        Tour primaryTour;
        Homestay primaryStay;
        if (interests.contains("heritage") || interests.contains("food")) {
            primaryTour = Objects.requireNonNull(getTour("hoi-an-hue-heritage"));
            primaryStay = Objects.requireNonNull(getHomestay("hai-chau-courtyard-flat"));
        } else if (interests.contains("beach")) {
            primaryTour = Objects.requireNonNull(getTour("hoi-an-hue-heritage"));
            primaryStay = Objects.requireNonNull(getHomestay("my-khe-beach-loft"));
        } else if (interests.contains("family")) {
            primaryTour = Objects.requireNonNull(getTour("ha-long-sapa-loop"));
            primaryStay = Objects.requireNonNull(getHomestay("my-an-family-villa"));
        } else if (interests.contains("nature") || interests.isEmpty()) {
            primaryTour = Objects.requireNonNull(getTour("ha-long-sapa-loop"));
            primaryStay = Objects.requireNonNull(getHomestay("son-tra-garden-house"));
        } else {
            primaryTour = Objects.requireNonNull(getTour("mekong-delta-slow"));
            primaryStay = Objects.requireNonNull(getHomestay("han-river-balcony-apt"));
        }

        List<TripPlanDay> days = new ArrayList<>();
        for (int i = 0; i < daysWanted; i++) {
            int dayNumber = i + 1;
            boolean useTour = dayNumber == 1 || dayNumber == daysWanted;
            LocalizedString title = useTour
                ? new LocalizedString(primaryTour.title().en() + " - day " + dayNumber, primaryTour.title().my() + " - နေ့ " + dayNumber)
                : new LocalizedString(primaryStay.title().en() + " rest day", primaryStay.title().my() + " အနားယူနေ့");
            List<ItineraryBlock> blocks = List.of(
                new ItineraryBlock(
                    "morning",
                    new LocalizedString(useTour ? "Guided morning start" : "Homestay breakfast", useTour ? "လမ်းညွှန်နံနက်" : "နေအိမ်နံနက်စာ"),
                    new LocalizedString(
                        useTour ? firstTourDetail(primaryTour, true) : "Slow morning with the host family.",
                        useTour ? firstTourDetail(primaryTour, false) : "အိမ်ရှင်မိသားစုနှင့် ဖြည်းဖြည်းနံနက်။"
                    )
                ),
                new ItineraryBlock(
                    "afternoon",
                    new LocalizedString(useTour ? "Main activity" : "Local walk / rest", useTour ? "အဓိက လှုပ်ရှားမှု" : "ဒေသလမ်းလျှောက် / အနားယူ"),
                    useTour ? primaryTour.summary() : primaryStay.summary()
                ),
                new ItineraryBlock(
                    "evening",
                    new LocalizedString("Dinner & settle", "ညစာနှင့် တည်းခို"),
                    new LocalizedString(
                        "For " + request.guests() + " guest(s). Pace kept easy for your interests: " + String.join(", ", request.interests()) + ".",
                        "ဧည့်သည် " + request.guests() + " ဦးအတွက်။ စိတ်ဝင်စားမှု: " + String.join(", ", request.interests()) + "။"
                    )
                )
            );
            days.add(new TripPlanDay(dayNumber, title, blocks, useTour ? primaryTour.slug() : null, primaryStay.slug()));
        }

        int estimatedUsd = Math.min(budget, (int) Math.round(primaryTour.priceFromUsd() * request.guests() * 0.35 + primaryStay.priceFromUsd() * nights));
        TripPlanResponse response = sanitizePlan(new TripPlanResponse(
            "plan_sample_" + Instant.now().toEpochMilli(),
            new LocalizedString(
                "A " + daysWanted + "-day Vietnam sketch mixing " + primaryTour.title().en() + " with " + primaryStay.title().en() + ".",
                daysWanted + " ရက် ဗီယက်နမ်အစီအစဉ် - " + primaryTour.title().my() + " နှင့် " + primaryStay.title().my() + "။"
            ),
            days,
            estimatedUsd,
            new LocalizedString("", ""),
            "sample",
            Instant.now().toString()
        ));
        tripPlans.add(0, response);
        databaseStore.saveTripPlan(response);
        return response;
    }

    public String login(String password) {
        String adminPassword = adminPassword();
        if (adminPassword.isBlank()) {
            throw new ApiException(503, "Admin password is not configured");
        }
        if (!adminPassword.equals(password)) {
            throw new ApiException(401, "Invalid password");
        }
        return adminToken();
    }

    public void requireAdmin(String authorizationHeader) {
        String token = authorizationHeader != null && authorizationHeader.startsWith("Bearer ")
            ? authorizationHeader.substring(7)
            : "";
        if (token.isBlank() || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), adminToken().getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(401, "Unauthorized");
        }
    }

    public List<BookingInquiry> bookings() {
        List<BookingInquiry> stored = databaseStore.listBookings();
        return stored.isEmpty() ? bookings.stream().sorted(Comparator.comparing(BookingInquiry::createdAt).reversed()).toList() : stored;
    }

    public List<TripPlanResponse> tripPlans() {
        List<TripPlanResponse> stored = databaseStore.listTripPlans();
        return stored.isEmpty() ? tripPlans.stream().sorted(Comparator.comparing(TripPlanResponse::createdAt).reversed()).toList() : stored;
    }


    private TripPlanResponse sanitizePlan(TripPlanResponse plan) {
        List<TripPlanDay> sanitizedDays = plan.days().stream().map(day -> new TripPlanDay(
            day.day(),
            day.title(),
            day.blocks(),
            getTour(day.suggestedTourSlug()) != null ? day.suggestedTourSlug() : null,
            getHomestay(day.suggestedHomestaySlug()) != null ? day.suggestedHomestaySlug() : null
        )).toList();
        return new TripPlanResponse(
            plan.id(),
            plan.summary(),
            sanitizedDays,
            plan.estimatedUsd(),
            plan.disclaimer(),
            plan.source(),
            plan.createdAt()
        );
    }

    private String adminPassword() {
        return Env.get("ADMIN_PASSWORD", DEFAULT_ADMIN_OR_ERROR).trim();
    }

    private String adminToken() {
        String adminPassword = adminPassword();
        if (adminPassword.isBlank()) {
            return "";
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(adminPassword.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal("tintwym-admin-session".getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not create admin token", exception);
        }
    }

    private boolean hasAiKey() {
        return !Env.get("GEMINI_API_KEY").isBlank();
    }

    private void validateDateRange(String checkIn, String checkOut) {
        try {
            LocalDate start = LocalDate.parse(checkIn);
            LocalDate end = LocalDate.parse(checkOut);
            if (!end.isAfter(start)) {
                throw new ApiException(400, "checkOut must be after checkIn");
            }
        } catch (ApiException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ApiException(400, "Invalid dates");
        }
    }

    private String firstTourDetail(Tour tour, boolean english) {
        if (tour.itinerary().isEmpty() || tour.itinerary().get(0).blocks().isEmpty()) {
            return english ? "Start with the main sights of the route." : "လမ်းကြောင်း၏ အဓိကနေရာများမှ စတင်ပါ။";
        }
        LocalizedString detail = tour.itinerary().get(0).blocks().get(0).detail();
        return english ? detail.en() : detail.my();
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
