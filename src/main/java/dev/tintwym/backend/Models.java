package dev.tintwym.backend;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
    LocalizedString hostNotes,
    LocalizedString gettingHere
) {}

record PackageItem(String kind, String slug) {}

record TravelPackage(
    String slug,
    LocalizedString title,
    LocalizedString region,
    LocalizedString summary,
    LocalizedString pullQuote,
    int nightsHint,
    int daysHint,
    int priceFromUsd,
    String image,
    LocalizedString imageAlt,
    List<PackageItem> items,
    List<LocalizedString> highlights,
  /** When false, guests cannot submit package inquiries. Null means open. */
    Boolean inquiryOpen,
  /** Internal note for ops (e.g. needs stay + tour seats). */
    LocalizedString opsNote
) {}

record TourDeparture(
    String id,
    String tourSlug,
    String departureDate,
    int capacity,
    String notes,
  /** When set, used instead of inquiry-derived seat counts. */
    Integer seatsBookedOverride,
    String createdAt
) {}

record TourDepartureRequest(
    @NotBlank String tourSlug,
    @NotBlank String departureDate,
    @NotNull @Min(1) @Max(500) Integer capacity,
    @Size(max = 2000) String notes,
    @Min(0) Integer seatsBookedOverride
) {}

record TourDeparturePublic(
    String id,
    String departureDate,
    int capacity,
    int seatsBooked,
    int seatsLeft,
    String notes
) {}

record TourDepartureAdmin(
    String id,
    String tourSlug,
    String departureDate,
    int capacity,
    int seatsBooked,
    int seatsFromInquiries,
    int seatsLeft,
    String notes,
    Integer seatsBookedOverride,
    String createdAt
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
    @Size(max = 2000) String message,
    String website,
    String redemptionId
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
    String createdAt,
    String status,
    String updatedAt,
    String userId,
    Integer pointsAwarded,
    String redemptionId,
    Integer discountUsd,
    String hostItineraryNotes,
    String guestShareToken,
    String repliedAt,
    String replyChannel
) {
    static final List<String> STATUSES = List.of("new", "replied", "confirmed", "closed");

    String statusOrNew() {
        return status == null || status.isBlank() ? "new" : status;
    }

    BookingInquiry withStatus(String nextStatus, String at) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, nextStatus, at, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel
        );
    }

    BookingInquiry withPointsAwarded(int points) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, points, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel
        );
    }

    BookingInquiry withUserId(String nextUserId) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, nextUserId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel
        );
    }

    BookingInquiry withHostItineraryNotes(String notes) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            notes, guestShareToken, repliedAt, replyChannel
        );
    }

    BookingInquiry withGuestShareToken(String token) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, token, repliedAt, replyChannel
        );
    }

    BookingInquiry withReplyActivity(String at, String channel) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, at, channel
        );
    }
}

record BookingStatusRequest(
    @NotBlank String status,
    @Size(max = 2000) String hostItineraryNotes,
    @Size(max = 32) String replyChannel
) {}

record DateRange(String start, String end) {}

record Availability(String slug, List<DateRange> booked) {}

record Review(String name, String country, String date, int rating, LocalizedString text, String source) {}

/** Host-moderated stay review stored in DB (not catalog samples). */
record ModeratedStayReview(
    String id,
    String slug,
    String name,
    String country,
    String date,
    int rating,
    LocalizedString text,
    boolean published,
    String createdAt
) {}

/** Admin list row: seeded samples (read-only) or mutable moderated reviews. */
record AdminStayReview(
    String id,
    String slug,
    String name,
    String country,
    String date,
    int rating,
    LocalizedString text,
    boolean published,
    String source,
    boolean mutable,
    String createdAt
) {}

record StayReviewUpsertRequest(
    @NotBlank String slug,
    @NotBlank @Size(max = 120) String name,
    @NotBlank @Size(max = 80) String country,
    @NotBlank @Size(max = 16) String date,
    @Min(1) @Max(5) int rating,
    @NotNull LocalizedString text,
    boolean published
) {}

