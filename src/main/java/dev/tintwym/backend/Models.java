package dev.tintwym.backend;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
record LocalizedString(String en, String my, String vi) {
    LocalizedString(String en, String my) {
        this(en, my, null);
    }
}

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
    List<TourDay> itinerary,
  /** Hub tag for list filters, e.g. da-nang, north, mekong. */
    String baseCity,
  /** Optional weather / season guidance for day tours. */
    LocalizedString seasonNote
) {
    Tour(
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
    ) {
        this(slug, title, region, summary, days, priceFromUsd, image, imageAlt, inclusions, itinerary, null, null);
    }
}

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
    LocalizedString gettingHere,
    LocalizedString grabTip,
    /** Guest-facing category: homestay | hotel. Defaults to homestay when null. */
    String stayType,
    Boolean featured,
    /** active | inactive — admin ops; null means active */
    String opsStatus
) {
    Homestay(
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
    ) {
        this(
            slug,
            title,
            city,
            neighborhood,
            summary,
            nightsHint,
            priceFromUsd,
            maxGuests,
            bedrooms,
            beds,
            bathrooms,
            propertyType,
            lat,
            lng,
            image,
            imageAlt,
            photos,
            rating,
            reviewCount,
            amenities,
            tags,
            hostNotes,
            gettingHere,
            null,
            "homestay",
            null,
            null
        );
    }

    Homestay(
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
        LocalizedString gettingHere,
        LocalizedString grabTip
    ) {
        this(
            slug,
            title,
            city,
            neighborhood,
            summary,
            nightsHint,
            priceFromUsd,
            maxGuests,
            bedrooms,
            beds,
            bathrooms,
            propertyType,
            lat,
            lng,
            image,
            imageAlt,
            photos,
            rating,
            reviewCount,
            amenities,
            tags,
            hostNotes,
            gettingHere,
            grabTip,
            "homestay",
            null,
            null
        );
    }

    Homestay(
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
        LocalizedString gettingHere,
        LocalizedString grabTip,
        String stayType
    ) {
        this(
            slug,
            title,
            city,
            neighborhood,
            summary,
            nightsHint,
            priceFromUsd,
            maxGuests,
            bedrooms,
            beds,
            bathrooms,
            propertyType,
            lat,
            lng,
            image,
            imageAlt,
            photos,
            rating,
            reviewCount,
            amenities,
            tags,
            hostNotes,
            gettingHere,
            grabTip,
            stayType,
            null,
            null
        );
    }
}

/** In-app alert: Vietnam public holidays + travel notices (admin-managed). */
record AppAlert(
    String id,
    /** holiday | travel | ops */
    String kind,
    LocalizedString title,
    LocalizedString body,
    /** Inclusive ISO date YYYY-MM-DD */
    String startDate,
    /** Inclusive ISO date YYYY-MM-DD */
    String endDate,
    /** info | warn */
    String severity,
    /** When false, hidden from guests. Null means enabled. */
    Boolean enabled
) {
    AppAlert(
        String id,
        String kind,
        LocalizedString title,
        LocalizedString body,
        String startDate,
        String endDate,
        String severity
    ) {
        this(id, kind, title, body, startDate, endDate, severity, true);
    }

    boolean isEnabled() {
        return enabled == null || enabled;
    }
}

record AppAlertRequest(
    @NotBlank String kind,
    @NotNull LocalizedString title,
    @NotNull LocalizedString body,
    @NotBlank String startDate,
    @NotBlank String endDate,
    @NotBlank String severity,
    Boolean enabled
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
    String guideId,
    String vehicleId,
    String createdAt
) {}

record TourDepartureRequest(
    @NotBlank String tourSlug,
    @NotBlank String departureDate,
    @NotNull @Min(1) @Max(500) Integer capacity,
    @Size(max = 2000) String notes,
    @Min(0) Integer seatsBookedOverride,
    @Size(max = 80) String guideId,
    @Size(max = 80) String vehicleId
) {}

record TourDeparturePublic(
    String id,
    String departureDate,
    int capacity,
    int seatsBooked,
    int seatsLeft,
    String notes
) {}

