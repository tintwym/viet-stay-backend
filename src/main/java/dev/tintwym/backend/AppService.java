package dev.tintwym.backend;

import org.springframework.lang.Nullable;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Service;

@Service
public class AppService {
    private final List<Tour> seedTours = CatalogData.tours();
    private final List<Homestay> seedHomestays = CatalogData.homestays();
    private final List<TravelPackage> seedPackages = CatalogData.packages();
    private final List<BookingInquiry> bookings = new CopyOnWriteArrayList<>();
    private final List<TripPlanResponse> tripPlans = new CopyOnWriteArrayList<>();
    private final List<CalendarBlock> calendarBlocks = new CopyOnWriteArrayList<>();
    private final List<TourDeparture> tourDepartures = new CopyOnWriteArrayList<>();
    private final List<ModeratedStayReview> moderatedStayReviews = new CopyOnWriteArrayList<>();
    private final List<AppAlert> appAlerts = new CopyOnWriteArrayList<>();
    private final List<StayRoom> stayRooms = new CopyOnWriteArrayList<>();
    private final List<TourGuide> tourGuides = new CopyOnWriteArrayList<>();
    private final List<TransportVehicle> transportVehicles = new CopyOnWriteArrayList<>();
    private final List<FinanceExpense> financeExpenses = new CopyOnWriteArrayList<>();
    private final List<SupportTicket> supportTickets = new CopyOnWriteArrayList<>();
    private final java.util.concurrent.atomic.AtomicBoolean alertsSeeded =
        new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final int AUDIT_MEMORY_CAP = 500;
    private final List<AdminAuditEntry> auditEntries = new CopyOnWriteArrayList<>();
    private final Map<String, Tour> catalogTourOverrides = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Homestay> catalogHomestayOverrides = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, TravelPackage> catalogPackageOverrides = new java.util.concurrent.ConcurrentHashMap<>();
    private final DatabaseStore databaseStore;
    private final GeminiTripPlanner geminiTripPlanner;
    private final GeminiCatalogSearch geminiCatalogSearch;
    private final RateLimiter rateLimiter;
    private final InquiryNotifier inquiryNotifier;
    private final AccountService accountService;
    private final StripeDepositService stripeDepositService;
    private final SecureRandom secureRandom = new SecureRandom();

    @org.springframework.beans.factory.annotation.Autowired
    private AdminStore adminStore;

    public AppService(
        DatabaseStore databaseStore,
        GeminiTripPlanner geminiTripPlanner,
        GeminiCatalogSearch geminiCatalogSearch,
        RateLimiter rateLimiter,
        InquiryNotifier inquiryNotifier,
        AccountService accountService,
        StripeDepositService stripeDepositService
    ) {
        this.databaseStore = databaseStore;
        this.geminiTripPlanner = geminiTripPlanner;
        this.geminiCatalogSearch = geminiCatalogSearch;
        this.rateLimiter = rateLimiter;
        this.inquiryNotifier = inquiryNotifier;
        this.accountService = accountService;
        this.stripeDepositService = stripeDepositService;
        ensureAlertsSeeded();
    }

    public HealthResponse health() {
        List<Tour> tours = tours();
        List<Homestay> homestays = allHomestays();
        return new HealthResponse(
            true,
            "an-viet-api",
            tours.size(),
            homestays.size(),
            packages().size(),
            databaseStore.isReady() ? databaseStore.countBookings() : bookings.size(),
            databaseStore.isReady() ? databaseStore.countTripPlans() : tripPlans.size(),
            hasAiKey(),
            databaseStore.isReady(),
            databaseStore.isEnabled()
        );
    }

    public List<Tour> tours() {
        return mergeTours();
    }

    public List<Homestay> homestays() {
        return searchHomestays(null, null, null, null, null, null, null, null, null);
    }

    private List<Homestay> allHomestays() {
        return mergeHomestays();
    }

    public List<Homestay> searchHomestays(
        @Nullable Integer guests,
        @Nullable Integer minPrice,
        @Nullable Integer maxPrice,
        @Nullable String neighborhood,
        @Nullable String tag,
        @Nullable String q,
        @Nullable String checkIn,
        @Nullable String checkOut,
        @Nullable String stayType
    ) {
        String neighborhoodKey = neighborhood == null ? "" : neighborhood.trim().toLowerCase(Locale.ROOT);
        String tagKey = tag == null ? "" : tag.trim().toLowerCase(Locale.ROOT);
        String query = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        String stayTypeKey = stayType == null ? "" : stayType.trim().toLowerCase(Locale.ROOT);
        Set<String> unavailable = new java.util.HashSet<>();
        if (checkIn != null && checkOut != null && !checkIn.isBlank() && !checkOut.isBlank()) {
            validateDateRange(checkIn, checkOut);
            confirmedStayBookings().stream()
                .filter(item -> overlaps(item.checkIn(), item.checkOut(), checkIn, checkOut))
                .forEach(item -> unavailable.addAll(homestaySlugsForSelection(item.selection())));
            listCalendarBlocks(null).stream()
                .filter(block -> overlaps(block.start(), block.end(), checkIn, checkOut))
                .forEach(block -> unavailable.add(block.slug()));
        }

        return allHomestays().stream()
            .filter(stay -> !unavailable.contains(stay.slug()))
            .filter(stay -> guests == null || stay.maxGuests() >= guests)
            .filter(stay -> minPrice == null || stay.priceFromUsd() >= minPrice)
            .filter(stay -> maxPrice == null || stay.priceFromUsd() <= maxPrice)
            .filter(stay -> neighborhoodKey.isBlank()
                || stay.neighborhood().en().toLowerCase(Locale.ROOT).contains(neighborhoodKey)
                || stay.neighborhood().my().toLowerCase(Locale.ROOT).contains(neighborhoodKey))
            .filter(stay -> tagKey.isBlank()
                || stay.tags().stream().anyMatch(value -> value.equalsIgnoreCase(tagKey)))
            .filter(stay -> stayTypeKey.isBlank()
                || resolvedStayType(stay).equals(stayTypeKey))
            .filter(stay -> query.isBlank()
                || stay.title().en().toLowerCase(Locale.ROOT).contains(query)
                || stay.title().my().toLowerCase(Locale.ROOT).contains(query)
                || stay.summary().en().toLowerCase(Locale.ROOT).contains(query)
                || stay.neighborhood().en().toLowerCase(Locale.ROOT).contains(query)
                || stay.propertyType().toLowerCase(Locale.ROOT).contains(query))
            .toList();
    }

    public List<AppAlert> publicAlerts(@Nullable String from, @Nullable String to) {
        ensureAlertsSeeded();
        LocalDate start = parseAlertDate(from, LocalDate.now().minusDays(7));
        LocalDate end = parseAlertDate(to, LocalDate.now().plusDays(90));
        if (end.isBefore(start)) {
            throw new ApiException(400, "Invalid alert date range");
        }
        return listAppAlertsMerged().stream()
            .filter(AppAlert::isEnabled)
            .filter(alert -> !LocalDate.parse(alert.endDate()).isBefore(start)
                && !LocalDate.parse(alert.startDate()).isAfter(end))
            .sorted(Comparator.comparing(AppAlert::startDate))
            .toList();
    }

    public List<AppAlert> listAppAlertsAdmin() {
        ensureAlertsSeeded();
        return listAppAlertsMerged().stream()
            .sorted(Comparator.comparing(AppAlert::startDate).thenComparing(AppAlert::id))
            .toList();
    }