record StayReviewPublishRequest(boolean published) {}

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
    String createdAt,
    String userId,
    String shareToken,
    String checkIn,
    String checkOut,
    Integer guests,
    List<String> interests,
    String notes
) {}

/** Read-only inquiry summary for tokenized guest links (no email/phone). */
record PublicGuestQuote(
    String guestFirstName,
    String selectionLabel,
    String selection,
    String interest,
    String checkIn,
    String checkOut,
    Integer guests,
    String status,
    String hostItineraryNotes,
    String guestMessage
) {}

record ShareLinkResponse(String token, String path) {}

record HealthResponse(
    boolean ok,
    String service,
    int tours,
    int homestays,
    int packages,
    int bookings,
    int tripPlans,
    boolean aiConfigured,
    boolean database
) {}

record AdminLoginRequest(String email, @NotBlank String password) {}

record AdminLoginResponse(boolean ok, String token, String role, String email) {}

record AdminContext(String adminId, String role, String email) {}

record GuestRegisterRequest(
    @NotBlank @Size(max = 120) String name,
    @NotBlank @Email String email,
    @NotBlank @Size(min = 8, max = 128) String password,
    @Size(max = 40) String phone
) {}

record GuestLoginRequest(
    @NotBlank @Email String email,
    @NotBlank String password
) {}

record GuestAuthResponse(boolean ok, String token, GuestProfile user) {}

record GuestProfile(
    String id,
    String name,
    String email,
    String phone,
    boolean emailVerified,
    int pointsBalance,
    String createdAt
) {}

/** Internal persisted guest user (password hash never returned to clients). */
record GuestUserRecord(
    String id,
    String name,
    String email,
    String phone,
    String passwordHash,
    String salt,
    boolean emailVerified,
    String createdAt
) {}

record AdminUserRecord(
    String id,
    String email,
    String passwordHash,
    String salt,
    String role,
    String createdAt
) {}

record PointLedgerEntry(
    String id,
    String userId,
    int delta,
    String reason,
    String bookingId,
    String createdAt
) {}

record RedeemRequestBody(
    @NotNull @Min(50) @Max(100000) Integer points,
    @Size(max = 500) String note
) {}

record Redemption(
    String id,
    String userId,
    int points,
    Integer discountUsd,
    String status,
    String note,
    String bookingId,
    String createdAt,
    String updatedAt
) {
    static final List<String> STATUSES = List.of("pending", "approved", "rejected", "applied");
}

record RedemptionStatusRequest(@NotBlank String status, Integer discountUsd) {}

record PointsAdjustRequest(@NotNull Integer delta, @Size(max = 500) String reason) {}

record SavedItemsRequest(List<SavedItem> items) {}

record SavedItem(String kind, String slug) {}

record CalendarBlock(
    String id,
    String slug,
    String start,
    String end,
    String reason,
    String createdAt
) {}

record CalendarBlockRequest(
    @NotBlank String slug,
    @NotBlank String start,
    @NotBlank String end,
    @Size(max = 500) String reason
) {}

record AdminUserPublic(String id, String email, String role, String createdAt) {}

record AdminUserCreateRequest(
    @NotBlank @Email String email,
    @NotBlank @Size(min = 8, max = 128) String password,
    @NotBlank String role
) {}

record CatalogTourUpsert(@NotNull Tour tour) {}

record CatalogHomestayUpsert(@NotNull Homestay homestay) {}

record CatalogPackageUpsert(@NotNull TravelPackage travelPackage) {}

record VerifyEmailConfirmResponse(boolean ok, boolean emailVerified) {}

/** Append-only admin mutation log (status, points, catalog, calendar). */
record AdminAuditEntry(
    String id,
    String adminEmail,
    String adminRole,
    String action,
    String entityType,
    String entityId,
    String detail,
    String createdAt
) {}