/** Next upcoming departure per tour (batch summary for catalog cards). */
record TourUpcomingDeparture(
    String tourSlug,
    String departureId,
    String departureDate,
    int seatsLeft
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
    String guideId,
    String vehicleId,
    String createdAt,
    boolean assignmentConflict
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
    String redemptionId,
    @Size(max = 32) String promoCode,
    Boolean flexibleDates,
    String contactMethod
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
    String replyChannel,
    Boolean confirmable,
    Boolean depositRequested,
    String depositStatus,
    String confirmationNumber,
    String stripeCheckoutSessionId,
    String stripePaymentIntentId,
    Integer depositAmountUsd,
    /** none | pending | refunded | credited */
    String refundStatus,
    /** Cumulative USD refunded or credited against this inquiry. */
    Integer refundAmountUsd,
    String roomId,
    String guideId,
    String vehicleId
) {
    static final List<String> STATUSES = List.of("new", "replied", "confirmed", "closed", "canceled");
    static final List<String> DEPOSIT_STATUSES = List.of("none", "requested", "pending", "paid");
    static final List<String> REFUND_STATUSES = List.of("none", "pending", "refunded", "credited");

    String refundStatusOrNone() {
        return refundStatus == null || refundStatus.isBlank() ? "none" : refundStatus;
    }

    BookingInquiry withRefund(String nextRefundStatus, Integer nextRefundAmountUsd) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel,
            confirmable, depositRequested, depositStatus, confirmationNumber,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            nextRefundStatus, nextRefundAmountUsd, roomId, guideId, vehicleId
        );
    }

    String statusOrNew() {
        return status == null || status.isBlank() ? "new" : status;
    }

    boolean isConfirmable() {
        return Boolean.TRUE.equals(confirmable);
    }

    boolean isDepositRequested() {
        return Boolean.TRUE.equals(depositRequested);
    }

    String depositStatusOrNone() {
        return depositStatus == null || depositStatus.isBlank() ? "none" : depositStatus;
    }

    BookingInquiry withStatus(String nextStatus, String at) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, nextStatus, at, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel,
            confirmable, depositRequested, depositStatus, confirmationNumber,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            refundStatus, refundAmountUsd, roomId, guideId, vehicleId
        );
    }

    BookingInquiry withPointsAwarded(int points) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, points, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel,
            confirmable, depositRequested, depositStatus, confirmationNumber,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            refundStatus, refundAmountUsd, roomId, guideId, vehicleId
        );
    }

    BookingInquiry withUserId(String nextUserId) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, nextUserId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel,
            confirmable, depositRequested, depositStatus, confirmationNumber,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            refundStatus, refundAmountUsd, roomId, guideId, vehicleId
        );
    }

    BookingInquiry withHostItineraryNotes(String notes) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            notes, guestShareToken, repliedAt, replyChannel,
            confirmable, depositRequested, depositStatus, confirmationNumber,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            refundStatus, refundAmountUsd, roomId, guideId, vehicleId
        );
    }

    BookingInquiry withGuestShareToken(String token) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, token, repliedAt, replyChannel,
            confirmable, depositRequested, depositStatus, confirmationNumber,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            refundStatus, refundAmountUsd, roomId, guideId, vehicleId
        );
    }

    BookingInquiry withReplyActivity(String at, String channel) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, at, channel,
            confirmable, depositRequested, depositStatus, confirmationNumber,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            refundStatus, refundAmountUsd, roomId, guideId, vehicleId
        );
    }

    BookingInquiry withConfirmable(boolean next) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel,
            next, depositRequested, depositStatus, confirmationNumber,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            refundStatus, refundAmountUsd, roomId, guideId, vehicleId
        );
    }

    BookingInquiry withDepositRequested(boolean next) {
        String nextDepositStatus = depositStatusOrNone();
        if (next && !"paid".equals(nextDepositStatus) && !"pending".equals(nextDepositStatus)) {
            nextDepositStatus = "requested";
        }
        if (!next && "requested".equals(nextDepositStatus)) {
            nextDepositStatus = "none";
        }
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel,
            confirmable, next, nextDepositStatus, confirmationNumber,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            refundStatus, refundAmountUsd, roomId, guideId, vehicleId
        );
    }

    BookingInquiry withDepositStatus(String next) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel,
            confirmable, depositRequested, next, confirmationNumber,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            refundStatus, refundAmountUsd, roomId, guideId, vehicleId
        );
    }

    BookingInquiry withConfirmationNumber(String number) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel,
            confirmable, depositRequested, depositStatus, number,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            refundStatus, refundAmountUsd, roomId, guideId, vehicleId
        );
    }

    BookingInquiry withStripePayment(
        String checkoutSessionId,
        String paymentIntentId,
        Integer amountUsd,
        String nextDepositStatus
    ) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel,
            confirmable, depositRequested, nextDepositStatus, confirmationNumber,
            checkoutSessionId, paymentIntentId, amountUsd != null ? amountUsd : depositAmountUsd,
            refundStatus, refundAmountUsd, roomId, guideId, vehicleId
        );
    }

    BookingInquiry withDetails(
        String nextName, String nextEmail, String nextPhone, String nextInterest, String nextSelection,
        String nextCheckIn, String nextCheckOut, Integer nextGuests, String nextMessage, Integer nextDiscount
    ) {
        return new BookingInquiry(
            id, nextName, nextEmail, nextPhone, nextInterest, nextSelection, nextCheckIn, nextCheckOut, nextGuests, nextMessage,
            createdAt, status, java.time.Instant.now().toString(), userId, pointsAwarded, redemptionId, nextDiscount,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel,
            confirmable, depositRequested, depositStatus, confirmationNumber,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            refundStatus, refundAmountUsd, roomId, guideId, vehicleId
        );
    }

    BookingInquiry withAssignments(String nextRoomId, String nextGuideId, String nextVehicleId) {
        return new BookingInquiry(
            id, name, email, phone, interest, selection, checkIn, checkOut, guests, message,
            createdAt, status, updatedAt, userId, pointsAwarded, redemptionId, discountUsd,
            hostItineraryNotes, guestShareToken, repliedAt, replyChannel,
            confirmable, depositRequested, depositStatus, confirmationNumber,
            stripeCheckoutSessionId, stripePaymentIntentId, depositAmountUsd,
            refundStatus, refundAmountUsd, nextRoomId, nextGuideId, nextVehicleId
        );
    }
}

