package dev.tintwym.backend;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

record LocalizedString(String en, String my) {}

record ItineraryBlock(String part, LocalizedString title, LocalizedString detail) {}

record TourDay(int day, LocalizedString title, List<ItineraryBlock> blocks) {}

record Tour(
    String slug,
    LocalizedString title,
    LocalizedString region,
    LocalizedString summary,
    int days,
    int priceFromUsd,
    String image,
    LocalizedString imageAlt,
    List<LocalizedString> inclusions,
    List<TourDay> itinerary
) {}

record Homestay(
    String slug,
    LocalizedString title,
    LocalizedString city,
    LocalizedString neighborhood,
    LocalizedString summary,
    int nightsHint,
    int priceFromUsd,
    int maxGuests,
    int bedrooms,
    int beds,
    int bathrooms,
    String propertyType,
    double lat,
    double lng,
    String image,
    LocalizedString imageAlt,
    List<String> photos,
    double rating,
    int reviewCount,
    List<LocalizedString> amenities,
    List<String> tags,
    LocalizedString hostNotes
) {}

record BookingTarget(String value, String kind, LocalizedString label) {}

record BookingRequest(
    @NotBlank String name,
    @NotBlank @Email String email,
    String phone,
    @NotBlank String interest,
    String selection,
    @NotBlank String checkIn,
    @NotBlank String checkOut,
    @NotNull @Min(1) @Max(20) Integer guests,
    String message
) {}

record BookingInquiry(
    String id,
    String name,
    String email,
    String phone,
    String interest,
    String selection,
    String checkIn,
    String checkOut,
    Integer guests,
    String message,
    String createdAt
) {}

record TripPlanRequest(
    @NotBlank String locale,
    Integer budgetUsd,
    @NotBlank String checkIn,
    @NotBlank String checkOut,
    @NotNull @Min(1) @Max(20) Integer guests,
    @NotEmpty List<String> interests,
    String notes
) {}

record TripPlanDay(
    int day,
    LocalizedString title,
    List<ItineraryBlock> blocks,
    String suggestedTourSlug,
    String suggestedHomestaySlug
) {}

record TripPlanResponse(
    String id,
    LocalizedString summary,
    List<TripPlanDay> days,
    int estimatedUsd,
    LocalizedString disclaimer,
    String source,
    String createdAt
) {}

record HealthResponse(
    boolean ok,
    String service,
    int tours,
    int homestays,
    int bookings,
    int tripPlans,
    boolean aiConfigured,
    boolean database
) {}

record AdminLoginRequest(@NotBlank String password) {}

record AdminLoginResponse(boolean ok, String token) {}