    public AppAlert createAppAlert(AdminContext actor, AppAlertRequest request) {
        AppAlert alert = buildAlertFromRequest(
            "alert_" + Instant.now().toEpochMilli() + "_"
                + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x1000, 0xffff)),
            request
        );
        appAlerts.removeIf(item -> item.id().equals(alert.id()));
        appAlerts.add(0, alert);
        if (databaseStore.isReady() && !databaseStore.saveAppAlert(alert)) {
            appAlerts.removeIf(item -> item.id().equals(alert.id()));
            throw new ApiException(503, "Could not save alert");
        }
        recordAudit(actor, "alert.create", "app_alert", alert.id(), alert.kind());
        return alert;
    }

    public AppAlert updateAppAlert(AdminContext actor, String id, AppAlertRequest request) {
        AppAlert existing = listAppAlertsMerged().stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Alert not found");
        AppAlert updated = buildAlertFromRequest(existing.id(), request);
        appAlerts.removeIf(item -> item.id().equals(id));
        appAlerts.add(0, updated);
        if (databaseStore.isReady() && !databaseStore.saveAppAlert(updated)) {
            throw new ApiException(503, "Could not update alert");
        }
        recordAudit(actor, "alert.update", "app_alert", id, updated.kind());
        return updated;
    }

    public void deleteAppAlert(AdminContext actor, String id) {
        AppAlert existing = listAppAlertsMerged().stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Alert not found");
        appAlerts.removeIf(item -> item.id().equals(id));
        if (databaseStore.isReady()) {
            databaseStore.deleteAppAlert(id);
        }
        recordAudit(actor, "alert.delete", "app_alert", id, existing.kind());
    }

    private AppAlert buildAlertFromRequest(String id, AppAlertRequest request) {
        String kind = normalizeAlertKind(request.kind());
        String severity = normalizeAlertSeverity(request.severity());
        validateAlertDateRange(request.startDate(), request.endDate());
        LocalizedString title = requireLocalized(request.title(), "title");
        LocalizedString body = requireLocalized(request.body(), "body");
        boolean enabled = request.enabled() == null || request.enabled();
        return new AppAlert(
            id,
            kind,
            title,
            body,
            request.startDate().trim(),
            request.endDate().trim(),
            severity,
            enabled
        );
    }

    private static String normalizeAlertKind(String raw) {
        String key = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!Set.of("holiday", "travel", "ops").contains(key)) {
            throw new ApiException(400, "kind must be holiday, travel, or ops");
        }
        return key;
    }

    private static String normalizeAlertSeverity(String raw) {
        String key = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!Set.of("info", "warn").contains(key)) {
            throw new ApiException(400, "severity must be info or warn");
        }
        return key;
    }

    private static LocalizedString requireLocalized(LocalizedString value, String field) {
        if (value == null || value.en() == null || value.en().isBlank()
            || value.my() == null || value.my().isBlank()) {
            throw new ApiException(400, field + " needs English and Myanmar text");
        }
        return new LocalizedString(value.en().trim(), value.my().trim(), value.vi());
    }

    private void validateAlertDateRange(String startDate, String endDate) {
        try {
            LocalDate start = LocalDate.parse(startDate.trim());
            LocalDate end = LocalDate.parse(endDate.trim());
            if (end.isBefore(start)) {
                throw new ApiException(400, "endDate must be on or after startDate");
            }
        } catch (ApiException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ApiException(400, "Invalid alert dates");
        }
    }

    private void ensureAlertsSeeded() {
        if (!alertsSeeded.compareAndSet(false, true)) {
            return;
        }
        List<AppAlert> db = databaseStore.isReady() ? databaseStore.listAppAlerts() : List.of();
        if (!db.isEmpty()) {
            appAlerts.clear();
            appAlerts.addAll(db);
            return;
        }
        if (!appAlerts.isEmpty()) {
            return;
        }
        for (AppAlert seed : AlertCatalog.all()) {
            appAlerts.add(seed);
            if (databaseStore.isReady()) {
                databaseStore.saveAppAlert(seed);
            }
        }
    }

    private List<AppAlert> listAppAlertsMerged() {
        List<AppAlert> db = databaseStore.isReady() ? databaseStore.listAppAlerts() : List.of();
        if (db.isEmpty()) {
            return appAlerts.stream().map(CatalogViDetails::fillAlert).toList();
        }
        Map<String, AppAlert> merged = new java.util.LinkedHashMap<>();
        db.forEach(item -> merged.put(item.id(), item));
        appAlerts.forEach(item -> merged.putIfAbsent(item.id(), item));
        return merged.values().stream().map(CatalogViDetails::fillAlert).toList();
    }

    private static String newOpsId(String prefix) {
        return prefix + Instant.now().toEpochMilli() + "_"
            + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x1000, 0xffff));
    }

    private static String nowIso() {
        return Instant.now().toString();
    }

    private static String normalizeEnum(String raw, List<String> allowed, String field) {
        String key = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!allowed.contains(key)) {
            throw new ApiException(400, field + " must be one of: " + String.join(", ", allowed));
        }
        return key;
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static List<String> cleanStringList(@Nullable List<String> raw, int maxItems, int maxLen) {
        if (raw == null || raw.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String item : raw) {
            if (item == null) continue;
            String trimmed = item.trim();
            if (trimmed.isEmpty()) continue;
            if (trimmed.length() > maxLen) {
                trimmed = trimmed.substring(0, maxLen);
            }
            out.add(trimmed);
            if (out.size() >= maxItems) break;
        }
        return List.copyOf(out);
    }

    private static void requireIsoDate(String raw, String field) {
        try {
            LocalDate.parse(raw.trim());
        } catch (Exception exception) {
            throw new ApiException(400, "Invalid " + field);
        }
    }

    private <T> List<T> mergeOps(
        String kind,
        Class<T> type,
        List<T> memory,
        java.util.function.Function<T, String> idOf
    ) {
        List<T> db = databaseStore.isReady() ? databaseStore.listOpsEntities(kind, type) : List.of();
        if (db.isEmpty()) {
            return List.copyOf(memory);
        }
        Map<String, T> merged = new java.util.LinkedHashMap<>();
        db.forEach(item -> merged.put(idOf.apply(item), item));
        memory.forEach(item -> merged.putIfAbsent(idOf.apply(item), item));
        return new ArrayList<>(merged.values());
    }

    public List<StayRoom> listStayRoomsAdmin(@Nullable String staySlug) {
        List<StayRoom> all = mergeOps("stay_room", StayRoom.class, stayRooms, StayRoom::id);
        if (staySlug == null || staySlug.isBlank()) {
            return all.stream()
                .sorted(Comparator.comparing(StayRoom::staySlug).thenComparing(StayRoom::name))
                .toList();
        }
        String slug = staySlug.trim();
        return all.stream()
            .filter(room -> slug.equals(room.staySlug()))
            .sorted(Comparator.comparing(StayRoom::name))
            .toList();
    }

    public StayRoom createStayRoom(AdminContext actor, StayRoomRequest request) {
        StayRoom room = buildStayRoom(newOpsId("room_"), request, nowIso(), nowIso());
        stayRooms.removeIf(item -> item.id().equals(room.id()));
        stayRooms.add(0, room);
        if (databaseStore.isReady() && !databaseStore.saveOpsEntity("stay_room", room.id(), room)) {
            stayRooms.removeIf(item -> item.id().equals(room.id()));
            throw new ApiException(503, "Could not save room");
        }
        recordAudit(actor, "room.create", "stay_room", room.id(), room.staySlug());
        return room;
    }

    public StayRoom updateStayRoom(AdminContext actor, String id, StayRoomRequest request) {
        StayRoom existing = listStayRoomsAdmin(null).stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Room not found");
        StayRoom updated = buildStayRoom(existing.id(), request, existing.createdAt(), nowIso());
        stayRooms.removeIf(item -> item.id().equals(id));
        stayRooms.add(0, updated);
        if (databaseStore.isReady() && !databaseStore.saveOpsEntity("stay_room", updated.id(), updated)) {
            throw new ApiException(503, "Could not update room");
        }
        recordAudit(actor, "room.update", "stay_room", id, updated.staySlug());
        return updated;
    }

    public void deleteStayRoom(AdminContext actor, String id) {
        StayRoom existing = listStayRoomsAdmin(null).stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Room not found");
        stayRooms.removeIf(item -> item.id().equals(id));
        if (databaseStore.isReady()) databaseStore.deleteOpsEntity(id);
        recordAudit(actor, "room.delete", "stay_room", id, existing.staySlug());
    }

    private StayRoom buildStayRoom(String id, StayRoomRequest request, String createdAt, String updatedAt) {
        String staySlug = request.staySlug().trim();
        boolean knownStay = mergeHomestays().stream().anyMatch(stay -> stay.slug().equals(staySlug));
        if (!knownStay) {
            throw new ApiException(400, "Unknown stay slug");
        }
        return new StayRoom(
            id,
            staySlug,
            request.name().trim(),
            normalizeEnum(request.roomType(), StayRoom.ROOM_TYPES, "roomType"),
            request.capacityAdults(),
            request.capacityChildren() == null ? 0 : request.capacityChildren(),
            cleanStringList(request.facilities(), 20, 60),
            request.priceUsd(),
            request.inventoryCount(),
            normalizeEnum(request.status(), StayRoom.STATUSES, "status"),
            blankToNull(request.notes()),
            blankToNull(request.imageUrl()),
            createdAt,
            updatedAt
        );
    }

    public List<TourGuide> listTourGuidesAdmin() {
        return mergeOps("tour_guide", TourGuide.class, tourGuides, TourGuide::id).stream()
            .sorted(Comparator.comparing(TourGuide::name, String.CASE_INSENSITIVE_ORDER))
            .toList();
    }

    public TourGuide createTourGuide(AdminContext actor, TourGuideRequest request) {
        TourGuide guide = buildTourGuide(newOpsId("guide_"), request, nowIso(), nowIso());
        tourGuides.removeIf(item -> item.id().equals(guide.id()));
        tourGuides.add(0, guide);
        if (databaseStore.isReady() && !databaseStore.saveOpsEntity("tour_guide", guide.id(), guide)) {
            tourGuides.removeIf(item -> item.id().equals(guide.id()));
            throw new ApiException(503, "Could not save guide");
        }
        recordAudit(actor, "guide.create", "tour_guide", guide.id(), guide.name());
        return guide;
    }

    public TourGuide updateTourGuide(AdminContext actor, String id, TourGuideRequest request) {
        TourGuide existing = listTourGuidesAdmin().stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Guide not found");
        TourGuide updated = buildTourGuide(existing.id(), request, existing.createdAt(), nowIso());
        tourGuides.removeIf(item -> item.id().equals(id));
        tourGuides.add(0, updated);
        if (databaseStore.isReady() && !databaseStore.saveOpsEntity("tour_guide", updated.id(), updated)) {
            throw new ApiException(503, "Could not update guide");
        }
        recordAudit(actor, "guide.update", "tour_guide", id, updated.name());
        return updated;
    }

    public void deleteTourGuide(AdminContext actor, String id) {
        TourGuide existing = listTourGuidesAdmin().stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Guide not found");
        tourGuides.removeIf(item -> item.id().equals(id));
        if (databaseStore.isReady()) databaseStore.deleteOpsEntity(id);
        recordAudit(actor, "guide.delete", "tour_guide", id, existing.name());
    }

    private TourGuide buildTourGuide(String id, TourGuideRequest request, String createdAt, String updatedAt) {
        return new TourGuide(
            id,
            request.name().trim(),
            blankToNull(request.email()),
            blankToNull(request.phone()),
            cleanStringList(request.languages(), 12, 40),
            blankToNull(request.specialization()),
            request.experienceYears(),
            request.dailyFeeUsd(),
            normalizeEnum(request.status(), TourGuide.STATUSES, "status"),
            blankToNull(request.notes()),
            createdAt,
            updatedAt
        );
    }

    public List<TransportVehicle> listTransportVehiclesAdmin() {
        return mergeOps("transport_vehicle", TransportVehicle.class, transportVehicles, TransportVehicle::id)
            .stream()
            .sorted(Comparator.comparing(TransportVehicle::label, String.CASE_INSENSITIVE_ORDER))
            .toList();
    }

    public TransportVehicle createTransportVehicle(AdminContext actor, TransportVehicleRequest request) {
        TransportVehicle vehicle = buildTransportVehicle(newOpsId("veh_"), request, nowIso(), nowIso());
        transportVehicles.removeIf(item -> item.id().equals(vehicle.id()));
        transportVehicles.add(0, vehicle);
        if (databaseStore.isReady() && !databaseStore.saveOpsEntity("transport_vehicle", vehicle.id(), vehicle)) {
            transportVehicles.removeIf(item -> item.id().equals(vehicle.id()));
            throw new ApiException(503, "Could not save vehicle");
        }
        recordAudit(actor, "vehicle.create", "transport_vehicle", vehicle.id(), vehicle.label());
        return vehicle;
    }

    public TransportVehicle updateTransportVehicle(
        AdminContext actor,
        String id,
        TransportVehicleRequest request
    ) {
        TransportVehicle existing = listTransportVehiclesAdmin().stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Vehicle not found");
        TransportVehicle updated = buildTransportVehicle(existing.id(), request, existing.createdAt(), nowIso());
        transportVehicles.removeIf(item -> item.id().equals(id));
        transportVehicles.add(0, updated);
        if (databaseStore.isReady() && !databaseStore.saveOpsEntity("transport_vehicle", updated.id(), updated)) {
            throw new ApiException(503, "Could not update vehicle");
        }
        recordAudit(actor, "vehicle.update", "transport_vehicle", id, updated.label());
        return updated;
    }

    public void deleteTransportVehicle(AdminContext actor, String id) {
        TransportVehicle existing = listTransportVehiclesAdmin().stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Vehicle not found");
        transportVehicles.removeIf(item -> item.id().equals(id));
        if (databaseStore.isReady()) databaseStore.deleteOpsEntity(id);
        recordAudit(actor, "vehicle.delete", "transport_vehicle", id, existing.label());
    }

    private TransportVehicle buildTransportVehicle(
        String id,
        TransportVehicleRequest request,
        String createdAt,
        String updatedAt
    ) {
        return new TransportVehicle(
            id,
            request.label().trim(),
            request.vehicleType().trim(),
            blankToNull(request.plateNumber()),
            blankToNull(request.model()),
            request.capacity(),
            blankToNull(request.driverName()),
            blankToNull(request.driverPhone()),
            request.transferPriceUsd(),
            normalizeEnum(request.status(), TransportVehicle.STATUSES, "status"),
            blankToNull(request.notes()),
            createdAt,
            updatedAt
        );
    }

    public List<FinanceExpense> listFinanceExpensesAdmin() {
        return mergeOps("finance_expense", FinanceExpense.class, financeExpenses, FinanceExpense::id).stream()
            .sorted(Comparator.comparing(FinanceExpense::incurredOn).reversed())
            .toList();
    }

    public FinanceExpense createFinanceExpense(AdminContext actor, FinanceExpenseRequest request) {
        FinanceExpense expense = buildFinanceExpense(newOpsId("exp_"), request, nowIso(), nowIso());
        financeExpenses.removeIf(item -> item.id().equals(expense.id()));
        financeExpenses.add(0, expense);
        if (databaseStore.isReady() && !databaseStore.saveOpsEntity("finance_expense", expense.id(), expense)) {
            financeExpenses.removeIf(item -> item.id().equals(expense.id()));
            throw new ApiException(503, "Could not save expense");
        }
        recordAudit(actor, "expense.create", "finance_expense", expense.id(), expense.category());
        return expense;
    }

    public FinanceExpense updateFinanceExpense(AdminContext actor, String id, FinanceExpenseRequest request) {
        FinanceExpense existing = listFinanceExpensesAdmin().stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Expense not found");
        FinanceExpense updated = buildFinanceExpense(existing.id(), request, existing.createdAt(), nowIso());
        financeExpenses.removeIf(item -> item.id().equals(id));
        financeExpenses.add(0, updated);
        if (databaseStore.isReady() && !databaseStore.saveOpsEntity("finance_expense", updated.id(), updated)) {
            throw new ApiException(503, "Could not update expense");
        }
        recordAudit(actor, "expense.update", "finance_expense", id, updated.category());
        return updated;
    }

    public void deleteFinanceExpense(AdminContext actor, String id) {
        FinanceExpense existing = listFinanceExpensesAdmin().stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Expense not found");
        financeExpenses.removeIf(item -> item.id().equals(id));
        if (databaseStore.isReady()) databaseStore.deleteOpsEntity(id);
        recordAudit(actor, "expense.delete", "finance_expense", id, existing.category());
    }

    private FinanceExpense buildFinanceExpense(
        String id,
        FinanceExpenseRequest request,
        String createdAt,
        String updatedAt
    ) {
        requireIsoDate(request.incurredOn(), "incurredOn");
        return new FinanceExpense(
            id,
            normalizeEnum(request.category(), FinanceExpense.CATEGORIES, "category"),
            request.amountUsd(),
            request.description().trim(),
            request.incurredOn().trim(),
            normalizeEnum(request.status(), FinanceExpense.STATUSES, "status"),
            blankToNull(request.notes()),
            createdAt,
            updatedAt
        );
    }

    public List<SupportTicket> listSupportTicketsAdmin(@Nullable String status) {
        List<SupportTicket> all = mergeOps("support_ticket", SupportTicket.class, supportTickets, SupportTicket::id);
        List<SupportTicket> filtered = all;
        if (status != null && !status.isBlank()) {
            String key = status.trim().toLowerCase(Locale.ROOT);
            filtered = all.stream().filter(item -> key.equals(item.status())).toList();
        }
        return filtered.stream()
            .sorted(Comparator.comparing(SupportTicket::updatedAt).reversed())
            .toList();
    }

    public SupportTicket createSupportTicket(AdminContext actor, SupportTicketRequest request) {
        SupportTicket ticket = buildSupportTicket(newOpsId("tkt_"), request, nowIso(), nowIso());
        supportTickets.removeIf(item -> item.id().equals(ticket.id()));
        supportTickets.add(0, ticket);
        if (databaseStore.isReady() && !databaseStore.saveOpsEntity("support_ticket", ticket.id(), ticket)) {
            supportTickets.removeIf(item -> item.id().equals(ticket.id()));
            throw new ApiException(503, "Could not save ticket");
        }
        recordAudit(actor, "ticket.create", "support_ticket", ticket.id(), ticket.category());
        return ticket;
    }

    public SupportTicket updateSupportTicket(AdminContext actor, String id, SupportTicketRequest request) {
        SupportTicket existing = listSupportTicketsAdmin(null).stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Ticket not found");
        SupportTicket updated = buildSupportTicket(existing.id(), request, existing.createdAt(), nowIso());
        supportTickets.removeIf(item -> item.id().equals(id));
        supportTickets.add(0, updated);
        if (databaseStore.isReady() && !databaseStore.saveOpsEntity("support_ticket", updated.id(), updated)) {
            throw new ApiException(503, "Could not update ticket");
        }
        recordAudit(actor, "ticket.update", "support_ticket", id, updated.status());
        return updated;
    }

    public void deleteSupportTicket(AdminContext actor, String id) {
        SupportTicket existing = listSupportTicketsAdmin(null).stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Ticket not found");
        supportTickets.removeIf(item -> item.id().equals(id));
        if (databaseStore.isReady()) databaseStore.deleteOpsEntity(id);
        recordAudit(actor, "ticket.delete", "support_ticket", id, existing.subject());
    }

    private SupportTicket buildSupportTicket(
        String id,
        SupportTicketRequest request,
        String createdAt,
        String updatedAt
    ) {
        return new SupportTicket(
            id,
            request.subject().trim(),
            blankToNull(request.guestName()),
            blankToNull(request.guestEmail()),
            blankToNull(request.bookingId()),
            normalizeEnum(request.category(), SupportTicket.CATEGORIES, "category"),
            normalizeEnum(request.priority(), SupportTicket.PRIORITIES, "priority"),
            normalizeEnum(request.status(), SupportTicket.STATUSES, "status"),
            request.body().trim(),
            blankToNull(request.adminNotes()),
            createdAt,
            updatedAt
        );
    }

    private static LocalDate parseAlertDate(@Nullable String raw, LocalDate fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (Exception ex) {
            throw new ApiException(400, "Invalid date");
        }
    }

    static String resolvedStayType(Homestay stay) {
        String type = stay.stayType();
        if (type == null || type.isBlank()) {
            return "homestay";
        }
        String key = type.trim().toLowerCase(Locale.ROOT);
        return "hotel".equals(key) ? "hotel" : "homestay";
    }

    public @Nullable Tour getTour(String slug) {
        return tours().stream().filter(item -> item.slug().equals(slug)).findFirst().orElse(null);
    }

    public @Nullable Homestay getHomestay(String slug) {
        return allHomestays().stream().filter(item -> item.slug().equals(slug)).findFirst().orElse(null);
    }

    public List<BookingTarget> bookingTargets() {
        List<BookingTarget> targets = new ArrayList<>();
        tours().forEach(tour -> targets.add(new BookingTarget("tour:" + tour.slug(), "tour", tour.title())));
        allHomestays().forEach(stay -> targets.add(new BookingTarget("homestay:" + stay.slug(), "homestay", stay.title())));
        packages().stream()
            .filter(this::packageInquiryOpen)
            .forEach(pkg -> targets.add(new BookingTarget("package:" + pkg.slug(), "package", pkg.title())));
        return targets;
    }

    private boolean packageInquiryOpen(TravelPackage pkg) {
        return pkg == null || pkg.inquiryOpen() == null || Boolean.TRUE.equals(pkg.inquiryOpen());
    }

    public List<TravelPackage> packages() {
        return mergePackages();
    }

    public @Nullable TravelPackage getPackage(String slug) {
        return packages().stream().filter(item -> item.slug().equals(slug)).findFirst().orElse(null);
    }

    private static final Map<String, String> CONTACT_METHODS = Map.of(
        "email", "Email",
        "whatsapp", "WhatsApp",
        "zalo", "Zalo",
        "phone", "Phone call"
    );

    /** Keeps guest preferences in the inquiry notes so ops sees them everywhere. */
    private @Nullable String inquiryMessage(BookingRequest request, @Nullable String contactMethod) {
        List<String> prefs = new ArrayList<>();
        if (Boolean.TRUE.equals(request.flexibleDates())) prefs.add("Flexible dates: yes");
        // Email is the default channel, so only call it out when a phone number is also given.
        if (contactMethod != null && (!"email".equals(contactMethod) || trimToNull(request.phone()) != null)) {
            prefs.add("Preferred contact: " + CONTACT_METHODS.get(contactMethod));
        }
        String notes = trimToNull(request.message());
        if (prefs.isEmpty()) return notes;
        String header = String.join("\n", prefs);
        return notes == null ? header : header + "\n\n" + notes;
    }

    public BookingInquiry createBooking(
        BookingRequest request,
        String clientKey,
        @Nullable String authorization
    ) {
        return createBooking(request, clientKey, authorization, null);
    }

    public synchronized BookingInquiry createBooking(
        BookingRequest request,
        String clientKey,
        @Nullable String authorization,
        @Nullable String cookieToken
    ) {
        validateDateRange(request.checkIn(), request.checkOut());
        if (!List.of("tour", "homestay", "both", "package").contains(request.interest())) {
            throw new ApiException(400, "Invalid booking interest");
        }
        String contactMethod = trimToNull(request.contactMethod());
        if (contactMethod != null) {
            contactMethod = contactMethod.toLowerCase(Locale.ROOT);
            if (!CONTACT_METHODS.containsKey(contactMethod)) {
                throw new ApiException(400, "Invalid contact method");
            }
            if (!"email".equals(contactMethod) && trimToNull(request.phone()) == null) {
                throw new ApiException(400, "Phone is required for this contact method");
            }
        }
        rateLimiter.check("booking:" + clientKey, 5, 10 * 60_000L);

        String selection = trimToNull(request.selection());
        if (selection != null && selection.startsWith("package:")) {
            String slug = selection.substring("package:".length());
            TravelPackage pkg = getPackage(slug);
            if (pkg == null) {
                throw new ApiException(400, "Unknown selection");
            }
            if (!packageInquiryOpen(pkg)) {
                throw new ApiException(409, "This package is not open for inquiries");
            }
        } else if (selection != null && bookingTargets().stream().noneMatch(target -> target.value().equals(selection))) {
            throw new ApiException(400, "Unknown selection");
        }
        AdminRules.checkBookingRules(adminStore, request, selection);
        if (selection != null && selection.startsWith("homestay:")) {
            String slug = selection.substring("homestay:".length());
            if (overlapsBooked(slug, request.checkIn(), request.checkOut())) {
                throw new ApiException(409, "Those dates are already booked for this stay");
            }
        }
        if (selection != null && selection.startsWith("package:")) {
            String slug = selection.substring("package:".length());
            TravelPackage pkg = getPackage(slug);
            if (pkg == null) {
                throw new ApiException(400, "Unknown package selection");
            }
            if (!packageInquiryOpen(pkg)) {
                throw new ApiException(409, "This package is not open for inquiries");
            }
            assertPackageScheduleOpen(selection, request.checkIn(), request.guests());
            for (PackageItem item : pkg.items()) {
                if ("homestay".equals(item.kind()) && overlapsBooked(item.slug(), request.checkIn(), request.checkOut())) {
                    throw new ApiException(409, "Those dates are already booked for a stay in this package");
                }
                if ("tour".equals(item.kind())) {
                    assertTourDepartureCapacity(item.slug(), request.checkIn(), request.guests(), true);
                }
            }
        }
        if (selection != null && selection.startsWith("tour:")) {
            String slug = selection.substring("tour:".length());
            assertTourDepartureCapacity(slug, request.checkIn(), request.guests(), true);
        }

        GuestUserRecord guest = optionalGuest(authorization, cookieToken);

        String now = Instant.now().toString();
        String id = "bk_" + Instant.now().toEpochMilli() + "_" + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x1000, 0xffff));
        // Bots fill the hidden "website" field; answer like a success but keep nothing.
        if (request.website() != null && !request.website().isBlank()) {
            return new BookingInquiry(
                id, "", "", null, request.interest(), null, request.checkIn(), request.checkOut(), request.guests(),
                null, now, "new", now, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null
            );
        }

        String userId = guest != null ? guest.id() : null;
        if (userId == null) {
            GuestUserRecord byEmail = accountService.findUserByEmail(request.email().trim().toLowerCase(Locale.ROOT));
            if (byEmail != null) userId = byEmail.id();
        }

        String promoCode = trimToNull(request.promoCode());
        int promoDiscount = 0;
        if (promoCode != null) {
            // Validate the promo before a points redemption is consumed.
            if (guest == null) throw new ApiException(401, "Login required to use a promo code");
            PromoCode promo = accountService.usablePromo(promoCode);
            accountService.checkPromoEligible(promo, guest.id());
            promoDiscount = promoDiscountFor(promo, guest.id(), selection, request.checkIn(), request.checkOut(), request.guests());
            if (selection == null && "percent".equals(AdminStore.str(adminStore.get("promos", promo.id()), "type"))) {
                throw new ApiException(400, "This promo code needs a tour, stay, or package to be selected");
            }
        }
        Redemption redemption = null;
        Integer discountUsd = null;
        String redemptionId = trimToNull(request.redemptionId());
        if (redemptionId != null) {
            if (userId == null) throw new ApiException(401, "Login required to use points");
            redemption = accountService.attachRedemptionToBooking(redemptionId, userId, id);
            discountUsd = redemption.discountUsd();
        }
        if (promoCode != null) {
            accountService.promoClaimForBooking(guest.id(), promoCode);
            discountUsd = discountUsd == null ? promoDiscount : Math.max(discountUsd, promoDiscount);
        }

        BookingInquiry inquiry = new BookingInquiry(
            id,
            request.name().trim(),
            request.email().trim(),
            trimToNull(request.phone()),
            request.interest(),
            selection,
            request.checkIn(),
            request.checkOut(),
            request.guests(),
            inquiryMessage(request, contactMethod),
            now,
            "new",
            now,
            userId,
            null,
            redemption == null ? null : redemption.id(),
            discountUsd,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null
        );
        bookings.add(0, inquiry);
        if (databaseStore.isReady() && !databaseStore.saveBooking(inquiry)) {
            bookings.removeIf(item -> item.id().equals(inquiry.id()));
            throw new ApiException(503, "Could not save inquiry. Please try again.");
        }
        inquiryNotifier.notifyNewInquiry(inquiry, selectionLabel(selection));
        if (selection != null && AdminStore.bool(adminStore.settings(), "autoConfirm", false)) {
            try {
                return updateBookingStatus(AdminRules.SYSTEM, id, "confirmed", null, null, null, null, null, null, null);
            } catch (ApiException exception) {
                return inquiry;
            }
        }
        return inquiry;
    }

    public void recordAudit(AdminContext actor, String action, String entityType, String entityId, @Nullable String detail) {
        if (actor == null) return;
        String now = Instant.now().toString();
        AdminAuditEntry entry = new AdminAuditEntry(
            "aud_" + Instant.now().toEpochMilli() + "_" + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x1000, 0xffff)),
            actor.email() == null || actor.email().isBlank() ? actor.adminId() : actor.email(),
            actor.role(),
            action,
            entityType,
            entityId,
            detail,
            now
        );
        auditEntries.add(0, entry);
        while (auditEntries.size() > AUDIT_MEMORY_CAP) {
            auditEntries.remove(auditEntries.size() - 1);
        }
        if (databaseStore.isReady()) {
            databaseStore.saveAuditEntry(entry);
        }
    }

    public void recordAudit(AdminContext actor, String action, String entityType, String entityId) {
        recordAudit(actor, action, entityType, entityId, null);
    }

    public List<AdminAuditEntry> auditLog(int limit) {
        int cap = Math.min(Math.max(limit, 1), 1000);
        if (databaseStore.isReady()) {
            List<AdminAuditEntry> db = databaseStore.listAuditEntries(cap);
            if (!db.isEmpty()) {
                return db;
            }
        }
        return auditEntries.stream().limit(cap).toList();
    }

    public AdminOverviewResponse adminOverview() {
        List<BookingInquiry> all = bookings();
        int open = 0;
        int confirmed = 0;
        int depositsPaidCount = 0;
        int depositsPaidUsd = 0;
        for (BookingInquiry item : all) {
            String status = item.statusOrNew();
            if ("new".equals(status) || "replied".equals(status)) open += 1;
            if ("confirmed".equals(status)) confirmed += 1;
            if ("paid".equals(item.depositStatusOrNone())) {
                depositsPaidCount += 1;
                depositsPaidUsd += item.depositAmountUsd() == null ? 0 : item.depositAmountUsd();
            }
        }
        int guidesActive = (int) listTourGuidesAdmin().stream().filter(g -> "active".equals(g.status())).count();
        int vehiclesAvailable = (int) listTransportVehiclesAdmin().stream()
            .filter(v -> "available".equals(v.status()))
            .count();
        int ticketsOpen = (int) listSupportTicketsAdmin(null).stream()
            .filter(t -> "open".equals(t.status()) || "in_progress".equals(t.status()))
            .count();
        int expensesPendingUsd = (int) Math.round(
            listFinanceExpensesAdmin().stream()
                .filter(e -> "pending".equals(e.status()))
                .mapToDouble(FinanceExpense::amountUsd)
                .sum()
        );
        return new AdminOverviewResponse(
            accountService.listGuests().size(),
            allHomestays().size(),
            listStayRoomsAdmin(null).size(),
            packages().size(),
            tours().size(),
            open,
            confirmed,
            all.size(),
            depositsPaidCount,
            depositsPaidUsd,
            guidesActive,
            vehiclesAvailable,
            ticketsOpen,
            expensesPendingUsd
        );
    }

    public synchronized BookingInquiry createAdminBooking(AdminContext actor, AdminCreateBookingRequest request) {
        String now = Instant.now().toString();
        String id = "bk_" + Instant.now().toEpochMilli() + "_"
            + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x1000, 0xffff));
        String selection = blankToNull(request.selection());
        validateDateRange(request.checkIn().trim(), request.checkOut().trim());
        GuestUserRecord linked = accountService.findUserByEmail(request.email().trim().toLowerCase(Locale.ROOT));
        BookingInquiry inquiry = new BookingInquiry(
            id,
            request.name().trim(),
            request.email().trim().toLowerCase(Locale.ROOT),
            blankToNull(request.phone()),
            request.interest().trim(),
            selection,
            request.checkIn().trim(),
            request.checkOut().trim(),
            request.guests(),
            blankToNull(request.message()),
            now,
            "new",
            now,
            linked == null ? null : linked.id(),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            blankToNull(request.roomId()),
            blankToNull(request.guideId()),
            blankToNull(request.vehicleId())
        );
        String tourSlug = tourSlugFromBooking(inquiry);
        if (tourSlug != null) assertTourDepartureCapacity(tourSlug, inquiry.checkIn(), inquiry.guests(), false);
        bookings.add(0, inquiry);
        if (databaseStore.isReady() && !databaseStore.saveBooking(inquiry)) {
            bookings.removeIf(item -> item.id().equals(inquiry.id()));
            throw new ApiException(503, "Could not save inquiry");
        }
        recordAudit(actor, "booking.create", "booking", inquiry.id(), inquiry.email());
        return inquiry;
    }

    public synchronized BookingInquiry updateBookingAssignment(
        AdminContext actor,
        String id,
        BookingAssignmentRequest request
    ) {
        BookingInquiry current = findBookingOrThrow(id);
        BookingInquiry updated = current.withAssignments(
            blankToNull(request.roomId()),
            blankToNull(request.guideId()),
            blankToNull(request.vehicleId())
        );
        bookings.replaceAll(item -> item.id().equals(id) ? updated : item);
        if (databaseStore.isReady() && !databaseStore.updateBooking(updated)) {
            throw new ApiException(503, "Could not update assignment");
        }
        recordAudit(actor, "booking.assign", "booking", id, null);
        return updated;
    }

    private BookingInquiry findBookingOrThrow(String id) {
        BookingInquiry current = databaseStore.isReady()
            ? databaseStore.findBooking(id)
            : bookings.stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
        if (current == null) {
            current = bookings.stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
        }
        if (current == null) throw new ApiException(404, "Booking not found");
        return current;
    }

    public synchronized BookingInquiry updateBookingStatus(
        AdminContext actor,
        String id,
        String status,
        String hostItineraryNotes,
        String replyChannel,
        @Nullable Boolean confirmable,
        @Nullable Boolean depositRequested,
        @Nullable String roomId,
        @Nullable String guideId,
        @Nullable String vehicleId
    ) {
        String next = status.trim().toLowerCase(Locale.ROOT);
        if (!BookingInquiry.STATUSES.contains(next)) {
            throw new ApiException(400, "Invalid status");
        }
        BookingInquiry current = findBookingOrThrow(id);
        if ("confirmed".equals(next) && !"confirmed".equals(current.statusOrNew())) {
            for (String staySlug : homestaySlugsForSelection(current.selection())) {
                if (overlapsBooked(staySlug, current.checkIn(), current.checkOut())) {
                    throw new ApiException(409, "Another confirmed booking already covers these dates");
                }
            }
            String tourSlug = tourSlugFromBooking(current);
            if (tourSlug != null) {
                assertTourDepartureNotOverbooked(tourSlug, current.checkIn());
            }
        }
        String now = Instant.now().toString();
        BookingInquiry updated = current.withStatus(next, now);
        if (hostItineraryNotes != null) {
            updated = updated.withHostItineraryNotes(trimToNull(hostItineraryNotes));
        }
        String channel = trimToNull(replyChannel);
        if ("replied".equals(next)) {
            updated = updated.withReplyActivity(now, channel != null ? channel : "mark");
        } else if (channel != null) {
            updated = updated.withReplyActivity(now, channel);
            if ("new".equals(current.statusOrNew())) {
                updated = updated.withStatus("replied", now);
            }
        }
        if (confirmable != null) {
            updated = updated.withConfirmable(confirmable);
        }
        if (depositRequested != null) {
            updated = updated.withDepositRequested(depositRequested);
        }
        if (roomId != null || guideId != null || vehicleId != null) {
            updated = updated.withAssignments(
                roomId != null ? blankToNull(roomId) : updated.roomId(),
                guideId != null ? blankToNull(guideId) : updated.guideId(),
                vehicleId != null ? blankToNull(vehicleId) : updated.vehicleId()
            );
        }
        if ("confirmed".equals(next) && !"confirmed".equals(current.statusOrNew())) {
            accountService.awardForConfirmedBooking(updated);
            if (updated.userId() != null) {
                updated = updated.withPointsAwarded(accountService.pointsPerConfirmed());
            }
            if (updated.confirmationNumber() == null || updated.confirmationNumber().isBlank()) {
                updated = updated.withConfirmationNumber(stripeDepositService.newConfirmationNumber());
            }
        }
        BookingInquiry finalUpdated = updated;
        pinDepositPaidAt(current, finalUpdated);
        bookings.replaceAll(item -> item.id().equals(id) ? finalUpdated : item);
        if (databaseStore.isReady() && !databaseStore.updateBooking(finalUpdated)) {
            throw new ApiException(503, "Could not update booking. Please try again.");
        }
        String prevStatus = current.statusOrNew();
        if (!next.equals(prevStatus)) {
            recordAudit(actor, "booking.status", "booking", id, prevStatus + "→" + next);
        }
        String finalStatus = finalUpdated.statusOrNew();
        if (!finalStatus.equals(prevStatus) && "confirmed".equals(prevStatus) && "canceled".equals(finalStatus)) {
            accountService.reversePointsForCanceledBooking(current);
        }
        if (!finalStatus.equals(prevStatus) && ("replied".equals(finalStatus) || "confirmed".equals(finalStatus))) {
            inquiryNotifier.notifyGuestStatusChange(finalUpdated, selectionLabel(finalUpdated.selection()), finalStatus);
        }
        return finalUpdated;
    }

    public Availability availability(String slug) {
        if (getHomestay(slug) == null) {
            throw new ApiException(404, "Homestay not found");
        }
        List<DateRange> booked = new ArrayList<>(confirmedStayBookings().stream()
            .filter(item -> homestaySlugsForSelection(item.selection()).contains(slug))
            .map(item -> new DateRange(item.checkIn(), item.checkOut()))
            .toList());
        listCalendarBlocks(slug).forEach(block -> booked.add(new DateRange(block.start(), block.end())));
        booked.sort(Comparator.comparing(DateRange::start));
        return new Availability(slug, booked);
    }

    public List<Review> reviews(String slug) {
        if (getHomestay(slug) == null) {
            throw new ApiException(404, "Homestay not found");
        }
        List<Review> moderated = moderatedReviews(slug);
        if (!moderated.isEmpty()) {
            return moderated;
        }
        // No published host-moderated rows yet — fall back to catalog samples
        // (frontend labels these as examples, not verified stays).
        return CatalogData.reviews().getOrDefault(slug, List.of()).stream()
            .map(CatalogViDetails::fillReview)
            .toList();
    }

    public Homestay publicHomestay(String slug) {
        Homestay stay = getHomestay(slug);
        return stay == null ? null : guestHomestayView(stay);
    }

    public List<Homestay> publicHomestays(
        @Nullable Integer guests,
        @Nullable Integer minPrice,
        @Nullable Integer maxPrice,
        @Nullable String neighborhood,
        @Nullable String tag,
        @Nullable String q,
        @Nullable String checkIn,
        @Nullable String checkOut,
        @Nullable String stayType
    ) {
        return searchHomestays(guests, minPrice, maxPrice, neighborhood, tag, q, checkIn, checkOut, stayType)
            .stream()
            .map(this::guestHomestayView)
            .toList();
    }

    private List<Review> moderatedReviews(String slug) {
        return listModeratedStayReviews(slug).stream()
            .filter(ModeratedStayReview::published)
            .map(this::toGuestReview)
            .sorted(Comparator.comparing(Review::date).reversed())
            .toList();
    }

    private Review toGuestReview(ModeratedStayReview review) {
        return new Review(
            review.name(),
            review.country(),
            review.date(),
            review.rating(),
            review.text(),
            "moderated"
        );
    }

    public List<AdminStayReview> listStayReviewsAdmin(@Nullable String slug) {
        String slugKey = slug == null ? null : slug.trim();
        List<AdminStayReview> rows = new ArrayList<>();
        CatalogData.reviews().forEach((staySlug, samples) -> {
            if (slugKey != null && !slugKey.isBlank() && !staySlug.equals(slugKey)) {
                return;
            }
            for (int index = 0; index < samples.size(); index++) {
                Review sample = samples.get(index);
                rows.add(new AdminStayReview(
                    "sample:" + staySlug + ":" + index,
                    staySlug,
                    sample.name(),
                    sample.country(),
                    sample.date(),
                    sample.rating(),
                    sample.text(),
                    false,
                    "sample",
                    false,
                    null,
                    null
                ));
            }
        });
        listModeratedStayReviews(slugKey).forEach(review -> rows.add(new AdminStayReview(
            review.id(),
            review.slug(),
            review.name(),
            review.country(),
            review.date(),
            review.rating(),
            review.text(),
            review.published(),
            "moderated",
            true,
            review.createdAt(),
            review.bookingId()
        )));
        rows.sort(Comparator
            .comparing(AdminStayReview::slug)
            .thenComparing(item -> "sample".equals(item.source()) ? 0 : 1)
            .thenComparing(AdminStayReview::date, Comparator.reverseOrder()));
        return rows;
    }

    public ModeratedStayReview createStayReview(AdminContext actor, StayReviewUpsertRequest request) {
        validateStayReviewRequest(request);
        ModeratedStayReview review = new ModeratedStayReview(
            "rev_" + Instant.now().toEpochMilli() + "_" + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x1000, 0xffff)),
            request.slug().trim(),
            request.name().trim(),
            request.country().trim(),
            request.date().trim(),
            request.rating(),
            normalizeReviewText(request.text()),
            request.published(),
            Instant.now().toString(),
            null
        );
        moderatedStayReviews.add(0, review);
        if (databaseStore.isReady() && !databaseStore.saveModeratedStayReview(review)) {
            moderatedStayReviews.removeIf(item -> item.id().equals(review.id()));
            throw new ApiException(503, "Could not save stay review");
        }
        recordAudit(actor, "review.create", "stay_review", review.id(), review.slug());
        return review;
    }

    public ModeratedStayReview updateStayReview(AdminContext actor, String id, StayReviewUpsertRequest request) {
        if (id == null || id.isBlank() || id.startsWith("sample:")) {
            throw new ApiException(400, "Cannot update sample review");
        }
        validateStayReviewRequest(request);
        ModeratedStayReview existing = listModeratedStayReviews(null).stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Stay review not found");
        ModeratedStayReview updated = new ModeratedStayReview(
            existing.id(),
            request.slug().trim(),
            request.name().trim(),
            request.country().trim(),
            request.date().trim(),
            request.rating(),
            normalizeReviewText(request.text()),
            request.published(),
            existing.createdAt(),
            existing.bookingId()
        );
        moderatedStayReviews.removeIf(item -> item.id().equals(id));
        moderatedStayReviews.add(0, updated);
        if (databaseStore.isReady()) {
            boolean saved = databaseStore.updateModeratedStayReview(updated)
                || databaseStore.saveModeratedStayReview(updated);
            if (!saved) {
                throw new ApiException(503, "Could not update stay review");
            }
        }
        recordAudit(actor, "review.update", "stay_review", id, updated.slug());
        return updated;
    }

    public ModeratedStayReview setStayReviewPublished(AdminContext actor, String id, boolean published) {
        if (id == null || id.isBlank() || id.startsWith("sample:")) {
            throw new ApiException(400, "Cannot update sample review");
        }
        ModeratedStayReview existing = listModeratedStayReviews(null).stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Stay review not found");
        if (existing.published() == published) return existing;
        ModeratedStayReview updated = new ModeratedStayReview(
            existing.id(),
            existing.slug(),
            existing.name(),
            existing.country(),
            existing.date(),
            existing.rating(),
            existing.text(),
            published,
            existing.createdAt(),
            existing.bookingId()
        );
        moderatedStayReviews.removeIf(item -> item.id().equals(id));
        moderatedStayReviews.add(0, updated);
        if (databaseStore.isReady()) {
            boolean saved = databaseStore.updateModeratedStayReview(updated)
                || databaseStore.saveModeratedStayReview(updated);
            if (!saved) {
                throw new ApiException(503, "Could not update stay review");
            }
        }
        recordAudit(
            actor,
            published ? "review.publish" : "review.unpublish",
            "stay_review",
            id,
            updated.slug()
        );
        return updated;
    }

    public void deleteStayReview(AdminContext actor, String id) {
        if (id == null || id.isBlank() || id.startsWith("sample:")) {
            throw new ApiException(400, "Cannot delete sample review");
        }
        ModeratedStayReview existing = listModeratedStayReviews(null).stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Stay review not found");
        moderatedStayReviews.removeIf(item -> item.id().equals(id));
        if (databaseStore.isReady()) {
            databaseStore.deleteModeratedStayReview(id);
        }
        recordAudit(actor, "review.delete", "stay_review", id, existing.slug());
    }

    public List<ModeratedStayReview> listModeratedStayReviews(@Nullable String slug) {
        List<ModeratedStayReview> db = databaseStore.isReady()
            ? databaseStore.listModeratedStayReviews(slug)
            : List.of();
        List<ModeratedStayReview> mem = moderatedStayReviews.stream()
            .filter(item -> slug == null || slug.isBlank() || item.slug().equals(slug))
            .toList();
        if (db.isEmpty()) return mem;
        Map<String, ModeratedStayReview> merged = new java.util.LinkedHashMap<>();
        db.forEach(item -> merged.put(item.id(), item));
        mem.forEach(item -> merged.putIfAbsent(item.id(), item));
        return new ArrayList<>(merged.values());
    }

    private void validateStayReviewRequest(StayReviewUpsertRequest request) {
        if (getHomestay(request.slug()) == null) {
            throw new ApiException(404, "Homestay not found");
        }
        if (!request.date().matches("\\d{4}-\\d{2}")) {
            throw new ApiException(400, "Date must be YYYY-MM");
        }
        LocalizedString text = normalizeReviewText(request.text());
        boolean hasText = (text.en() != null && !text.en().isBlank())
            || (text.my() != null && !text.my().isBlank())
            || (text.vi() != null && !text.vi().isBlank());
        if (!hasText) {
            throw new ApiException(400, "Review text required in at least one language");
        }
    }

    private LocalizedString normalizeReviewText(LocalizedString text) {
        if (text == null) return new LocalizedString("", "");
        String vi = text.vi() == null || text.vi().isBlank() ? null : text.vi().trim();
        return new LocalizedString(
            text.en() == null ? "" : text.en().trim(),
            text.my() == null ? "" : text.my().trim(),
            vi
        );
    }

    private Homestay guestHomestayView(Homestay stay) {
        Homestay enriched = enrichHomestay(stay);
        List<Review> moderated = moderatedReviews(stay.slug());
        double rating = 0;
        int reviewCount = moderated.size();
        if (reviewCount > 0) {
            rating = moderated.stream().mapToInt(Review::rating).average().orElse(0);
            rating = Math.round(rating * 100.0) / 100.0;
        }
        return new Homestay(
            enriched.slug(),
            enriched.title(),
            enriched.city(),
            enriched.neighborhood(),
            enriched.summary(),
            enriched.nightsHint(),
            enriched.priceFromUsd(),
            enriched.maxGuests(),
            enriched.bedrooms(),
            enriched.beds(),
            enriched.bathrooms(),
            enriched.propertyType(),
            enriched.lat(),
            enriched.lng(),
            enriched.image(),
            enriched.imageAlt(),
            enriched.photos(),
            rating,
            reviewCount,
            enriched.amenities(),
            enriched.tags(),
            enriched.hostNotes(),
            enriched.gettingHere(),
            enriched.grabTip(),
            resolvedStayType(enriched)
        );
    }

    public void checkTripPlanRate(String clientKey) {
        rateLimiter.check("plan:" + clientKey, 8, 60 * 60_000L);
    }

    /** NL catalog search interpret — slightly higher budget than full trip plans. */
    public void checkCatalogSearchRate(String clientKey) {
        rateLimiter.check("catalog-search:" + clientKey, 30, 60 * 60_000L);
    }

    public void checkFaqRate(String clientKey) {
        rateLimiter.check("faq:" + clientKey, 20, 60 * 60_000L);
    }

    public CatalogSearchResponse interpretCatalogSearch(CatalogSearchRequest request) {
        String kind = request.kind() == null ? "stays" : request.kind().trim().toLowerCase(Locale.ROOT);
        if (!"stays".equals(kind) && !"tours".equals(kind)) {
            throw new ApiException(400, "kind must be stays or tours");
        }
        List<String> neighborhoods = allHomestays().stream()
            .map(stay -> stay.neighborhood().en())
            .filter(value -> value != null && !value.isBlank())
            .distinct()
            .sorted()
            .toList();
        List<String> tourRegions = tours().stream()
            .map(tour -> tour.region().en())
            .filter(value -> value != null && !value.isBlank())
            .distinct()
            .sorted()
            .toList();
        return geminiCatalogSearch.interpret(request.query(), kind, neighborhoods, tourRegions);
    }

    public void checkLoginRate(String clientKey) {
        int limit = (int) AdminStore.num(adminStore.settings(), "loginAttempts", 10);
        rateLimiter.check("login:" + clientKey, Math.max(3, Math.min(50, limit)), 15 * 60_000L);
    }

    /** Stricter than guest login — admin surface is higher value. */
    public void checkAdminLoginRate(String clientKey) {
        int limit = (int) AdminStore.num(adminStore.settings(), "adminLoginAttempts", 5);
        rateLimiter.check("admin-login:" + clientKey, Math.max(3, Math.min(20, limit)), 15 * 60_000L);
    }

    public Map<String, Boolean> notifyChannels() {
        return inquiryNotifier.channels();
    }

    private List<BookingInquiry> confirmedStayBookings() {
        String today = LocalDate.now().toString();
        if (databaseStore.isReady()) {
            return databaseStore.listConfirmedStayBookings(today);
        }
        return bookings.stream()
            .filter(item -> "confirmed".equals(item.statusOrNew()))
            .filter(item -> item.selection() != null && !homestaySlugsForSelection(item.selection()).isEmpty())
            .filter(item -> item.checkOut().compareTo(today) >= 0)
            .toList();
    }

    private List<String> homestaySlugsForSelection(@Nullable String selection) {
        if (selection == null || selection.isBlank()) {
            return List.of();
        }
        if (selection.startsWith("homestay:")) {
            String slug = selection.substring("homestay:".length()).trim();
            return slug.isEmpty() ? List.of() : List.of(slug);
        }
        if (selection.startsWith("package:")) {
            String slug = selection.substring("package:".length()).trim();
            TravelPackage pkg = getPackage(slug);
            if (pkg == null) {
                return List.of();
            }
            return pkg.items().stream()
                .filter(item -> "homestay".equals(item.kind()))
                .map(PackageItem::slug)
                .toList();
        }
        return List.of();
    }

    private boolean overlapsBooked(String slug, String checkIn, String checkOut) {
        boolean bookingOverlap = confirmedStayBookings().stream()
            .filter(item -> homestaySlugsForSelection(item.selection()).contains(slug))
            .anyMatch(item -> overlaps(item.checkIn(), item.checkOut(), checkIn, checkOut));
        if (bookingOverlap) return true;
        return listCalendarBlocks(slug).stream()
            .anyMatch(block -> overlaps(block.start(), block.end(), checkIn, checkOut));
    }

    /** Night ranges [start, end) overlap; a check-out day can be the next guest's check-in. */
    private static boolean overlaps(String startA, String endA, String startB, String endB) {
        return startA.compareTo(endB) < 0 && startB.compareTo(endA) < 0;
    }

    private String selectionLabel(String selection) {
        if (selection == null) return null;
        return bookingTargets().stream()
            .filter(target -> target.value().equals(selection))
            .map(target -> target.label().en())
            .findFirst()
            .orElse(selection);
    }

    public TripPlanResponse createTripPlan(TripPlanRequest request, @Nullable String authorization) {
        return createTripPlan(request, authorization, null);
    }

    public TripPlanResponse createTripPlan(
        TripPlanRequest request,
        @Nullable String authorization,
        @Nullable String cookieToken
    ) {
        validateDateRange(request.checkIn(), request.checkOut());
        GuestUserRecord guest = optionalGuest(authorization, cookieToken);
        String userId = guest != null ? guest.id() : null;

        TripPlanResponse aiPlan = geminiTripPlanner.generate(request, tours(), allHomestays());
        if (aiPlan != null) {
            TripPlanResponse sanitizedAiPlan = withPlanMeta(sanitizePlan(aiPlan), request, userId);
            persistTripPlan(sanitizedAiPlan);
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

        String region = request.startRegion() == null ? "any" : request.startRegion().trim().toLowerCase(Locale.ROOT);
        String pace = request.pace() == null ? "balanced" : request.pace().trim().toLowerCase(Locale.ROOT);
        boolean outsideDaNang = false;
        switch (region) {
            case "north" -> {
                primaryTour = Objects.requireNonNull(getTour("ha-long-sapa-loop"));
                outsideDaNang = true;
            }
            case "south" -> {
                primaryTour = Objects.requireNonNull(getTour("mekong-delta-slow"));
                outsideDaNang = true;
            }
            case "central" -> {
                if ("ha-long-sapa-loop".equals(primaryTour.slug()) || "mekong-delta-slow".equals(primaryTour.slug())) {
                    primaryTour = Objects.requireNonNull(getTour(interests.contains("nature") ? "son-tra-nature" : "hoi-an-hue-heritage"));
                }
            }
            default -> {}
        }

        List<TripPlanDay> days = new ArrayList<>();
        List<TourDay> tourDays = primaryTour.itinerary();
        for (int i = 0; i < daysWanted; i++) {
            int dayNumber = i + 1;
            boolean extraStayDay = i >= tourDays.size();
            boolean useTour = !extraStayDay;
            LocalizedString title;
            List<ItineraryBlock> blocks;
            LocalizedString dinner = dinnerTip(primaryTour, primaryStay, dayNumber);
            if (useTour) {
                TourDay matched = tourDays.get(i);
                title = matched.title();
                blocks = fallbackTourBlocks(matched, dinner);
            } else if (outsideDaNang) {
                boolean north = "north".equals(region);
                if (dayNumber == daysWanted || i - tourDays.size() > 0) {
                    title = dayNumber == daysWanted
                        ? new LocalizedString("Farewell morning", "နှုတ်ဆက်နံနက်", "Buổi sáng chia tay")
                        : new LocalizedString("Neighborhood day", "ရပ်ကွက်နေ့", "Một ngày quanh khu");
                    blocks = List.of(
                        new ItineraryBlock("morning", new LocalizedString("Slow breakfast", "ဖြည်းဖြည်းနံနက်စာ"),
                            new LocalizedString("Enjoy a local breakfast and coffee near where you’re staying.", "တည်းခိုရာအနီးမှာ ဒေသနံနက်စာနဲ့ ကော်ဖီ သောက်ပါ။")),
                        new ItineraryBlock("afternoon",
                            dayNumber == daysWanted ? new LocalizedString("Checkout", "ထွက်ခွာချိန်") : new LocalizedString("Local market", "ဒေသဈေး"),
                            dayNumber == daysWanted ? new LocalizedString("Pack calmly and confirm your airport or onward transfer.", "အေးဆေးထုပ်ပိုးပြီး လေဆိပ် သို့မဟုတ် ဆက်သွားမယ့်ယာဉ်ကို အတည်ပြုပါ။")
                                : new LocalizedString("Browse a neighborhood market and pick up a few souvenirs.", "ရပ်ကွက်ဈေးကို လျှောက်ကြည့်ပြီး အမှတ်တရပစ္စည်း ဝယ်ပါ။")),
                        new ItineraryBlock("evening", new LocalizedString("Dinner", "ညစာ"), dinner)
                    );
                    days.add(new TripPlanDay(dayNumber, title, pacedBlocks(blocks, pace, dayNumber == daysWanted), null, null));
                    continue;
                }
                title = north
                    ? new LocalizedString("Hanoi at your own pace", "ဟနွိုင်းကို ကိုယ်ပိုင်ပုံစံနဲ့ လည်မယ်", "Hà Nội theo nhịp của bạn")
                    : new LocalizedString("Ho Chi Minh City at your own pace", "ဟိုချီမင်းကို ကိုယ်ပိုင်ပုံစံနဲ့ လည်မယ်", "TP.HCM theo nhịp của bạn");
                blocks = List.of(
                    new ItineraryBlock("morning",
                        north ? new LocalizedString("Old Quarter walk", "မြို့ဟောင်းရပ်ကွက် လမ်းလျှောက်") : new LocalizedString("District 1 landmarks", "District 1 အထင်ကရနေရာများ"),
                        north ? new LocalizedString("Wander around Hoan Kiem Lake and the old trading streets.", "ဟွမ်ကိမ်ကန်နဲ့ ကုန်သွယ်လမ်းဟောင်းတွေကို လျှောက်လည်ပါ။")
                              : new LocalizedString("See the Central Post Office, Ben Thanh Market, and nearby cafes.", "စာတိုက်ကြီး၊ ဘန်သန်ဈေးနဲ့ အနီးက ကော်ဖီဆိုင်တွေကို လည်ပါ။")),
                    new ItineraryBlock("afternoon",
                        north ? new LocalizedString("Temple of Literature", "စာပေဗိမာန်") : new LocalizedString("History museum visit", "သမိုင်းပြတိုက် လည်ပတ်"),
                        north ? new LocalizedString("Quiet courtyards at Vietnam’s first university.", "ဗီယက်နမ်ရဲ့ ပထမဆုံးတက္ကသိုလ် ဝင်းခြံအေးချမ်းချမ်း။")
                              : new LocalizedString("Learn about the city’s past at the War Remnants Museum.", "စစ်အကြွင်းအကျန်ပြတိုက်မှာ မြို့ရဲ့ သမိုင်းကို လေ့လာပါ။")),
                    new ItineraryBlock("evening", new LocalizedString("Dinner", "ညစာ"), dinner)
                );
            } else {
                title = stayFallbackTitle(primaryStay, i - tourDays.size(), dayNumber == daysWanted);
                blocks = stayFallbackBlocks(primaryStay, i - tourDays.size(), dayNumber == daysWanted, dinner);
            }
            blocks = pacedBlocks(blocks, pace, dayNumber == daysWanted);
            days.add(new TripPlanDay(dayNumber, title, blocks, useTour ? primaryTour.slug() : null, outsideDaNang ? null : primaryStay.slug()));
        }

        int estimatedUsd = Math.min(budget, (int) Math.round(primaryTour.priceFromUsd() * request.guests() * 0.35 + primaryStay.priceFromUsd() * nights));
        String tourVi = primaryTour.title().vi() != null ? primaryTour.title().vi() : primaryTour.title().en();
        String stayVi = primaryStay.title().vi() != null ? primaryStay.title().vi() : primaryStay.title().en();
        LocalizedString summary = outsideDaNang
            ? new LocalizedString(
                "A " + daysWanted + "-day Vietnam sketch around " + primaryTour.title().en() + ".",
                daysWanted + " ရက် ဗီယက်နမ်အစီအစဉ် - " + primaryTour.title().my() + "။",
                "Phác thảo Việt Nam " + daysWanted + " ngày quanh " + tourVi + ".")
            : new LocalizedString(
                "A " + daysWanted + "-day Vietnam sketch mixing " + primaryTour.title().en() + " with " + primaryStay.title().en() + ".",
                daysWanted + " ရက် ဗီယက်နမ်အစီအစဉ် - " + primaryTour.title().my() + " နှင့် " + primaryStay.title().my() + "။",
                "Phác thảo Việt Nam " + daysWanted + " ngày, kết hợp " + tourVi + " với " + stayVi + ".");
        TripPlanResponse response = withPlanMeta(
            sanitizePlan(new TripPlanResponse(
                "plan_sample_" + Instant.now().toEpochMilli(),
                summary,
                days,
                estimatedUsd,
                new LocalizedString("", ""),
                "sample",
                Instant.now().toString(),
                null,
                null,
                null,
                null,
                null,
                null,
                null
            )),
            request,
            userId
        );
        persistTripPlan(response);
        return response;
    }

    public List<TripPlanResponse> tripPlansForUser(String userId) {
        return allTripPlans().stream()
            .filter(plan -> userId.equals(plan.userId()))
            .sorted(Comparator.comparing(TripPlanResponse::createdAt).reversed())
            .toList();
    }

    public TripPlanResponse getTripPlanForUser(String userId, String planId) {
        TripPlanResponse plan = findTripPlan(planId);
        if (plan == null || !userId.equals(plan.userId())) {
            throw new ApiException(404, "Plan not found");
        }
        return plan;
    }

    public ShareLinkResponse shareTripPlan(String userId, String planId) {
        TripPlanResponse plan = getTripPlanForUser(userId, planId);
        String token = plan.shareToken();
        if (token == null || token.isBlank()) {
            token = "pls_" + randomToken();
            TripPlanResponse updated = new TripPlanResponse(
                plan.id(),
                plan.summary(),
                plan.days(),
                plan.estimatedUsd(),
                plan.disclaimer(),
                plan.source(),
                plan.createdAt(),
                plan.userId(),
                token,
                plan.checkIn(),
                plan.checkOut(),
                plan.guests(),
                plan.interests(),
                plan.notes()
            );
            replaceTripPlan(updated);
            token = updated.shareToken();
        }
        return new ShareLinkResponse(token, "/share/plan/" + token);
    }

    public TripPlanResponse publicTripPlan(String token) {
        TripPlanResponse plan = findTripPlanByShareToken(token);
        if (plan == null) {
            throw new ApiException(404, "Plan not found");
        }
        return stripPlanForPublic(plan);
    }

    public ShareLinkResponse ensureBookingGuestShare(String bookingId) {
        return ensureBookingGuestShareInternal(bookingId, false);
    }

    public ShareLinkResponse shareBookingForUser(String userId, String bookingId) {
        BookingInquiry booking = requireBooking(bookingId);
        if (!userId.equals(booking.userId())) {
            throw new ApiException(403, "Not your inquiry");
        }
        if (!"confirmed".equals(booking.statusOrNew())) {
            throw new ApiException(400, "Itinerary share is available after confirmation");
        }
        return ensureBookingGuestShareInternal(bookingId, true);
    }

    public void requireCatalogItem(String kind, String slug) {
        String normalizedKind = kind == null ? "" : kind.trim().toLowerCase(Locale.ROOT);
        String normalizedSlug = slug == null ? "" : slug.trim();
        boolean exists = switch (normalizedKind) {
            case "homestay" -> getHomestay(normalizedSlug) != null;
            case "tour" -> getTour(normalizedSlug) != null;
            case "package" -> getPackage(normalizedSlug) != null;
            default -> throw new ApiException(400, "Invalid alert kind");
        };
        if (!exists) throw new ApiException(404, "Catalog item not found");
    }

    public synchronized GuestBookingView cancelBookingForUser(String userId, String bookingId) {
        BookingInquiry booking = requireBooking(bookingId);
        if (!userId.equals(booking.userId())) {
            throw new ApiException(403, "Not your inquiry");
        }
        String status = booking.statusOrNew();
        boolean depositPaid = "paid".equals(booking.depositStatusOrNone());
        boolean cancelable = "new".equals(status)
            || "replied".equals(status)
            || ("confirmed".equals(status) && !depositPaid && !ledgerCoversDeposit(booking));
        if (!cancelable) {
            throw new ApiException(400, "confirmed".equals(status)
                ? "Confirmed bookings with a paid deposit are canceled by our team — please message us"
                : "Only new, replied, or unpaid confirmed inquiries can be canceled");
        }
        int cutoff = (int) AdminStore.num(adminStore.settings(), "cancelCutoffDays", 0);
        if (cutoff > 0 && "confirmed".equals(status)
            && LocalDate.now().plusDays(cutoff).toString().compareTo(booking.checkIn()) > 0) {
            throw new ApiException(400, "Confirmed bookings can be canceled online up to " + cutoff + " days before arrival. Please message us.");
        }
        BookingInquiry canceled = booking.withStatus("canceled", Instant.now().toString());
        // Paid deposits are never auto-refunded; ops issues the refund or credit from admin.
        if (depositPaid && "none".equals(booking.refundStatusOrNone())) {
            canceled = canceled.withRefund("pending", booking.refundAmountUsd());
        }
        replaceBooking(canceled);
        if ("confirmed".equals(status)) {
            accountService.reversePointsForCanceledBooking(booking);
        }
        return toGuestBookingView(canceled);
    }

    public BookingInquiry bookingByShareToken(String token) {
        BookingInquiry booking = findBookingByGuestShareToken(token);
        if (booking == null) {
            throw new ApiException(404, "Quote not found");
        }
        return booking;
    }

    public BookingInquiry bookingById(String id) {
        return requireBooking(id);
    }

    public void saveBookingUpdate(BookingInquiry updated) {
        replaceBooking(updated);
    }

    public String bookingSelectionLabel(@Nullable String selection) {
        return selectionLabel(selection);
    }

    /** Marks an admin thread reply as reply activity; a "new" inquiry becomes "replied". */
    public synchronized BookingInquiry markAdminMessageReply(String bookingId) {
        BookingInquiry booking = requireBooking(bookingId);
        String now = Instant.now().toString();
        BookingInquiry updated = booking.withReplyActivity(now, "message");
        if ("new".equals(booking.statusOrNew())) {
            updated = updated.withStatus("replied", now);
        }
        replaceBooking(updated);
        return updated;
    }

    private ShareLinkResponse ensureBookingGuestShareInternal(String bookingId, boolean requireConfirmed) {
        BookingInquiry booking = requireBooking(bookingId);
        if (requireConfirmed && !"confirmed".equals(booking.statusOrNew())) {
            throw new ApiException(400, "Itinerary share is available after confirmation");
        }
        String token = booking.guestShareToken();
        if (token == null || token.isBlank()) {
            token = "q_" + randomToken();
            replaceBooking(booking.withGuestShareToken(token));
        }
        return new ShareLinkResponse(token, "/share/quote/" + token);
    }

    public PublicGuestQuote publicGuestQuote(String token) {
        BookingInquiry booking = findBookingByGuestShareToken(token);
        if (booking == null) {
            throw new ApiException(404, "Quote not found");
        }
        return toPublicGuestQuote(booking);
    }

    public DepositPublicConfig depositPublicConfig() {
        return stripeDepositService.publicConfig();
    }

    public synchronized DepositCheckoutResponse startDepositCheckoutForShareToken(
        String token,
        @Nullable DepositCheckoutRequest body,
        @Nullable String customerId
    ) {
        BookingInquiry booking = findBookingByGuestShareToken(token);
        if (booking == null) {
            throw new ApiException(404, "Quote not found");
        }
        return startDepositCheckout(booking, body, customerId);
    }

    /** Same ownership rule as bookingsForUser: linked user, or an unlinked booking with the user's email. */
    public boolean ownsBooking(String userId, BookingInquiry booking) {
        if (booking.userId() != null) return userId.equals(booking.userId());
        GuestUserRecord user = accountService.findUserById(userId);
        return user != null && booking.email() != null && booking.email().equalsIgnoreCase(user.email());
    }

    public synchronized DepositCheckoutResponse startDepositCheckoutForUser(
        String userId,
        String bookingId,
        @Nullable DepositCheckoutRequest body,
        @Nullable String customerId
    ) {
        BookingInquiry booking = requireBooking(bookingId);
        if (!ownsBooking(userId, booking)) {
            throw new ApiException(403, "Not your inquiry");
        }
        return startDepositCheckout(booking, body, customerId);
    }

    public synchronized @Nullable String handleStripeWebhook(String payload, @Nullable String signatureHeader) {
        StripeDepositService.StripePaymentEvent event =
            stripeDepositService.parsePaymentEvent(payload, signatureHeader);
        if (event == null) {
            return null;
        }
        markDepositPaid(event.bookingId(), event.sessionId(), event.paymentIntentId());
        return event.bookingId();
    }

    private DepositCheckoutResponse startDepositCheckout(
        BookingInquiry booking,
        @Nullable DepositCheckoutRequest body,
        @Nullable String customerId
    ) {
        assertDepositPayable(booking);
        if (!stripeDepositService.cardCheckoutEnabled()) {
            return new DepositCheckoutResponse("", false, 0);
        }
        String base = guestSiteUrl();
        String token = booking.guestShareToken();
        String quotePath = token == null || token.isBlank() ? "/account" : "/share/quote/" + token;
        String returnUrl = checkoutReturnUrl(base, body == null ? null : body.successUrl(), quotePath + "?deposit=paid");
        String openIntent = booking.stripePaymentIntentId();
        if (openIntent != null && !openIntent.isBlank()) {
            StripeDepositService.DepositIntent intent = stripeDepositService.retrieveDepositIntent(openIntent);
            if ("succeeded".equals(intent.status())) {
                markDepositPaid(booking.id(), null, openIntent);
                throw new ApiException(409, "Deposit already paid");
            }
            if ("processing".equals(intent.status())) {
                throw new ApiException(409, "Your payment is still processing");
            }
            if (!"canceled".equals(intent.status())) stripeDepositService.cancelDepositIntent(openIntent);
        }
        String openSession = booking.stripeCheckoutSessionId();
        if (openSession != null && !openSession.isBlank()) {
            String paid = stripeDepositService.paidCheckoutIntent(openSession, booking.id());
            if (paid != null) {
                markDepositPaid(booking.id(), openSession, paid);
                throw new ApiException(409, "Deposit already paid");
            }
            stripeDepositService.retireCheckoutSession(openSession, booking.id());
        }
        StripeDepositService.CheckoutSession session =
            stripeDepositService.createCheckout(booking, returnUrl, customerId);
        BookingInquiry pending = booking.withStripePayment(
            session.sessionId(),
            null,
            session.amountUsd(),
            "pending"
        );
        replaceBooking(pending);
        return new DepositCheckoutResponse(session.clientSecret(), true, session.amountUsd());
    }

    /** Only accepts return URLs on the guest site. */
    private static String checkoutReturnUrl(String base, @Nullable String requested, String fallbackPath) {
        if (requested != null && requested.startsWith(base + "/")) return requested;
        return base + fallbackPath;
    }

    private void markDepositPaid(String bookingId, @Nullable String sessionId, @Nullable String paymentIntentId) {
        BookingInquiry booking = findBooking(bookingId);
        if (booking == null) {
            return;
        }
        if ("paid".equals(booking.depositStatusOrNone())) {
            return;
        }
        BookingInquiry paid = booking.withStripePayment(
            sessionId != null ? sessionId : booking.stripeCheckoutSessionId(),
            paymentIntentId != null ? paymentIntentId : booking.stripePaymentIntentId(),
            booking.depositAmountUsd(),
            "paid"
        );
        replaceBooking(paid);
    }

    private PublicGuestQuote toPublicGuestQuote(BookingInquiry booking) {
        String firstName = booking.name() == null ? "Guest" : booking.name().trim().split("\\s+")[0];
        int depositUsd = booking.depositAmountUsd() != null
            ? booking.depositAmountUsd()
            : stripeDepositService.defaultDepositUsd();
        String depositStatus = ledgerCoversDeposit(booking) ? "paid" : booking.depositStatusOrNone();
        String bookingStatus = booking.statusOrNew();
        boolean canPay = booking.isDepositRequested() && !"paid".equals(depositStatus)
            && !"closed".equals(bookingStatus) && !"canceled".equals(bookingStatus);
        boolean stripeCheckout = canPay && stripeDepositService.cardCheckoutEnabled();
        LocalizedString instructions = stripeDepositService.manualDepositInstructions();
        String confirmation = "confirmed".equals(booking.statusOrNew()) ? booking.confirmationNumber() : null;
        return new PublicGuestQuote(
            firstName,
            selectionLabel(booking.selection()),
            booking.selection(),
            booking.interest(),
            booking.checkIn(),
            booking.checkOut(),
            booking.guests(),
            booking.statusOrNew(),
            booking.hostItineraryNotes(),
            booking.message(),
            confirmation,
            booking.isDepositRequested(),
            depositStatus,
            booking.isConfirmable(),
            canPay,
            depositUsd,
            stripeCheckout,
            instructions
        );
    }

    private static String guestSiteUrl() {
        String raw = Env.get("GUEST_SITE_URL", Env.get("NEXT_PUBLIC_SITE_URL", "http://localhost:3847")).trim();
        return raw.replaceAll("/$", "");
    }

    private BookingInquiry requireBooking(String id) {
        BookingInquiry booking = findBooking(id);
        if (booking == null) {
            throw new ApiException(404, "Booking not found");
        }
        return booking;
    }

    private BookingInquiry findBooking(String id) {
        if (databaseStore.isReady()) {
            BookingInquiry item = databaseStore.findBooking(id);
            if (item != null) return item;
        }
        return bookings.stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
    }

    private BookingInquiry findBookingByGuestShareToken(String token) {
        if (databaseStore.isReady()) {
            BookingInquiry item = databaseStore.findBookingByGuestShareToken(token);
            if (item != null) return item;
        }
        return bookings.stream()
            .filter(item -> token.equals(item.guestShareToken()))
            .findFirst()
            .orElse(null);
    }

    private void replaceBooking(BookingInquiry updated) {
        boolean newlyPaid = false;
        if ("paid".equals(updated.depositStatusOrNone()) && adminStore != null) {
            try {
                if (adminStore.available() && AdminStore.str(adminStore.get("bookings", updated.id()), "depositPaidAt").isEmpty()) {
                    BookingInquiry previous = findBooking(updated.id());
                    if (previous != null && "paid".equals(previous.depositStatusOrNone())) pinDepositPaidAt(previous, updated);
                    else newlyPaid = true;
                }
            } catch (RuntimeException exception) {
                System.err.println("[deposit] could not read payment date for " + updated.id() + ": " + exception.getMessage());
            }
        }
        bookings.replaceAll(item -> item.id().equals(updated.id()) ? updated : item);
        if (databaseStore.isReady() && !databaseStore.updateBooking(updated)) {
            throw new ApiException(503, "Could not update inquiry");
        }
        if (newlyPaid) storeDepositPaidAt(updated.id(), Instant.now().toString());
    }

    /** Deposits paid before depositPaidAt existed keep the date the admin ledger showed for them. */
    private void pinDepositPaidAt(BookingInquiry previous, BookingInquiry updated) {
        if (adminStore == null || !"paid".equals(previous.depositStatusOrNone()) || !"paid".equals(updated.depositStatusOrNone())) return;
        try {
            if (!adminStore.available() || !AdminStore.str(adminStore.get("bookings", previous.id()), "depositPaidAt").isEmpty()) return;
            String at = previous.updatedAt() == null || previous.updatedAt().isBlank() ? previous.createdAt() : previous.updatedAt();
            if (at != null && !at.isBlank()) storeDepositPaidAt(previous.id(), at);
        } catch (RuntimeException exception) {
            System.err.println("[deposit] could not pin payment date for " + previous.id() + ": " + exception.getMessage());
        }
    }

    private void storeDepositPaidAt(String id, String at) {
        try {
            adminStore.patch("bookings", id, Map.of("depositPaidAt", at));
        } catch (RuntimeException exception) {
            System.err.println("[deposit] could not store payment date for " + id + ": " + exception.getMessage());
        }
    }

    void assertDepositPayable(BookingInquiry booking) {
        stripeDepositService.assertDepositPayable(booking);
        if (ledgerCoversDeposit(booking)) throw new ApiException(409, "Deposit already paid");
    }

    /** True when payments recorded by staff already cover the deposit or the whole booking. Never persisted. */
    boolean ledgerCoversDeposit(BookingInquiry booking) {
        if ("paid".equals(booking.depositStatusOrNone())) return false;
        double paid = AdminLedger.paid(adminStore, booking.id());
        if (paid <= 0) return false;
        int deposit = booking.depositAmountUsd() != null ? booking.depositAmountUsd() : stripeDepositService.defaultDepositUsd();
        if (paid + 0.01 >= deposit) return true;
        double total = bookingTotal(booking);
        return total > 0 && paid + 0.01 >= total;
    }

    double bookingTotal(BookingInquiry b) {
        double custom = AdminStore.num(adminStore.get("bookings", b.id()), "total", 0);
        double gross = custom > 0 ? custom : estimateUsd(b.selection(), b.checkIn(), b.checkOut(), b.guests());
        return Math.max(0, gross - (b.discountUsd() == null ? 0 : b.discountUsd()));
    }

    /** Best effort: closes an open Stripe payment once staff have recorded the money elsewhere. */
    synchronized void retireCoveredDeposit(String bookingId) {
        try {
            if (bookingId.isEmpty() || !stripeDepositService.stripeEnabled()) return;
            BookingInquiry booking = findBooking(bookingId);
            if (booking == null) return;
            String intentId = trimToNull(booking.stripePaymentIntentId());
            String sessionId = trimToNull(booking.stripeCheckoutSessionId());
            if ((intentId == null && sessionId == null) || !ledgerCoversDeposit(booking)) return;
            if (intentId != null) {
                String status = stripeDepositService.retrieveDepositIntent(intentId).status();
                if ("succeeded".equals(status)) {
                    markDepositPaid(bookingId, null, intentId);
                    return;
                }
                if ("processing".equals(status)) return;
                if (!"canceled".equals(status)) stripeDepositService.cancelDepositIntent(intentId);
            }
            if (sessionId != null) {
                String paidIntent = stripeDepositService.paidCheckoutIntent(sessionId, bookingId);
                if (paidIntent != null) {
                    markDepositPaid(bookingId, sessionId, paidIntent);
                    return;
                }
                stripeDepositService.retireCheckoutSession(sessionId, bookingId);
            }
            String next = booking.isDepositRequested() ? "requested" : "none";
            replaceBooking(booking.withStripePayment(null, null, null, next));
        } catch (RuntimeException exception) {
            System.err.println("[stripe] could not retire payment for " + bookingId + ": " + exception.getMessage());
        }
    }

    private List<TripPlanResponse> allTripPlans() {
        if (databaseStore.isReady()) {
            return databaseStore.listTripPlans();
        }
        return new ArrayList<>(tripPlans);
    }

    private TripPlanResponse findTripPlan(String id) {
        if (databaseStore.isReady()) {
            TripPlanResponse item = databaseStore.findTripPlan(id);
            if (item != null) return item;
        }
        return tripPlans.stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
    }

    private TripPlanResponse findTripPlanByShareToken(String token) {
        if (databaseStore.isReady()) {
            TripPlanResponse item = databaseStore.findTripPlanByShareToken(token);
            if (item != null) return item;
        }
        return tripPlans.stream()
            .filter(item -> token.equals(item.shareToken()))
            .findFirst()
            .orElse(null);
    }

    private void persistTripPlan(TripPlanResponse plan) {
        tripPlans.add(0, plan);
        databaseStore.saveTripPlan(plan);
    }

    private void replaceTripPlan(TripPlanResponse plan) {
        tripPlans.replaceAll(item -> item.id().equals(plan.id()) ? plan : item);
        if (databaseStore.isReady() && !databaseStore.updateTripPlan(plan)) {
            throw new ApiException(503, "Could not update trip plan");
        }
    }

    private TripPlanResponse withPlanMeta(TripPlanResponse plan, TripPlanRequest request, @Nullable String userId) {
        return new TripPlanResponse(
            plan.id(),
            plan.summary(),
            plan.days(),
            plan.estimatedUsd(),
            plan.disclaimer(),
            plan.source(),
            plan.createdAt(),
            userId,
            plan.shareToken(),
            request.checkIn(),
            request.checkOut(),
            request.guests(),
            List.copyOf(request.interests()),
            trimToNull(request.notes())
        );
    }

    private TripPlanResponse stripPlanForPublic(TripPlanResponse plan) {
        return new TripPlanResponse(
            plan.id(),
            plan.summary(),
            plan.days(),
            plan.estimatedUsd(),
            plan.disclaimer(),
            plan.source(),
            plan.createdAt(),
            null,
            plan.shareToken(),
            plan.checkIn(),
            plan.checkOut(),
            plan.guests(),
            plan.interests(),
            null
        );
    }

    /** High-entropy share/quote tokens (32 random bytes → 64 hex chars). */
    private String randomToken() {
        byte[] buffer = new byte[32];
        secureRandom.nextBytes(buffer);
        return HexFormat.of().formatHex(buffer);
    }

    private @Nullable GuestUserRecord optionalGuest(
        @Nullable String authorization,
        @Nullable String cookieToken
    ) {
        boolean hasBearer = authorization != null && !authorization.isBlank();
        boolean hasCookie = cookieToken != null && !cookieToken.isBlank();
        if (!hasBearer && !hasCookie) return null;
        try {
            return accountService.requireGuest(authorization, cookieToken);
        } catch (ApiException exception) {
            if (exception.status() == 401) return null;
            throw exception;
        }
    }

    public AdminLoginResponse login(String email, String password) {
        String adminPassword = Env.get("ADMIN_PASSWORD", "").trim();
        if (adminPassword.isBlank() && accountService.listAdminUsers().isEmpty()) {
            throw new ApiException(503, "Admin password is not configured");
        }
        return accountService.adminLogin(email, password);
    }

    public AdminContext requireAdmin(String authorizationHeader) {
        return accountService.requireAdmin(authorizationHeader);
    }

    public void requireAdminMutation(String authorizationHeader) {
        AdminContext context = requireAdmin(authorizationHeader);
        if ("viewer".equals(context.role())) {
            throw new ApiException(403, "Read-only admin role");
        }
    }

    public void requireAdminOwner(String authorizationHeader) {
        AdminContext context = requireAdmin(authorizationHeader);
        if (!"owner".equals(context.role())) {
            throw new ApiException(403, "Owner role required");
        }
    }

    public AccountService accounts() {
        return accountService;
    }

    public List<BookingInquiry> bookingsForUser(String userId) {
        return bookings().stream()
            .filter(item -> userId.equals(item.userId()) || (item.userId() == null && accountService.findUserById(userId) != null
                && item.email().equalsIgnoreCase(Objects.requireNonNull(accountService.findUserById(userId)).email())))
            .toList();
    }

    public List<GuestBookingView> guestBookingsForUser(String userId) {
        return bookingsForUser(userId).stream().map(this::toGuestBookingView).toList();
    }

    public GuestBookingReviewResponse submitGuestBookingReview(
        GuestUserRecord user,
        String bookingId,
        GuestBookingReviewRequest request
    ) {
        BookingInquiry booking = bookingsForUser(user.id()).stream()
            .filter(item -> item.id().equals(bookingId))
            .findFirst()
            .orElse(null);
        if (booking == null) {
            throw new ApiException(404, "Booking not found");
        }
        if (hasReviewForBooking(booking.id())) {
            throw new ApiException(409, "You already submitted a review for this stay");
        }
        if (!canGuestSubmitReview(booking)) {
            throw new ApiException(403, "Review is not available for this booking yet");
        }
        List<String> staySlugs = homestaySlugsForSelection(booking.selection());
        String slug = trimToNull(request.slug());
        if (slug == null) {
            slug = staySlugs.getFirst();
        } else if (!staySlugs.contains(slug)) {
            throw new ApiException(400, "Invalid homestay for this booking");
        }
        if (getHomestay(slug) == null) {
            throw new ApiException(404, "Homestay not found");
        }
        String country = trimToNull(request.country());
        if (country == null) {
            country = "Guest";
        }
        String reviewMonth = booking.checkOut().length() >= 7 ? booking.checkOut().substring(0, 7) : booking.checkOut();
        ModeratedStayReview review = new ModeratedStayReview(
            "rev_" + Instant.now().toEpochMilli() + "_" + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x1000, 0xffff)),
            slug,
            booking.name().trim(),
            country,
            reviewMonth,
            request.rating(),
            normalizeReviewText(request.text()),
            false,
            Instant.now().toString(),
            booking.id()
        );
        moderatedStayReviews.add(0, review);
        if (databaseStore.isReady() && !databaseStore.saveModeratedStayReview(review)) {
            moderatedStayReviews.removeIf(item -> item.id().equals(review.id()));
            throw new ApiException(503, "Could not save review");
        }
        return new GuestBookingReviewResponse(review.id(), review.slug(), false);
    }

    private GuestBookingView toGuestBookingView(BookingInquiry booking) {
        boolean submitted = hasReviewForBooking(booking.id());
        boolean canSubmit = !submitted && canGuestSubmitReview(booking);
        BookingInquiry shown = ledgerCoversDeposit(booking) ? booking.withDepositStatus("paid") : booking;
        return new GuestBookingView(shown, canSubmit, submitted);
    }

    private boolean hasReviewForBooking(String bookingId) {
        if (bookingId == null || bookingId.isBlank()) return false;
        return listModeratedStayReviews(null).stream()
            .anyMatch(review -> bookingId.equals(review.bookingId()));
    }

    private boolean canGuestSubmitReview(BookingInquiry booking) {
        String status = booking.statusOrNew();
        if (!"confirmed".equals(status) && !"closed".equals(status)) {
            return false;
        }
        if (homestaySlugsForSelection(booking.selection()).isEmpty()) {
            return false;
        }
        try {
            return LocalDate.parse(booking.checkOut()).isBefore(LocalDate.now());
        } catch (Exception ignored) {
            return false;
        }
    }

    public CalendarBlock createCalendarBlock(AdminContext actor, CalendarBlockRequest request) {
        validateDateRange(request.start(), request.end());
        if (getHomestay(request.slug()) == null) throw new ApiException(404, "Homestay not found");
        CalendarBlock block = new CalendarBlock(
            "blk_" + Instant.now().toEpochMilli() + "_" + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x1000, 0xffff)),
            request.slug().trim(),
            request.start(),
            request.end(),
            trimToNull(request.reason()),
            Instant.now().toString()
        );
        calendarBlocks.add(0, block);
        if (databaseStore.isReady() && !databaseStore.saveCalendarBlock(block)) {
            calendarBlocks.removeIf(item -> item.id().equals(block.id()));
            throw new ApiException(503, "Could not save calendar block");
        }
        recordAudit(actor, "calendar.create", "calendar_block", block.id(), block.slug());
        return block;
    }

    public CalendarBlock updateCalendarBlock(AdminContext actor, String id, CalendarBlockRequest request) {
        validateDateRange(request.start(), request.end());
        if (getHomestay(request.slug()) == null) throw new ApiException(404, "Homestay not found");
        CalendarBlock existing = listCalendarBlocks(null).stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Calendar block not found");
        CalendarBlock updated = new CalendarBlock(
            existing.id(),
            request.slug().trim(),
            request.start(),
            request.end(),
            trimToNull(request.reason()),
            existing.createdAt()
        );
        calendarBlocks.removeIf(item -> item.id().equals(id));
        calendarBlocks.add(0, updated);
        if (databaseStore.isReady()) {
            boolean saved = databaseStore.updateCalendarBlock(updated)
                || databaseStore.saveCalendarBlock(updated);
            if (!saved) {
                throw new ApiException(503, "Could not update calendar block");
            }
        }
        recordAudit(actor, "calendar.update", "calendar_block", id, updated.slug());
        return updated;
    }

    public void deleteCalendarBlock(AdminContext actor, String id) {
        calendarBlocks.removeIf(item -> item.id().equals(id));
        if (databaseStore.isReady() && !databaseStore.deleteCalendarBlock(id)) {
            // memory-only delete is fine when DB miss
        }
        recordAudit(actor, "calendar.delete", "calendar_block", id);
    }

    public void deleteBooking(String id) {
        boolean removedMem = bookings.removeIf(item -> item.id().equals(id));
        boolean removedDb = databaseStore.isReady() && databaseStore.deleteBooking(id);
        if (!removedMem && !removedDb) {
            throw new ApiException(404, "Booking not found");
        }
    }

    public List<CalendarBlock> listCalendarBlocks(@Nullable String slug) {
        List<CalendarBlock> db = databaseStore.isReady() ? databaseStore.listCalendarBlocks(slug) : List.of();
        List<CalendarBlock> mem = calendarBlocks.stream()
            .filter(item -> slug == null || slug.isBlank() || item.slug().equals(slug))
            .toList();
        if (db.isEmpty()) return mem;
        Map<String, CalendarBlock> merged = new java.util.LinkedHashMap<>();
        db.forEach(item -> merged.put(item.id(), item));
        mem.forEach(item -> merged.putIfAbsent(item.id(), item));
        return new ArrayList<>(merged.values());
    }

    public List<TourDeparturePublic> publicTourDepartures(String tourSlug) {
        if (getTour(tourSlug) == null) throw new ApiException(404, "Tour not found");
        String today = LocalDate.now().toString();
        return listTourDeparturesRaw(tourSlug, today).stream()
            .filter(item -> !AdminRules.scheduleCancelled(adminStore, item.id()))
            .map(this::toPublicDeparture)
            .toList();
    }

    public List<TourUpcomingDeparture> publicUpcomingTourDepartures() {
        String today = LocalDate.now().toString();
        Map<String, TourUpcomingDeparture> nextByTour = new java.util.LinkedHashMap<>();
        for (TourDeparture departure : listTourDeparturesRaw(null, today)) {
            if (getTour(departure.tourSlug()) == null) continue;
            if (AdminRules.scheduleCancelled(adminStore, departure.id()) || !AdminRules.visible(adminStore, "tour:" + departure.tourSlug())) continue;
            nextByTour.computeIfAbsent(departure.tourSlug(), slug -> {
                TourDeparturePublic view = toPublicDeparture(departure);
                return new TourUpcomingDeparture(
                    departure.tourSlug(),
                    departure.id(),
                    departure.departureDate(),
                    view.seatsLeft()
                );
            });
        }
        return new ArrayList<>(nextByTour.values());
    }

    public List<TourDepartureAdmin> listTourDeparturesAdmin(@Nullable String tourSlug, boolean includePast) {
        String from = includePast ? null : LocalDate.now().toString();
        return listTourDeparturesRaw(tourSlug, from).stream().map(this::toAdminDeparture).toList();
    }

    public TourDepartureAdmin createTourDeparture(AdminContext actor, TourDepartureRequest request) {
        String tourSlug = request.tourSlug().trim();
        if (getTour(tourSlug) == null) throw new ApiException(404, "Tour not found");
        validateDepartureDate(request.departureDate());
        TourDeparture departure = new TourDeparture(
            "td_" + Instant.now().toEpochMilli() + "_" + Integer.toHexString(ThreadLocalRandom.current().nextInt(0x1000, 0xffff)),
            tourSlug,
            request.departureDate().trim(),
            request.capacity(),
            trimToNull(request.notes()),
            request.seatsBookedOverride(),
            blankToNull(request.guideId()),
            blankToNull(request.vehicleId()),
            Instant.now().toString()
        );
        tourDepartures.add(0, departure);
        if (databaseStore.isReady() && !databaseStore.saveTourDeparture(departure)) {
            tourDepartures.removeIf(item -> item.id().equals(departure.id()));
            throw new ApiException(503, "Could not save tour departure");
        }
        recordAudit(actor, "departure.create", "tour_departure", departure.id(), tourSlug + "@" + departure.departureDate());
        return toAdminDeparture(departure);
    }

    public TourDepartureAdmin updateTourDeparture(AdminContext actor, String id, TourDepartureRequest request) {
        validateDepartureDate(request.departureDate());
        String tourSlug = request.tourSlug().trim();
        if (getTour(tourSlug) == null) throw new ApiException(404, "Tour not found");
        TourDeparture existing = listTourDeparturesRaw(null, null).stream()
            .filter(item -> item.id().equals(id))
            .findFirst()
            .orElse(null);
        if (existing == null) throw new ApiException(404, "Tour departure not found");
        TourDeparture updated = new TourDeparture(
            existing.id(),
            tourSlug,
            request.departureDate().trim(),
            request.capacity(),
            trimToNull(request.notes()),
            request.seatsBookedOverride(),
            blankToNull(request.guideId()),
            blankToNull(request.vehicleId()),
            existing.createdAt()
        );
        tourDepartures.removeIf(item -> item.id().equals(id));
        tourDepartures.add(0, updated);
        if (databaseStore.isReady()) {
            boolean saved = databaseStore.updateTourDeparture(updated) || databaseStore.saveTourDeparture(updated);
            if (!saved) throw new ApiException(503, "Could not update tour departure");
        }
        if (!existing.departureDate().equals(updated.departureDate()) && existing.tourSlug().equals(tourSlug)) {
            boolean othersActive = listTourDeparturesRaw(tourSlug, null).stream().anyMatch(other ->
                !other.id().equals(id) && other.departureDate().equals(existing.departureDate())
                    && !AdminRules.scheduleCancelled(adminStore, other.id()));
            boolean takeUnlinked = !othersActive && !AdminRules.scheduleCancelled(adminStore, id);
            shiftScheduledBookings(id, existing.departureDate(), updated.departureDate(),
                b -> takeUnlinked && tourSlug.equals(tourSlugFromBooking(b)));
        }
        recordAudit(actor, "departure.update", "tour_departure", id, tourSlug + "@" + updated.departureDate());
        return toAdminDeparture(updated);
    }

    public void deleteTourDeparture(AdminContext actor, String id) {
        tourDepartures.removeIf(item -> item.id().equals(id));
        if (databaseStore.isReady()) {
            databaseStore.deleteTourDeparture(id);
        }
        recordAudit(actor, "departure.delete", "tour_departure", id);
    }

    private List<TourDeparture> listTourDeparturesRaw(@Nullable String tourSlug, @Nullable String fromDateInclusive) {
        List<TourDeparture> db = databaseStore.isReady()
            ? databaseStore.listTourDepartures(tourSlug, fromDateInclusive)
            : List.of();
        List<TourDeparture> mem = tourDepartures.stream()
            .filter(item -> tourSlug == null || tourSlug.isBlank() || item.tourSlug().equals(tourSlug))
            .filter(item -> fromDateInclusive == null || fromDateInclusive.isBlank()
                || !LocalDate.parse(item.departureDate()).isBefore(LocalDate.parse(fromDateInclusive)))
            .toList();
        Map<String, TourDeparture> merged = new java.util.LinkedHashMap<>();
        db.forEach(item -> merged.put(item.id(), item));
        mem.forEach(item -> merged.putIfAbsent(item.id(), item));
        return merged.values().stream()
            .sorted(Comparator.comparing(TourDeparture::departureDate).thenComparing(TourDeparture::createdAt))
            .toList();
    }

    private void validateDepartureDate(String date) {
        try {
            LocalDate.parse(date.trim());
        } catch (Exception exception) {
            throw new ApiException(400, "Invalid departure date");
        }
    }

    private TourDeparturePublic toPublicDeparture(TourDeparture departure) {
        int seatsFromInquiries = seatsFromInquiries(departure.tourSlug(), departure.departureDate());
        int seatsBooked = departure.seatsBookedOverride() != null ? departure.seatsBookedOverride() : seatsFromInquiries;
        int seatsLeft = AdminRules.scheduleClosed(adminStore, departure.id()) ? 0 : Math.max(0, departure.capacity() - seatsBooked);
        return new TourDeparturePublic(
            departure.id(),
            departure.departureDate(),
            departure.capacity(),
            seatsBooked,
            seatsLeft,
            departure.notes()
        );
    }

    private TourDepartureAdmin toAdminDeparture(TourDeparture departure) {
        int seatsFromInquiries = seatsFromInquiries(departure.tourSlug(), departure.departureDate());
        int seatsBooked = departure.seatsBookedOverride() != null ? departure.seatsBookedOverride() : seatsFromInquiries;
        int seatsLeft = Math.max(0, departure.capacity() - seatsBooked);
        return new TourDepartureAdmin(
            departure.id(),
            departure.tourSlug(),
            departure.departureDate(),
            departure.capacity(),
            seatsBooked,
            seatsFromInquiries,
            seatsLeft,
            departure.notes(),
            departure.seatsBookedOverride(),
            departure.guideId(),
            departure.vehicleId(),
            departure.createdAt(),
            hasDepartureAssignmentConflict(departure)
        );
    }

    private boolean hasDepartureAssignmentConflict(TourDeparture departure) {
        String guideId = departure.guideId();
        String vehicleId = departure.vehicleId();
        if ((guideId == null || guideId.isBlank()) && (vehicleId == null || vehicleId.isBlank())) {
            return false;
        }
        return listTourDeparturesRaw(null, null).stream()
            .filter(item -> !item.id().equals(departure.id()))
            .filter(item -> departure.departureDate().equals(item.departureDate()))
            .anyMatch(item ->
                (guideId != null && !guideId.isBlank() && guideId.equals(item.guideId()))
                    || (vehicleId != null && !vehicleId.isBlank() && vehicleId.equals(item.vehicleId()))
            );
    }

    private int seatsFromInquiries(String tourSlug, String departureDate) {
        return activeSeatBookings().stream()
            .filter(item -> tourSlug.equals(tourSlugFromBooking(item)) && departureDate.equals(item.checkIn()))
            .mapToInt(item -> item.guests() == null || item.guests() < 1 ? 1 : item.guests())
            .sum();
    }

    private List<BookingInquiry> activeSeatBookings() {
        return bookings().stream()
            .filter(item -> {
                String status = item.statusOrNew();
                return "new".equals(status) || "replied".equals(status) || "confirmed".equals(status);
            })
            .toList();
    }

    private @Nullable String tourSlugFromBooking(BookingInquiry inquiry) {
        String selection = inquiry.selection();
        if (selection == null) return null;
        if (selection.startsWith("tour:")) {
            return selection.substring("tour:".length()).trim();
        }
        if (selection.startsWith("package:")) {
            TravelPackage pkg = getPackage(selection.substring("package:".length()).trim());
            if (pkg == null) return null;
            return pkg.items().stream()
                .filter(item -> "tour".equals(item.kind()))
                .map(PackageItem::slug)
                .findFirst()
                .orElse(null);
        }
        return null;
    }

    private void assertTourDepartureCapacity(String tourSlug, String departureDate, @Nullable Integer guests, boolean publicBooking) {
        if (tourSlug == null || tourSlug.isBlank()) return;
        validateDepartureDate(departureDate);
        int party = guests == null || guests < 1 ? 1 : guests;
        List<TourDeparture> departures = listTourDeparturesRaw(tourSlug, null).stream()
            .filter(item -> departureDate.equals(item.departureDate()))
            .toList();
        if (departures.isEmpty()) return;
        TourDeparture departure = activeDeparture(departures);
        if (departure == null) {
            throw new ApiException(409, "This departure has been cancelled");
        }
        if (publicBooking && AdminRules.scheduleClosed(adminStore, departure.id())) {
            departure = departures.stream()
                .filter(item -> !AdminRules.scheduleCancelled(adminStore, item.id()) && !AdminRules.scheduleClosed(adminStore, item.id()))
                .findFirst()
                .orElseThrow(() -> new ApiException(409, "Not enough seats left for this tour departure"));
        }
        int seatsBooked = departure.seatsBookedOverride() != null
            ? departure.seatsBookedOverride()
            : seatsFromInquiries(departure.tourSlug(), departure.departureDate());
        if (Math.max(0, departure.capacity() - seatsBooked) < party) {
            throw new ApiException(409, "Not enough seats left for this tour departure");
        }
    }

    private List<Map<String, Object>> packageSchedules(String selection, String date) {
        return adminStore.safeList("schedules").stream()
            .filter(s -> selection.equals(AdminStore.str(s, "service")) && date.equals(AdminStore.str(s, "departureDate")))
            .toList();
    }

    /** Combo schedules live only in the workspace store. Dates without a schedule stay open. */
    private void assertPackageScheduleOpen(String selection, String date, @Nullable Integer guests) {
        List<Map<String, Object>> schedules = packageSchedules(selection, date);
        if (schedules.isEmpty()) return;
        List<Map<String, Object>> active = schedules.stream()
            .filter(s -> !"cancelled".equals(AdminStore.str(s, "status"))).toList();
        if (active.isEmpty()) throw new ApiException(409, "This departure has been cancelled");
        List<Map<String, Object>> open = active.stream().filter(s -> !AdminRules.scheduleClosed(s)).toList();
        if (open.isEmpty()) throw new ApiException(409, "Not enough seats left for this departure");
        int party = guests == null || guests < 1 ? 1 : guests;
        List<BookingInquiry> taken = bookings().stream().filter(b -> !"canceled".equals(b.statusOrNew())).toList();
        for (Map<String, Object> schedule : open) {
            int capacity = (int) AdminStore.num(schedule, "capacity", 0);
            if (capacity <= 0) return;
            String id = AdminStore.str(schedule, "id");
            int booked = taken.stream()
                .filter(b -> {
                    String linked = AdminStore.str(adminStore.get("bookings", b.id()), "scheduleId");
                    return linked.isEmpty() ? selection.equals(b.selection()) && date.equals(b.checkIn()) : linked.equals(id);
                })
                .mapToInt(b -> b.guests() == null || b.guests() < 1 ? 1 : b.guests())
                .sum();
            if (capacity - booked >= party) return;
        }
        throw new ApiException(409, "Not enough seats left for this departure");
    }

    void shiftPackageScheduleBookings(String id, String selection, String from, String to, boolean cancelled) {
        boolean takeUnlinked = !cancelled && packageSchedules(selection, from).stream()
            .allMatch(s -> id.equals(AdminStore.str(s, "id")) || "cancelled".equals(AdminStore.str(s, "status")));
        shiftScheduledBookings(id, from, to, b -> takeUnlinked && selection.equals(b.selection()));
    }

    /** Moves active bookings with their departure, keeping each booking's length. */
    private synchronized void shiftScheduledBookings(String scheduleId, String from, String to,
                                                     java.util.function.Predicate<BookingInquiry> matches) {
        long days;
        try {
            days = ChronoUnit.DAYS.between(LocalDate.parse(from), LocalDate.parse(to));
        } catch (DateTimeParseException exception) {
            return;
        }
        if (days == 0) return;
        for (BookingInquiry b : activeSeatBookings()) {
            String linked = AdminStore.str(adminStore.get("bookings", b.id()), "scheduleId");
            // Bookings explicitly linked to another schedule stay with it.
            boolean move = scheduleId.equals(linked)
                || (linked.isEmpty() && from.equals(b.checkIn()) && matches.test(b));
            if (!move) continue;
            try {
                replaceBooking(b.withDetails(b.name(), b.email(), b.phone(), b.interest(), b.selection(),
                    LocalDate.parse(b.checkIn()).plusDays(days).toString(),
                    LocalDate.parse(b.checkOut()).plusDays(days).toString(),
                    b.guests(), b.message(), b.discountUsd()));
            } catch (DateTimeParseException | NullPointerException exception) {
                System.err.println("[schedule] skipped booking with invalid dates: " + b.id());
            }
        }
    }

    /** First departure on a date that has not been cancelled, so a replacement stays bookable. */
    private @Nullable TourDeparture activeDeparture(List<TourDeparture> departures) {
        return departures.stream()
            .filter(item -> !AdminRules.scheduleCancelled(adminStore, item.id()))
            .findFirst()
            .orElse(null);
    }

    /** Re-check seat totals when confirming (e.g. capacity reduced after inquiries were accepted). */
    private void assertTourDepartureNotOverbooked(String tourSlug, String departureDate) {
        if (tourSlug == null || tourSlug.isBlank()) return;
        validateDepartureDate(departureDate);
        List<TourDeparture> departures = listTourDeparturesRaw(tourSlug, null).stream()
            .filter(item -> departureDate.equals(item.departureDate()))
            .toList();
        if (departures.isEmpty()) return;
        TourDeparture active = activeDeparture(departures);
        TourDeparture departure = active != null ? active : departures.getFirst();
        int seatsBooked = departure.seatsBookedOverride() != null
            ? departure.seatsBookedOverride()
            : seatsFromInquiries(tourSlug, departureDate);
        if (seatsBooked > departure.capacity()) {
            throw new ApiException(409, "Not enough seats left for this tour departure");
        }
    }

    public Tour upsertTour(AdminContext actor, Tour tour) {
        if (tour == null || tour.slug() == null || tour.slug().isBlank()) {
            throw new ApiException(400, "Tour slug required");
        }
        catalogTourOverrides.put(tour.slug(), tour);
        if (databaseStore.isReady() && !databaseStore.saveCatalogTour(tour)) {
            catalogTourOverrides.remove(tour.slug());
            throw new ApiException(503, "Could not save tour");
        }
        recordAudit(actor, "catalog.upsert", "tour", tour.slug());
        return tour;
    }

    public void deleteTour(AdminContext actor, String slug) {
        catalogTourOverrides.remove(slug);
        if (databaseStore.isReady()) databaseStore.deleteCatalogTour(slug);
        recordAudit(actor, "catalog.delete", "tour", slug);
    }

    public Homestay upsertHomestay(AdminContext actor, Homestay stay) {
        if (stay == null || stay.slug() == null || stay.slug().isBlank()) {
            throw new ApiException(400, "Homestay slug required");
        }
        Homestay normalized = withResolvedStayType(stay);
        catalogHomestayOverrides.put(normalized.slug(), normalized);
        if (databaseStore.isReady() && !databaseStore.saveCatalogHomestay(normalized)) {
            catalogHomestayOverrides.remove(normalized.slug());
            throw new ApiException(503, "Could not save homestay");
        }
        recordAudit(actor, "catalog.upsert", "homestay", normalized.slug());
        return normalized;
    }

    private Homestay withResolvedStayType(Homestay stay) {
        String type = resolvedStayType(stay);
        if (type.equals(stay.stayType())) {
            return stay;
        }
        return new Homestay(
            stay.slug(),
            stay.title(),
            stay.city(),
            stay.neighborhood(),
            stay.summary(),
            stay.nightsHint(),
            stay.priceFromUsd(),
            stay.maxGuests(),
            stay.bedrooms(),
            stay.beds(),
            stay.bathrooms(),
            stay.propertyType(),
            stay.lat(),
            stay.lng(),
            stay.image(),
            stay.imageAlt(),
            stay.photos(),
            stay.rating(),
            stay.reviewCount(),
            stay.amenities(),
            stay.tags(),
            stay.hostNotes(),
            stay.gettingHere(),
            stay.grabTip(),
            type
        );
    }

    public void deleteHomestay(AdminContext actor, String slug) {
        catalogHomestayOverrides.remove(slug);
        if (databaseStore.isReady()) databaseStore.deleteCatalogHomestay(slug);
        recordAudit(actor, "catalog.delete", "homestay", slug);
    }

    public TravelPackage upsertPackage(AdminContext actor, TravelPackage travelPackage) {
        if (travelPackage.slug() == null || travelPackage.slug().isBlank()) {
            throw new ApiException(400, "Package slug required");
        }
        validatePackageItems(travelPackage);
        catalogPackageOverrides.put(travelPackage.slug(), travelPackage);
        if (databaseStore.isReady() && !databaseStore.saveCatalogPackage(travelPackage)) {
            catalogPackageOverrides.remove(travelPackage.slug());
            throw new ApiException(500, "Could not save package");
        }
        recordAudit(actor, "catalog.upsert", "package", travelPackage.slug());
        return travelPackage;
    }

    public void deletePackage(AdminContext actor, String slug) {
        catalogPackageOverrides.remove(slug);
        if (databaseStore.isReady()) databaseStore.deleteCatalogPackage(slug);
        recordAudit(actor, "catalog.delete", "package", slug);
    }

    private List<Tour> mergeTours() {
        Map<String, Tour> merged = new java.util.LinkedHashMap<>();
        seedTours.forEach(tour -> merged.put(tour.slug(), tour));
        if (databaseStore.isReady()) {
            databaseStore.listCatalogTours().forEach(tour -> merged.put(tour.slug(), tour));
        }
        catalogTourOverrides.forEach(merged::put);
        return CatalogVi.mergeTours(new ArrayList<>(merged.values()), seedTours);
    }

    private List<Homestay> mergeHomestays() {
        Map<String, Homestay> merged = new java.util.LinkedHashMap<>();
        seedHomestays.forEach(stay -> merged.put(stay.slug(), stay));
        if (databaseStore.isReady()) {
            databaseStore.listCatalogHomestays().forEach(stay -> merged.put(stay.slug(), stay));
        }
        catalogHomestayOverrides.forEach(merged::put);
        return CatalogVi.mergeHomestays(merged.values().stream().map(this::enrichHomestay).toList(), seedHomestays);
    }

    private List<TravelPackage> mergePackages() {
        Map<String, TravelPackage> merged = new java.util.LinkedHashMap<>();
        seedPackages.forEach(pkg -> merged.put(pkg.slug(), pkg));
        if (databaseStore.isReady()) {
            databaseStore.listCatalogPackages().forEach(pkg -> merged.put(pkg.slug(), pkg));
        }
        catalogPackageOverrides.forEach(merged::put);
        return CatalogVi.mergePackages(new ArrayList<>(merged.values()), seedPackages);
    }

    private Homestay enrichHomestay(Homestay stay) {
        if (stay.gettingHere() != null && stay.gettingHere().en() != null && !stay.gettingHere().en().isBlank()) {
            return stay;
        }
        LocalizedString fallback = seedHomestays.stream()
            .filter(seed -> seed.slug().equals(stay.slug()))
            .map(Homestay::gettingHere)
            .filter(Objects::nonNull)
            .findFirst()
            .orElse(new LocalizedString(
                "Message us with your arrival time for transfer tips and a pinned location.",
                "ရောက်ရှိမည့်အချိန် ပို့ပေးပါက လမ်းညွှန်နှင့် တည်နေရာ pin ပေးပါမယ်။",
                "Nhắn giờ đến để chúng tôi gửi mẹo di chuyển và vị trí đã ghim."
            ));
        return new Homestay(
            stay.slug(),
            stay.title(),
            stay.city(),
            stay.neighborhood(),
            stay.summary(),
            stay.nightsHint(),
            stay.priceFromUsd(),
            stay.maxGuests(),
            stay.bedrooms(),
            stay.beds(),
            stay.bathrooms(),
            stay.propertyType(),
            stay.lat(),
            stay.lng(),
            stay.image(),
            stay.imageAlt(),
            stay.photos(),
            stay.rating(),
            stay.reviewCount(),
            stay.amenities(),
            stay.tags(),
            stay.hostNotes(),
            fallback,
            stay.grabTip(),
            resolvedStayType(stay)
        );
    }

    private void validatePackageItems(TravelPackage pkg) {
        for (PackageItem item : pkg.items()) {
            if (!"tour".equals(item.kind()) && !"homestay".equals(item.kind())) {
                throw new ApiException(400, "Package items must be tour or homestay");
            }
            if ("tour".equals(item.kind()) && getTour(item.slug()) == null) {
                throw new ApiException(400, "Unknown tour in package: " + item.slug());
            }
            if ("homestay".equals(item.kind()) && getHomestay(item.slug()) == null) {
                throw new ApiException(400, "Unknown homestay in package: " + item.slug());
            }
        }
    }

    /** Estimated booking value in USD from catalog prices. */
    int estimateUsd(@Nullable String selection, String checkIn, String checkOut, @Nullable Integer guests) {
        if (selection == null || !selection.contains(":")) return 0;
        String kind = selection.substring(0, selection.indexOf(':'));
        String slug = selection.substring(selection.indexOf(':') + 1);
        int party = guests == null || guests < 1 ? 1 : guests;
        switch (kind) {
            case "homestay" -> {
                Homestay stay = getHomestay(slug);
                if (stay == null) return 0;
                long nights;
                try {
                    nights = Math.max(1, ChronoUnit.DAYS.between(LocalDate.parse(checkIn), LocalDate.parse(checkOut)));
                } catch (Exception exception) {
                    nights = 1;
                }
                return (int) (stay.priceFromUsd() * nights);
            }
            case "tour" -> {
                Tour tour = getTour(slug);
                return tour == null ? 0 : tripEstimate(selection, tour.priceFromUsd(), party);
            }
            case "package" -> {
                TravelPackage pkg = getPackage(slug);
                return pkg == null ? 0 : tripEstimate(selection, pkg.priceFromUsd(), party);
            }
            default -> {
                return 0;
            }
        }
    }

    private int tripEstimate(String selection, int price, int party) {
        Map<String, Object> ext = AdminRules.listing(adminStore, selection);
        double groupPrice = AdminStore.num(ext, "groupPrice", 0);
        double groupSize = AdminStore.num(ext, "groupSize", 0);
        if (groupSize <= 0) groupSize = 2;
        if (groupPrice > 0 && party >= groupSize) return (int) Math.round(groupPrice * party);
        return price * party;
    }

    int promoDiscountFor(PromoCode promo, @Nullable String userId, @Nullable String selection, String checkIn, String checkOut, @Nullable Integer guests) {
        if (adminStore.get("promos", promo.id()).isEmpty()) return promo.discountUsd();
        return promoDiscountFor(promo, userId, selection, estimateUsd(selection, checkIn, checkOut, guests));
    }

    int promoDiscountFor(PromoCode promo, @Nullable String userId, @Nullable String selection, int amount) {
        Map<String, Object> ext = adminStore.get("promos", promo.id());
        if (ext.isEmpty()) return promo.discountUsd();
        return AdminRules.promoDiscount(promo, ext, selection, amount, returningGuest(ext, userId, null));
    }

    private boolean returningGuest(Map<String, Object> ext, @Nullable String userId, @Nullable String exceptBookingId) {
        if (userId == null || !AdminStore.bool(ext, "firstBookingOnly", false)) return false;
        return bookingsForUser(userId).stream().anyMatch(item -> !item.id().equals(exceptBookingId)
            && ("confirmed".equals(item.statusOrNew()) || "closed".equals(item.statusOrNew())));
    }

    /** Counts a staff-applied coupon once per booking. The discount amount itself is set by staff. */
    private void redeemBookingCoupon(BookingInquiry booking, String code) {
        if (code.isEmpty()) return;
        Map<String, Object> current = adminStore.find("bookings", booking.id());
        if (code.equalsIgnoreCase(AdminStore.str(current, "couponRedeemed"))) return;
        PromoCode promo = accountService.usablePromo(code);
        String userId = booking.userId();
        if (userId == null) {
            GuestUserRecord byEmail = accountService.findUserByEmail(booking.email().trim().toLowerCase(Locale.ROOT));
            if (byEmail != null) userId = byEmail.id();
        }
        Map<String, Object> rules = new HashMap<>(adminStore.get("promos", promo.id()));
        if (!rules.isEmpty()) {
            // The gross amount checked in coupon-check may be a custom total that is not stored yet.
            rules.remove("minBooking");
            AdminRules.promoDiscount(promo, rules, booking.selection(), 0, returningGuest(rules, userId, booking.id()));
        }
        String redeemed = accountService.redeemPromoForAdminBooking(userId, code);
        adminStore.patch("bookings", booking.id(), Map.of("couponRedeemed", redeemed));
    }

    /** Keeps guest bookings made with a customer's previous email attached to that customer. */
    synchronized void keepBookingsLinked(String userId, String previousEmail) {
        for (BookingInquiry item : bookings()) {
            if (item.userId() == null && item.email() != null && item.email().equalsIgnoreCase(previousEmail)) {
                replaceBooking(item.withUserId(userId));
            }
        }
    }

    synchronized BookingInquiry editBooking(AdminContext actor, String id, Map<String, Object> body) {
        BookingInquiry current = findBookingOrThrow(id);
        String name = AdminStore.str(body, "name", current.name());
        String email = AdminStore.str(body, "email", current.email());
        String phone = body.containsKey("phone") ? blankToNull(AdminStore.str(body, "phone")) : current.phone();
        String selection = body.containsKey("selection") ? blankToNull(AdminStore.str(body, "selection")) : current.selection();
        String checkIn = AdminStore.str(body, "checkIn", current.checkIn());
        String checkOut = AdminStore.str(body, "checkOut", current.checkOut());
        int guests = (int) AdminStore.num(body, "guests", current.guests() == null ? 1 : current.guests());
        String message = body.containsKey("message") ? blankToNull(AdminStore.str(body, "message")) : current.message();
        Integer discount = current.discountUsd();
        if (body.containsKey("discountUsd")) {
            int value = (int) Math.round(AdminStore.num(body, "discountUsd", 0));
            if (value < 0 || value > 100000) throw new ApiException(400, "Invalid discount");
            discount = value == 0 ? null : value;
        }
        if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw new ApiException(400, "Enter a valid email");
        if (name.length() > 120 || (message != null && message.length() > 2000)) throw new ApiException(400, "Text is too long");
        if (guests < 1 || guests > 500) throw new ApiException(400, "Guests must be between 1 and 500");
        validateDateRange(checkIn, checkOut);
        boolean moved = !Objects.equals(selection, current.selection())
            || !checkIn.equals(current.checkIn()) || !checkOut.equals(current.checkOut());
        String interest = current.interest();
        if (!Objects.equals(selection, current.selection()) && selection != null) {
            BookingTarget target = bookingTargets().stream().filter(t -> t.value().equals(selection)).findFirst().orElse(null);
            if (target == null) throw new ApiException(400, "This service is not open for bookings");
            interest = target.kind();
        }
        BookingInquiry updated = current.withDetails(name, email, phone, interest, selection, checkIn, checkOut, guests, message, discount);
        if (current.email() == null || !email.equalsIgnoreCase(current.email().trim())) {
            GuestUserRecord linked = accountService.findUserByEmail(email.toLowerCase(Locale.ROOT));
            updated = updated.withUserId(linked == null ? null : linked.id());
        }
        if (!Objects.equals(selection, current.selection())) {
            updated = updated.withAssignments(null, current.guideId(), current.vehicleId());
        }
        if (moved && "confirmed".equals(current.statusOrNew())) {
            for (String slug : homestaySlugsForSelection(selection)) {
                boolean clash = confirmedStayBookings().stream()
                    .filter(item -> !item.id().equals(id))
                    .filter(item -> homestaySlugsForSelection(item.selection()).contains(slug))
                    .anyMatch(item -> overlaps(item.checkIn(), item.checkOut(), checkIn, checkOut))
                    || listCalendarBlocks(slug).stream().anyMatch(b -> overlaps(b.start(), b.end(), checkIn, checkOut));
                if (clash) throw new ApiException(409, "Those dates are already taken for this homestay");
            }
        }
        String tourSlug = tourSlugFromBooking(updated);
        int before = current.guests() == null ? 1 : current.guests();
        boolean sameDeparture = Objects.equals(tourSlug, tourSlugFromBooking(current)) && checkIn.equals(current.checkIn());
        if (tourSlug != null && List.of("new", "replied", "confirmed").contains(current.statusOrNew())) {
            int extra = sameDeparture ? guests - before : guests;
            if (extra > 0) assertTourDepartureCapacity(tourSlug, checkIn, extra, false);
        }
        redeemBookingCoupon(updated, AdminStore.str(body, "couponCode"));
        replaceBooking(updated);
        List<String> changes = new ArrayList<>();
        if (!checkIn.equals(current.checkIn()) || !checkOut.equals(current.checkOut())) {
            changes.add("dates " + current.checkIn() + "→" + current.checkOut() + " to " + checkIn + "→" + checkOut);
        }
        if (guests != before) changes.add("guests " + before + " to " + guests);
        if (!Objects.equals(selection, current.selection())) changes.add("service to " + selection);
        if (!Objects.equals(discount, current.discountUsd())) changes.add("discount to " + (discount == null ? 0 : discount));
        recordAudit(actor, "booking.edit", "booking", id, changes.isEmpty() ? "details updated" : String.join(", ", changes));
        return updated;
    }

    List<String> seededSlugs() {
        List<String> out = new ArrayList<>();
        seedTours.forEach(t -> out.add("tour:" + t.slug()));
        seedHomestays.forEach(h -> out.add("homestay:" + h.slug()));
        seedPackages.forEach(p -> out.add("package:" + p.slug()));
        return out;
    }

    @Nullable String tourForBooking(BookingInquiry booking) {
        return tourSlugFromBooking(booking);
    }

    public List<BookingInquiry> bookings() {
        if (databaseStore.isReady()) {
            try {
                return databaseStore.listBookings();
            } catch (IllegalStateException exception) {
                throw new ApiException(503, "Could not load inquiries");
            }
        }
        return bookings.stream().sorted(Comparator.comparing(BookingInquiry::createdAt).reversed()).toList();
    }

    public List<TripPlanResponse> tripPlans() {
        if (databaseStore.isReady()) {
            return databaseStore.listTripPlans();
        }
        return tripPlans.stream().sorted(Comparator.comparing(TripPlanResponse::createdAt).reversed()).toList();
    }

    /**
     * Period analytics for admin dashboard. {@code from}/{@code to} are ISO-8601 instants or dates
     * (yyyy-MM-dd). Defaults to last 30 days ending now. {@code to} is exclusive when a date-only.
     */
    public AdminAnalyticsResponse adminAnalytics(@Nullable String fromRaw, @Nullable String toRaw) {
        Instant now = Instant.now();
        Instant toExclusive = parseAnalyticsBound(toRaw, now.plus(1, ChronoUnit.DAYS));
        Instant fromInclusive = parseAnalyticsBound(fromRaw, toExclusive.minus(30, ChronoUnit.DAYS));
        if (!fromInclusive.isBefore(toExclusive)) {
            throw new ApiException(400, "from must be before to");
        }
        // Cap range at 366 days to keep scans bounded.
        if (ChronoUnit.DAYS.between(fromInclusive, toExclusive) > 366) {
            throw new ApiException(400, "Range cannot exceed 366 days");
        }

        String fromIso = fromInclusive.toString();
        String toIso = toExclusive.toString();

        List<BookingInquiry> periodBookings;
        List<TripPlanResponse> periodPlans;
        List<GuestUserRecord> periodGuests;
        int guestsTotal;

        if (databaseStore.isReady()) {
            periodBookings = databaseStore.listBookingsBetween(fromIso, toIso);
            periodPlans = databaseStore.listTripPlansBetween(fromIso, toIso);
            periodGuests = databaseStore.listUsersBetween(fromIso, toIso);
            guestsTotal = databaseStore.countUsers();
        } else {
            periodBookings = bookings.stream()
                .filter(item -> inAnalyticsRange(item.createdAt(), fromInclusive, toExclusive))
                .sorted(Comparator.comparing(BookingInquiry::createdAt))
                .toList();
            periodPlans = tripPlans.stream()
                .filter(item -> inAnalyticsRange(item.createdAt(), fromInclusive, toExclusive))
                .sorted(Comparator.comparing(TripPlanResponse::createdAt))
                .toList();
            periodGuests = accountService.listGuests().stream()
                .filter(item -> inAnalyticsRange(item.createdAt(), fromInclusive, toExclusive))
                .map(profile -> new GuestUserRecord(
                    profile.id(), profile.name(), profile.email(), profile.phone(),
                    "", "", profile.emailVerified(), profile.createdAt()
                ))
                .toList();
            guestsTotal = accountService.listGuests().size();
        }

        int statusNew = 0;
        int statusReplied = 0;
        int statusConfirmed = 0;
        int statusClosed = 0;
        int reachedReplied = 0;
        int reachedConfirmed = 0;
        double nightSum = 0;
        int depositsPaidCount = 0;
        int depositsPaidUsd = 0;
        int interestTour = 0;
        int interestHomestay = 0;
        int interestBoth = 0;
        int interestPackage = 0;
        Map<String, Integer> selectionCounts = new HashMap<>();
        Map<LocalDate, int[]> daily = new TreeMap<>();

        for (BookingInquiry item : periodBookings) {
            String status = item.statusOrNew();
            switch (status) {
                case "replied" -> statusReplied++;
                case "confirmed" -> statusConfirmed++;
                case "closed", "canceled" -> statusClosed++;
                default -> statusNew++;
            }
            if ("replied".equals(status) || "confirmed".equals(status) || "closed".equals(status)) {
                reachedReplied++;
            }
            if ("confirmed".equals(status) || "closed".equals(status)) {
                reachedConfirmed++;
            }
            nightSum += nightsBetweenSafe(item.checkIn(), item.checkOut());
            if ("paid".equals(item.depositStatusOrNone())) {
                depositsPaidCount++;
                if (item.depositAmountUsd() != null) {
                    depositsPaidUsd += item.depositAmountUsd();
                }
            }
            String interest = item.interest() == null ? "" : item.interest().toLowerCase(Locale.ROOT);
            switch (interest) {
                case "tour" -> interestTour++;
                case "homestay" -> interestHomestay++;
                case "both" -> interestBoth++;
                case "package" -> interestPackage++;
                default -> { }
            }
            String selectionKey = item.selection() != null && !item.selection().isBlank()
                ? item.selection()
                : (item.interest() == null ? "unknown" : item.interest());
            selectionCounts.merge(selectionKey, 1, Integer::sum);

            LocalDate day = analyticsDay(item.createdAt());
            if (day != null) {
                daily.computeIfAbsent(day, ignored -> new int[2])[0]++;
            }
        }

        int tripPlansAi = 0;
        int tripPlansSample = 0;
        for (TripPlanResponse plan : periodPlans) {
            String source = plan.source() == null ? "" : plan.source().toLowerCase(Locale.ROOT);
            if (source.contains("gemini") || source.contains("ai")) {
                tripPlansAi++;
            } else {
                tripPlansSample++;
            }
            LocalDate day = analyticsDay(plan.createdAt());
            if (day != null) {
                daily.computeIfAbsent(day, ignored -> new int[2])[1]++;
            }
        }

        int inquiries = periodBookings.size();
        int repliedRate = inquiries > 0 ? (int) Math.round((reachedReplied * 100.0) / inquiries) : 0;
        int confirmRate = inquiries > 0 ? (int) Math.round((reachedConfirmed * 100.0) / inquiries) : 0;
        double avgNights = inquiries > 0
            ? Math.round((nightSum / inquiries) * 10.0) / 10.0
            : 0;

        List<AdminAnalyticsSelectionCount> topSelections = selectionCounts.entrySet().stream()
            .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
            .limit(8)
            .map(entry -> new AdminAnalyticsSelectionCount(entry.getKey(), entry.getValue()))
            .toList();

        // Fill every day in range so the chart has a continuous series.
        LocalDate startDay = fromInclusive.atZone(ZoneOffset.UTC).toLocalDate();
        LocalDate endDay = toExclusive.atZone(ZoneOffset.UTC).toLocalDate();
        List<AdminAnalyticsDailyPoint> dailyVolume = new ArrayList<>();
        for (LocalDate cursor = startDay; cursor.isBefore(endDay); cursor = cursor.plusDays(1)) {
            int[] counts = daily.getOrDefault(cursor, new int[] {0, 0});
            dailyVolume.add(new AdminAnalyticsDailyPoint(cursor.toString(), counts[0], counts[1]));
        }

        return new AdminAnalyticsResponse(
            fromIso,
            toIso,
            inquiries,
            statusNew,
            statusReplied,
            statusConfirmed,
            statusClosed,
            repliedRate,
            confirmRate,
            avgNights,
            depositsPaidCount,
            depositsPaidUsd,
            periodPlans.size(),
            tripPlansAi,
            tripPlansSample,
            guestsTotal,
            periodGuests.size(),
            new AdminAnalyticsInterestMix(interestTour, interestHomestay, interestBoth, interestPackage),
            topSelections,
            dailyVolume,
            reachedReplied,
            reachedConfirmed
        );
    }

    private static Instant parseAnalyticsBound(@Nullable String raw, Instant fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String trimmed = raw.trim();
        try {
            if (trimmed.length() == 10) {
                return LocalDate.parse(trimmed).atStartOfDay(ZoneOffset.UTC).toInstant();
            }
            return Instant.parse(trimmed);
        } catch (DateTimeParseException exception) {
            throw new ApiException(400, "Invalid date: " + trimmed);
        }
    }

    private static boolean inAnalyticsRange(@Nullable String createdAt, Instant fromInclusive, Instant toExclusive) {
        Instant instant = parseCreatedAt(createdAt);
        return instant != null && !instant.isBefore(fromInclusive) && instant.isBefore(toExclusive);
    }

    private static Instant parseCreatedAt(@Nullable String createdAt) {
        if (createdAt == null || createdAt.isBlank()) return null;
        try {
            if (createdAt.length() == 10) {
                return LocalDate.parse(createdAt).atStartOfDay(ZoneOffset.UTC).toInstant();
            }
            return Instant.parse(createdAt);
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    private static LocalDate analyticsDay(@Nullable String createdAt) {
        Instant instant = parseCreatedAt(createdAt);
        return instant == null ? null : instant.atZone(ZoneOffset.UTC).toLocalDate();
    }

    private static int nightsBetweenSafe(@Nullable String checkIn, @Nullable String checkOut) {
        if (checkIn == null || checkOut == null || checkIn.isBlank() || checkOut.isBlank()) return 0;
        try {
            long nights = ChronoUnit.DAYS.between(LocalDate.parse(checkIn), LocalDate.parse(checkOut));
            return nights > 0 ? (int) nights : 0;
        } catch (DateTimeParseException exception) {
            return 0;
        }
    }


    private TripPlanResponse sanitizePlan(TripPlanResponse plan) {
        List<TripPlanDay> sanitizedDays = plan.days().stream().map(day -> new TripPlanDay(
            day.day(),
            CatalogViDetails.fill(day.title()),
            day.blocks() == null
                ? null
                : day.blocks().stream()
                    .map(block -> new ItineraryBlock(
                        block.part(),
                        CatalogViDetails.fill(block.title()),
                        CatalogViDetails.fill(block.detail())
                    ))
                    .toList(),
            getTour(day.suggestedTourSlug()) != null ? day.suggestedTourSlug() : null,
            getHomestay(day.suggestedHomestaySlug()) != null ? day.suggestedHomestaySlug() : null
        )).toList();
        return new TripPlanResponse(
            plan.id(),
            CatalogViDetails.fill(plan.summary()),
            sanitizedDays,
            plan.estimatedUsd(),
            plan.disclaimer(),
            plan.source(),
            plan.createdAt(),
            plan.userId(),
            plan.shareToken(),
            plan.checkIn(),
            plan.checkOut(),
            plan.guests(),
            plan.interests(),
            plan.notes()
        );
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

    private List<ItineraryBlock> pacedBlocks(List<ItineraryBlock> blocks, String pace, boolean lastDay) {
        if (lastDay || !("relaxed".equals(pace) || "packed".equals(pace))) return blocks;
        return blocks.stream().map(block -> {
            if (!"afternoon".equals(block.part())) return block;
            if ("relaxed".equals(pace)) {
                String titleVi = block.title().vi() != null ? block.title().vi() : block.title().en();
                return new ItineraryBlock("afternoon",
                    new LocalizedString("Free time", "အလွတ်ချိန်", "Thời gian tự do"),
                    new LocalizedString("Rest, find a cafe, or explore on your own. Optional: " + block.title().en() + ".",
                        "အနားယူပါ၊ ကော်ဖီဆိုင်ထိုင်ပါ၊ ကိုယ်တိုင်လျှောက်လည်ပါ။ စိတ်ဝင်စားရင် — " + block.title().my() + "။",
                        "Nghỉ, ngồi quán hoặc tự đi. Nếu muốn: " + titleVi + "."));
            }
            String detailVi = block.detail().vi() != null ? block.detail().vi() : block.detail().en();
            return new ItineraryBlock("afternoon", block.title(),
                new LocalizedString(block.detail().en() + " Add a nearby market or viewpoint before dinner.",
                    block.detail().my() + " ညစာမစားခင် အနီးက ဈေး သို့မဟုတ် ရှုခင်းနေရာ တစ်ခု ထပ်သွားပါ။",
                    detailVi + " Thêm một chợ hoặc điểm ngắm gần đó trước bữa tối."));
        }).toList();
    }

    private List<ItineraryBlock> fallbackTourBlocks(TourDay day, LocalizedString dinner) {
        ItineraryBlock morning = blockForPart(day, "morning");
        ItineraryBlock afternoon = blockForPart(day, "afternoon");
        ItineraryBlock evening = blockForPart(day, "evening");
        List<ItineraryBlock> blocks = new ArrayList<>();
        blocks.add(morning != null ? morning : new ItineraryBlock(
            "morning",
            new LocalizedString("Morning on the route", "လမ်းကြောင်းနံနက်"),
            day.title()
        ));
        blocks.add(afternoon != null ? afternoon : new ItineraryBlock(
            "afternoon",
            new LocalizedString("Main activity", "အဓိက လှုပ်ရှားမှု"),
            day.title()
        ));
        if (evening != null) {
            blocks.add(evening);
        } else {
            blocks.add(new ItineraryBlock(
                "evening",
                new LocalizedString("Dinner", "ညစာ"),
                dinner
            ));
        }
        return blocks;
    }

    private ItineraryBlock blockForPart(TourDay day, String part) {
        return day.blocks().stream()
            .filter(block -> part.equals(block.part()))
            .findFirst()
            .orElse(null);
    }

    private LocalizedString stayFallbackTitle(Homestay stay, int stayDayIndex, boolean lastDay) {
        String viTitle = stay.title().vi() != null && !stay.title().vi().isBlank() ? stay.title().vi() : stay.title().en();
        if (lastDay) {
            return new LocalizedString(
                stay.title().en() + " farewell morning",
                stay.title().my() + " နှုတ်ဆက်နံနက်",
                viTitle + " — buổi sáng chia tay"
            );
        }
        if (stayDayIndex == 0) {
            return new LocalizedString(
                stay.title().en() + " check-in",
                stay.title().my() + " check-in",
                viTitle + " — nhận phòng"
            );
        }
        return new LocalizedString(
            stay.title().en() + " neighborhood day",
            stay.title().my() + " ရပ်ကွက်နေ့",
            viTitle + " — một ngày quanh khu"
        );
    }

    private List<ItineraryBlock> stayFallbackBlocks(
        Homestay stay,
        int stayDayIndex,
        boolean lastDay,
        LocalizedString dinner
    ) {
        LocalizedString morningTitle;
        LocalizedString morningDetail;
        LocalizedString afternoonTitle;
        LocalizedString afternoonDetail;
        if (lastDay) {
            morningTitle = new LocalizedString("Slow breakfast", "ဖြည်းဖြည်းနံနက်စာ");
            morningDetail = new LocalizedString(
                "Pack calmly and confirm your airport or onward transfer with the host.",
                "အေးဆေးထုပ်ပိုးပြီး လေဆိပ် သို့မဟုတ် ဆက်သွားမယ့်ယာဉ်ကို အိမ်ရှင်နဲ့ အတည်ပြုပါ။"
            );
            afternoonTitle = new LocalizedString("Checkout", "ထွက်ခွာချိန်");
            afternoonDetail = stay.summary();
        } else if (stayDayIndex == 0) {
            morningTitle = new LocalizedString("Arrive and settle", "ရောက်ရှိပြီး အနားယူ");
            morningDetail = new LocalizedString(
                "Host welcome, room orientation, and a short rest after the journey.",
                "အိမ်ရှင်နှုတ်ဆက်၊ အခန်းမိတ်ဆက်၊ ခရီးပြီး အနားယူ။"
            );
            afternoonTitle = new LocalizedString("Neighborhood walk", "ရပ်ကွက်လမ်းလျှောက်");
            afternoonDetail = stay.summary();
        } else {
            morningTitle = new LocalizedString("Market morning", "ဈေးနံနက်");
            morningDetail = new LocalizedString(
                "Walk to a nearby market or cafe instead of repeating yesterday’s route.",
                "မနေ့ကလမ်းကြောင်း ထပ်မသွားဘဲ အနီးဈေး သို့မဟုတ် ကော်ဖီဆိုင်သို့ လမ်းလျှောက်ပါ။"
            );
            afternoonTitle = new LocalizedString("Free local hours", "ဒေသခံ အားလပ်ချိန်");
            afternoonDetail = stay.summary();
        }
        return List.of(
            new ItineraryBlock("morning", morningTitle, morningDetail),
            new ItineraryBlock("afternoon", afternoonTitle, afternoonDetail),
            new ItineraryBlock("evening", new LocalizedString("Dinner", "ညစာ"), dinner)
        );
    }

    private LocalizedString dinnerTip(Tour tour, Homestay stay, int dayNumber) {
        String key = (tour.slug() + " " + stay.slug() + " " + tour.region().en()).toLowerCase(Locale.ROOT);
        String en;
        String my;
        String[] tipsEn;
        String[] tipsMy;
        if (key.contains("hoi-an") || key.contains("hue") || key.contains("heritage")) {
            tipsEn = new String[] {
                "Try cao lầu or white rose dumplings near the Japanese Bridge, then a quiet riverfront walk.",
                "Ask the host for a Tra Que herb-garden table, or banh mi from a side-street stall.",
                "Hue-style bun bo or a citadel-area cafe dinner before an early night.",
                "Share a Hoi An seafood hotpot away from the busiest lantern streets.",
                "Look for mi Quang and a lime soda at a Hai Chau neighborhood stall.",
                "Book a small riverfront grill and skip the set-menu tourist boats.",
                "Ask for com ga Hoi An and a quieter cafe after the old-town crowds thin."
            };
            tipsMy = new String[] {
                "ဂျပန်တံတားအနီး ကောင်လော် သို့မဟုတ် အဖြူရောင် ဒမ်းပလင်း — ပြီးရင် မြစ်ကမ်း လမ်းလျှောက်။",
                "ထရာကွေ့ ဟင်းသီးဥယျာဉ်စားပွဲ သို့မဟုတ် လမ်းဘေး ဘန်းမီကို အိမ်ရှင်မေးပါ။",
                "ဟွေ ဘွန်ဘို သို့မဟုတ် နန်းတော်အနီး ကော်ဖီ/ညစာ — စောစောအနားယူ။",
                "မီးပုံးလမ်းမကြီးက ခွာပြီး ဟွိုင်အန် ပင်လယ်စာဟော့ပေါ့ မျှစားပါ။",
                "ဟိုင်ချောင် ရပ်ကွက်ဆိုင်မှာ မီကွမ်နဲ့ သံပုရာဆိုဒါ စားပါ။",
                "မြစ်ကမ်း အသားကင်ဆိုင် သေးသေးကို ရွေးပြီး ခရီးသွားလှေ set menu ရှောင်ပါ။",
                "လူနည်းချိန်မှာ ဟွိုင်အန် ကြက်သားထမင်းနဲ့ အေးဆေးကော်ဖီဆိုင် မေးပါ။"
            };
        } else if (key.contains("mekong")) {
            tipsEn = new String[] {
                "Riverside fruit plate or elephant-ear fish at a homestay table — keep dinner early.",
                "Try banh xeo and coconut candy from a canal-side kitchen.",
                "Ask for grilled snakehead with rice paper and a lime dip.",
                "Share a hotpot of local greens and river fish with the host family.",
                "Pick a floating-market breakfast of hu tieu and iced coffee.",
                "Look for pomelo salad and a quiet riverside dessert stall.",
                "Keep the last night simple: grilled fish, herbs, and early rest."
            };
            tipsMy = new String[] {
                "မြစ်ကမ်း သစ်သီးပန်းကန် သို့မဟုတ် နေအိမ် စားပွဲက ဆင်နားငါး — ညစာ စောစော။",
                "တူးမြောင်းဘေး မီးဖိုချောင်က ဘန်းရှဲနဲ့ အုန်းချို စမ်းပါ။",
                "ငါးရံ့ကင်၊ ထမင်းချပ်၊ သံပုရာဆော့စ် မေးပါ။",
                "အိမ်ရှင်မိသားစုနဲ့ ဒေသဟင်းသီးနဲ့ မြစ်ငါး ဟော့ပေါ့ မျှစားပါ။",
                "ရေပေါ်ဈေးနံနက်မှာ ဟူးတယောနဲ့ ရေခဲကော်ဖီ စားပါ။",
                "ကျွဲကောသီးသုပ်နဲ့ မြစ်ကမ်း အချိုဆိုင် ရှာပါ။",
                "နောက်ဆုံးည ရိုးရိုးထားပါ — ငါးကင်၊ ဟင်းသီး၊ စောစောအနားယူ။"
            };
        } else if (key.contains("ha-long") || key.contains("sapa")) {
            tipsEn = new String[] {
                "Bay seafood on the junk deck, away from the pier snack stalls.",
                "Look for grilled squid and a quiet beer after the kayak session.",
                "In Sapa, try mountain herbs, smoked pork, and a family homestay table.",
                "Ask for thang co only if you want it — otherwise choose grilled meats and greens.",
                "Share a hotpot in Sapa town before the mountain night turns cold.",
                "Pick a roadside cafe lunch on the drive back toward the coast.",
                "Finish with My Khe grilled seafood once you reach Da Nang."
            };
            tipsMy = new String[] {
                "ဆိပ်ကမ်းမုန့်ဆိုင်က ခွာပြီး လှေပေါ် ပင်လယ်စာ စားပါ။",
                "ကယပ်ပြီးရင် ပြည်ကြီးကင်နဲ့ အေးဆေးဘီယာ ရှာပါ။",
                "ဆာပါမှာ တောင်ပေါ်ဟင်းသီး၊ ဝက်အရိုက်၊ နေအိမ်စားပွဲ စမ်းပါ။",
                "သန်းကို မလိုချင်ရင် အသားကင်နဲ့ ဟင်းသီး ရွေးပါ။",
                "တောင်ညအေးမလာခင် ဆာပါမြို့မှာ ဟော့ပေါ့ မျှစားပါ။",
                "ကမ်းဘက် ပြန်လမ်းမှာ လမ်းဘေးကော်ဖီဆိုင် နေ့လည်စာ စားပါ။",
                "ဒါနန်းရောက်ရင် မီခေ ပင်လယ်စာကင်နဲ့ ပိတ်ပါ။"
            };
        } else {
            tipsEn = new String[] {
                "My Khe grilled seafood or mi Quang near Hai Chau — grab early.",
                "Try banh mi and a salt coffee on a quieter An Thuong side street.",
                "Look for bun cha ca and a Han River evening walk after dinner.",
                "Ask the host for a Son Tra seafood spot away from the night market.",
                "Share banh xeo and fresh rolls at a local family kitchen.",
                "Pick mi Quang ga and a coconut coffee before an early night.",
                "Keep the last dinner close to the stay: grilled fish and herbs."
            };
            tipsMy = new String[] {
                "မီခေ ပင်လယ်စာကင် သို့မဟုတ် ဟိုင်ချောင် မီကွမ် — စောစောသွားပါ။",
                "အန်ထွောင် လမ်းငယ်မှာ ဘန်းမီနဲ့ ဆားကော်ဖီ စမ်းပါ။",
                "ညစာပြီး ဘွန်းချက်ကာနဲ့ ဟန်မြစ် လမ်းလျှောက်ပါ။",
                "ညဈေးက ခွာပြီး ဆွန်ထရာ ပင်လယ်စာဆိုင်ကို အိမ်ရှင်မေးပါ။",
                "ဒေသမိသားစုမီးဖိုချောင်မှာ ဘန်းရှဲနဲ့ လိပ်စား မျှစားပါ။",
                "စောစောအိပ်ခင် မီကွမ်ကြက်နဲ့ အုန်းကော်ဖီ ရွေးပါ။",
                "နောက်ဆုံးညစာကို နေစရာနားမှာ ထားပါ — ငါးကင်နဲ့ ဟင်းသီး။"
            };
        }
        int idx = Math.floorMod(dayNumber - 1, tipsEn.length);
        en = tipsEn[idx];
        my = tipsMy[idx];
        return new LocalizedString(en, my);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