record GuestBookingView(
    @JsonUnwrapped BookingInquiry inquiry,
    boolean canSubmitReview,
    boolean reviewSubmitted
) {}

record BookingStatusRequest(
    @NotBlank String status,
    @Size(max = 2000) String hostItineraryNotes,
    @Size(max = 32) String replyChannel,
    Boolean confirmable,
    Boolean depositRequested,
    @Size(max = 80) String roomId,
    @Size(max = 80) String guideId,
    @Size(max = 80) String vehicleId
) {}

record AdminCreateBookingRequest(
    @NotBlank @Size(max = 120) String name,
    @NotBlank @Email String email,
    @Size(max = 40) String phone,
    @NotBlank String interest,
    @Size(max = 120) String selection,
    @NotBlank String checkIn,
    @NotBlank String checkOut,
    @NotNull @Min(1) @Max(20) Integer guests,
    @Size(max = 2000) String message,
    @Size(max = 80) String roomId,
    @Size(max = 80) String guideId,
    @Size(max = 80) String vehicleId
) {}

record BookingAssignmentRequest(
    @Size(max = 80) String roomId,
    @Size(max = 80) String guideId,
    @Size(max = 80) String vehicleId
) {}

record DepositCheckoutRequest(
    @Size(max = 500) String successUrl,
    @Size(max = 500) String cancelUrl
) {}

record DepositCheckoutResponse(String clientSecret, boolean stripe, int amountUsd) {}

record DepositIntentResponse(String clientSecret, String customerSessionClientSecret, int amountUsd) {}

record StripeAdminStatus(boolean enabled, boolean publishableKeySet, boolean webhookSet, String mode, int depositAmountUsd) {}

record DepositPublicConfig(
    boolean stripeEnabled,
    String publishableKey,
    int depositAmountUsd,
    LocalizedString depositInstructions
) {}

record DateRange(String start, String end) {}

record Availability(String slug, List<DateRange> booked) {}

record Review(String name, String country, String date, int rating, LocalizedString text, String source) {}

/** Host-moderated stay review stored in DB (not catalog samples). */
@JsonIgnoreProperties(ignoreUnknown = true)
record ModeratedStayReview(
    String id,
    String slug,
    String name,
    String country,
    String date,
    int rating,
    LocalizedString text,
    boolean published,
    String createdAt,
    String bookingId
) {}

record GuestBookingReviewRequest(
    @Min(1) @Max(5) int rating,
    @NotNull LocalizedString text,
    @Size(max = 80) String country,
    @Size(max = 64) String slug
) {}

record GuestBookingReviewResponse(
    String reviewId,
    String slug,
    boolean published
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
    String createdAt,
    String bookingId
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
    String notes,
    /** north | central | south | any */
    String startRegion,
    /** relaxed | balanced | packed */
    String pace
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
    String guestMessage,
    String confirmationNumber,
    boolean depositRequested,
    String depositStatus,
    boolean confirmable,
    boolean canPayDeposit,
    int depositAmountUsd,
    boolean stripeCheckoutAvailable,
    LocalizedString depositInstructions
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
    boolean database,
    /** True when DATABASE_URL is set (even if init/connect failed). */
    boolean databaseConfigured
) {}

record AdminAnalyticsSelectionCount(String key, int count) {}

record AdminAnalyticsDailyPoint(String date, int inquiries, int plans) {}

record AdminAnalyticsInterestMix(
    int tour,
    int homestay,
    int both,
    @JsonProperty("package") int packageInterest
) {}

record AdminAnalyticsResponse(
    String from,
    String to,
    int inquiries,
    int statusNew,
    int statusReplied,
    int statusConfirmed,
    int statusClosed,
    int repliedRate,
    int confirmRate,
    double avgNights,
    int depositsPaidCount,
    int depositsPaidUsd,
    int tripPlans,
    int tripPlansAi,
    int tripPlansSample,
    int guestsTotal,
    int guestsNew,
    AdminAnalyticsInterestMix interestMix,
    List<AdminAnalyticsSelectionCount> topSelections,
    List<AdminAnalyticsDailyPoint> dailyVolume,
    int reachedReplied,
    int reachedConfirmed
) {}

/** Executive dashboard snapshot for admin overview. */
record AdminOverviewResponse(
    int guests,
    int homestays,
    int rooms,
    int packages,
    int tours,
    int inquiriesOpen,
    int inquiriesConfirmed,
    int inquiriesAll,
    int depositsPaidCount,
    int depositsPaidUsd,
    int guidesActive,
    int vehiclesAvailable,
    int ticketsOpen,
    int expensesPendingUsd
) {}

record AdminLoginRequest(String email, @NotBlank String password) {}

record AdminLoginResponse(boolean ok, String token, String role, String email) {}

record AdminContext(String adminId, String role, String email) {}

record GuestRegisterRequest(
    @NotBlank @Size(max = 120) String name,
    @NotBlank @Email String email,
    @NotBlank
    @Size(min = 8, max = 128)
    @Pattern(
        regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9\\s]).{8,128}$",
        message = "Password must include upper, lower, number, and symbol"
    )
    String password,
    @Size(max = 40) String phone
) {}

record GuestLoginRequest(
    @NotBlank @Email String email,
    @NotBlank String password
) {}

record GuestForgotPasswordRequest(
    @NotBlank @Email String email
) {}

record GuestResetPasswordRequest(
    @NotBlank String token,
    @NotBlank
    @Size(min = 8, max = 128)
    @Pattern(
        regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9\\s]).{8,128}$",
        message = "Password must include upper, lower, number, and symbol"
    )
    String password
) {}

record GuestAuthResponse(boolean ok, String token, GuestProfile user) {}

record GuestProfile(
    String id,
    String name,
    String email,
    String phone,
    boolean emailVerified,
    int pointsBalance,
    String createdAt,
    /** bronze | silver | gold */
    String loyaltyTier,
    /** 0 when already gold. */
    int pointsToNextTier,
    int lifetimePoints
) {}

record LoyaltyStatus(
    String tier,
    int lifetimePoints,
    int pointsToNextTier,
    /** Clients derive member prices as round(price * (1 - pct / 100)). */
    int memberDiscountPercent,
    /** Null when already gold. */
    String nextTier,
    /** Lifetime points needed for nextTier; null when already gold. */
    Integer nextTierAt
) {}

/**
 * Internal persisted guest user.
 * DB columns {@code password_hash} + {@code salt} store PBKDF2 hashes (never plaintext);
 * the same fields remain in JSON {@code payload} for compatibility. Never returned on GuestProfile.
 */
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

record CatalogSearchRequest(
    @NotBlank @Size(max = 400) String query,
    @NotBlank String kind
) {}

record FaqTurn(
    @Size(max = 20) String role,
    @Size(max = 800) String text
) {}

record FaqRequest(
    @NotBlank @Size(max = 500) String question,
    @NotBlank String locale,
    @Size(max = 8) List<FaqTurn> history
) {}

record FaqResponse(String answer, String href) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record CatalogSearchStayFilters(
    Integer guests,
    String neighborhood,
    String tag,
    String stayType,
    String q,
    String checkIn,
    String checkOut
) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record CatalogSearchTourFilters(
    String baseHub,
    String region,
    String format,
    String q
) {}

record CatalogSearchResponse(
    String source,
    String kind,
    LocalizedString understood,
    CatalogSearchStayFilters stays,
    CatalogSearchTourFilters tours
) {}

/** Saved co-traveler contact for faster booking forms (no passport data). */
@JsonIgnoreProperties(ignoreUnknown = true)
record GuestTraveler(
    String id,
    String userId,
    String name,
    String email,
    String phone,
    String createdAt
) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record GuestTravelerRequest(
    @NotBlank @Size(max = 120) String name,
    @NotBlank @Email @Size(max = 254) String email,
    @Size(max = 40) String phone
) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record PromoCode(
    String id,
    String code,
    int discountUsd,
    int maxRedemptions,
    int usedCount,
    boolean active,
    /** ISO instant; null means no expiry. */
    String expiresAt,
    String note,
    String createdAt
) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record PromoCodeCreateRequest(
    @NotBlank @Size(min = 3, max = 32) String code,
    @NotNull @Min(1) @Max(10000) Integer discountUsd,
    @NotNull @Min(1) @Max(1000000) Integer maxRedemptions,
    Boolean active,
    /** ISO instant or YYYY-MM-DD (expires end of that day UTC). */
    @Size(max = 40) String expiresAt,
    @Size(max = 500) String note
) {}

/** Null fields are left unchanged; send an empty expiresAt to clear the expiry. */
@JsonIgnoreProperties(ignoreUnknown = true)
record PromoCodeUpdateRequest(
    @Min(1) @Max(10000) Integer discountUsd,
    @Min(1) @Max(1000000) Integer maxRedemptions,
    Boolean active,
    @Size(max = 40) String expiresAt,
    @Size(max = 500) String note
) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record GuestPromoClaim(
    String id,
    String userId,
    String promoId,
    String code,
    int discountUsd,
    String claimedAt
) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record ClaimPromoRequest(@NotBlank @Size(max = 32) String code) {}

/** Persisted wishlist snapshot behind a public share token. */
@JsonIgnoreProperties(ignoreUnknown = true)
record SavedShareRecord(
    String token,
    String userId,
    List<SavedItem> items,
    String ownerFirstName,
    String createdAt
) {}

record PublicSavedShare(
    String ownerFirstName,
    List<SavedItem> items,
    String createdAt
) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record PriceAlert(
    String id,
    String userId,
    /** homestay | tour | package */
    String kind,
    String slug,
    String email,
    String createdAt,
    boolean active
) {
    static final List<String> KINDS = List.of("homestay", "tour", "package");
}

@JsonIgnoreProperties(ignoreUnknown = true)
record PriceAlertRequest(
    @NotBlank String kind,
    @NotBlank @Size(max = 120) String slug,
    @Email @Size(max = 254) String email
) {}

/** Refund, travel credit, or manual adjustment issued against a booking. */
@JsonIgnoreProperties(ignoreUnknown = true)
record PaymentCredit(
    String id,
    String userId,
    String bookingId,
    int amountUsd,
    /** refund | credit | adjustment */
    String kind,
    /** pending | issued | applied | void */
    String status,
    String note,
    String stripeRefundId,
    String createdAt,
    String updatedAt,
    /** Admin-only processing remarks (Stripe outcome); stripped from guest responses. */
    String opsNote
) {
    static final List<String> KINDS = List.of("refund", "credit", "adjustment");
    static final List<String> STATUSES = List.of("pending", "issued", "applied", "void");

    boolean isActive() {
        return !"void".equals(status);
    }

    boolean isSettled() {
        return "issued".equals(status) || "applied".equals(status);
    }

    PaymentCredit withStatus(String nextStatus, String at) {
        return new PaymentCredit(
            id, userId, bookingId, amountUsd, kind, nextStatus, note, stripeRefundId, createdAt, at, opsNote
        );
    }

    PaymentCredit forGuest() {
        return new PaymentCredit(
            id, userId, bookingId, amountUsd, kind, status, note, stripeRefundId, createdAt, updatedAt, null
        );
    }
}

@JsonIgnoreProperties(ignoreUnknown = true)
record AdminCreditRequest(
    @NotNull @Min(1) @Max(100000) Integer amountUsd,
    @NotBlank String kind,
    @Size(max = 500) String note
) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record AdminCreditStatusRequest(@NotBlank String status) {}

/** Card metadata only — the PAN never reaches this service. */
@JsonIgnoreProperties(ignoreUnknown = true)
record BillingMethod(
    String id,
    String userId,
    String stripePaymentMethodId,
    String brand,
    String last4,
    Integer expMonth,
    Integer expYear,
    String createdAt
) {}

record BillingSetupIntentResponse(String clientSecret, String customerId) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record BillingConfirmRequest(@NotBlank @Size(max = 255) String paymentMethodId) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record InquiryMessage(
    String id,
    String bookingId,
    /** guest | admin | system */
    String sender,
    String body,
    String createdAt,
    String adminEmail
) {
    static final List<String> SENDERS = List.of("guest", "admin", "system");
}

@JsonIgnoreProperties(ignoreUnknown = true)
record InquiryMessageRequest(@NotBlank @Size(max = 2000) String body) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record BrowseEvent(
    String id,
    String userId,
    /** homestay | tour | package */
    String kind,
    String slug,
    String createdAt
) {
    static final List<String> KINDS = List.of("homestay", "tour", "package");
}

@JsonIgnoreProperties(ignoreUnknown = true)
record BrowseEventRequest(
    @NotBlank String kind,
    @NotBlank @Size(max = 120) String slug
) {}

record Recommendation(String kind, String slug, String reason) {}

record RecommendationsResponse(List<Recommendation> items) {}

@JsonIgnoreProperties(ignoreUnknown = true)
record GuestPreferences(
    String userId,
    List<String> dietary,
    List<String> accessibility,
    Integer defaultGuests,
    String preferredStayType,
    String preferredNeighborhood,
    /** USD | VND | MMK */
    String currency,
    String notes,
    String updatedAt
) {
    static final List<String> CURRENCIES = List.of("USD", "VND", "MMK");
}

/** List items are capped at 20 entries of up to 40 characters each (checked in AccountService). */
@JsonIgnoreProperties(ignoreUnknown = true)
record GuestPreferencesRequest(
    List<String> dietary,
    List<String> accessibility,
    @Min(1) @Max(20) Integer defaultGuests,
    @Size(max = 40) String preferredStayType,
    @Size(max = 40) String preferredNeighborhood,
    @Size(max = 3) String currency,
    @Size(max = 1000) String notes
) {}

/** Room inventory under a homestay (admin ops). */
@JsonIgnoreProperties(ignoreUnknown = true)
record StayRoom(
    String id,
    String staySlug,
    String name,
    /** single | double | twin | family | dormitory | other */
    String roomType,
    int capacityAdults,
    int capacityChildren,
    List<String> facilities,
    int priceUsd,
    int inventoryCount,
    /** active | inactive | maintenance */
    String status,
    String notes,
    String imageUrl,
    String createdAt,
    String updatedAt
) {
    static final List<String> ROOM_TYPES =
        List.of("single", "double", "twin", "family", "dormitory", "suite", "deluxe", "other");
    static final List<String> STATUSES = List.of("active", "inactive", "maintenance", "unavailable");
}

@JsonIgnoreProperties(ignoreUnknown = true)
record StayRoomRequest(
    @NotBlank @Size(max = 80) String staySlug,
    @NotBlank @Size(max = 120) String name,
    @NotBlank String roomType,
    @NotNull @Min(1) @Max(20) Integer capacityAdults,
    @Min(0) @Max(20) Integer capacityChildren,
    List<@Size(max = 60) String> facilities,
    @NotNull @Min(0) @Max(100000) Integer priceUsd,
    @NotNull @Min(0) @Max(500) Integer inventoryCount,
    @NotBlank String status,
    @Size(max = 1000) String notes,
    @Size(max = 500) String imageUrl
) {}

/** Tour guide roster (admin ops). */
@JsonIgnoreProperties(ignoreUnknown = true)
record TourGuide(
    String id,
    String name,
    String email,
    String phone,
    List<String> languages,
    String specialization,
    Integer experienceYears,
    Integer dailyFeeUsd,
    /** active | inactive | suspended */
    String status,
    String notes,
    String createdAt,
    String updatedAt
) {
    static final List<String> STATUSES = List.of("active", "inactive", "suspended");
}

@JsonIgnoreProperties(ignoreUnknown = true)
record TourGuideRequest(
    @NotBlank @Size(max = 120) String name,
    @Email @Size(max = 200) String email,
    @Size(max = 40) String phone,
    List<@Size(max = 40) String> languages,
    @Size(max = 120) String specialization,
    @Min(0) @Max(60) Integer experienceYears,
    @Min(0) @Max(10000) Integer dailyFeeUsd,
    @NotBlank String status,
    @Size(max = 1000) String notes
) {}

/** Transport / vehicle roster (admin ops). */
@JsonIgnoreProperties(ignoreUnknown = true)
record TransportVehicle(
    String id,
    String label,
    String vehicleType,
    String plateNumber,
    String model,
    int capacity,
    String driverName,
    String driverPhone,
    Integer transferPriceUsd,
    /** available | assigned | maintenance | inactive */
    String status,
    String notes,
    String createdAt,
    String updatedAt
) {
    static final List<String> STATUSES =
        List.of("available", "assigned", "maintenance", "inactive");
}

@JsonIgnoreProperties(ignoreUnknown = true)
record TransportVehicleRequest(
    @NotBlank @Size(max = 120) String label,
    @NotBlank @Size(max = 60) String vehicleType,
    @Size(max = 40) String plateNumber,
    @Size(max = 80) String model,
    @NotNull @Min(1) @Max(60) Integer capacity,
    @Size(max = 120) String driverName,
    @Size(max = 40) String driverPhone,
    @Min(0) @Max(10000) Integer transferPriceUsd,
    @NotBlank String status,
    @Size(max = 1000) String notes
) {}

/** Operating expense line (admin finance). */
@JsonIgnoreProperties(ignoreUnknown = true)
record FinanceExpense(
    String id,
    /** ops | guide | transport | property | marketing | other */
    String category,
    double amountUsd,
    String description,
    /** ISO date YYYY-MM-DD */
    String incurredOn,
    /** pending | paid | void */
    String status,
    String notes,
    String createdAt,
    String updatedAt
) {
    static final List<String> CATEGORIES =
        List.of("ops", "guide", "transport", "property", "marketing", "other");
    static final List<String> STATUSES = List.of("pending", "paid", "void");
}

@JsonIgnoreProperties(ignoreUnknown = true)
record FinanceExpenseRequest(
    @NotBlank String category,
    @NotNull @Min(0) @Max(1000000) Double amountUsd,
    @NotBlank @Size(max = 400) String description,
    @NotBlank String incurredOn,
    @NotBlank String status,
    @Size(max = 1000) String notes
) {}

/** Guest / ops support ticket (admin). */
@JsonIgnoreProperties(ignoreUnknown = true)
record SupportTicket(
    String id,
    String subject,
    String guestName,
    String guestEmail,
    String bookingId,
    /** booking | payment | account | general */
    String category,
    /** low | normal | high */
    String priority,
    /** open | in_progress | resolved | closed */
    String status,
    String body,
    String adminNotes,
    String createdAt,
    String updatedAt
) {
    static final List<String> CATEGORIES =
        List.of("booking", "payment", "account", "general", "homestay", "trip", "cancellation");
    static final List<String> PRIORITIES = List.of("low", "normal", "high", "urgent");
    static final List<String> STATUSES =
        List.of("open", "in_progress", "pending", "resolved", "closed");
}

@JsonIgnoreProperties(ignoreUnknown = true)
record SupportTicketRequest(
    @NotBlank @Size(max = 200) String subject,
    @Size(max = 120) String guestName,
    @Email @Size(max = 200) String guestEmail,
    @Size(max = 80) String bookingId,
    @NotBlank String category,
    @NotBlank String priority,
    @NotBlank String status,
    @NotBlank @Size(max = 4000) String body,
    @Size(max = 2000) String adminNotes
) {}
