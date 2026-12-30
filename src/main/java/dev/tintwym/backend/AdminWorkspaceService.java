package dev.tintwym.backend;

import static dev.tintwym.backend.AdminStore.bool;
import static dev.tintwym.backend.AdminStore.num;
import static dev.tintwym.backend.AdminStore.obj;
import static dev.tintwym.backend.AdminStore.str;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Service;

@Service
public class AdminWorkspaceService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MAX_IMAGE = 3 * 1024 * 1024;
    private static final int MAX_FILE = 10 * 1024 * 1024;
    private static final Set<String> MONEY = Set.of("payments", "refunds", "payouts", "adjustments");
    /** Extension records of core entities, which restore does not roll back. */
    private static final List<String> ATTACHED = List.of("promos", "homestays", "trips", "schedules", "bookings",
        "customers", "rooms", "guides", "vehicles", "tickets", "expenses");
    /** Booking fields written only by the server. */
    private static final List<String> SERVER_FIELDS = List.of("couponRedeemed", "depositPaidAt");

    private final AdminStore store;
    private final AdminAccess access;
    private final AppService app;
    private final MemberService members;
    private final InquiryNotifier notifier;
    private final StripeDepositService stripe;
    private ScheduledExecutorService scheduler;

    public AdminWorkspaceService(AdminStore store, AdminAccess access, AppService app, MemberService members,
                                 InquiryNotifier notifier, StripeDepositService stripe) {
        this.store = store;
        this.access = access;
        this.app = app;
        this.members = members;
        this.notifier = notifier;
        this.stripe = stripe;
    }

    // ------------------------------------------------------------ snapshot

    Map<String, Object> snapshot(AdminContext actor) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("me", Map.of("id", actor.adminId(), "email", actor.email() == null ? "" : actor.email(), "role", actor.role()));
        out.put("permissions", access.matrix(actor.role()));
        Map<String, Object> roles = new LinkedHashMap<>();
        for (String role : AdminAccess.ROLES) roles.put(role, access.matrix(role));
        out.put("roles", roles);

        Map<String, List<Map<String, Object>>> records = new LinkedHashMap<>();
        Map<String, List<Map<String, Object>>> all = store.all();
        for (String collection : AdminAccess.COLLECTIONS.keySet()) {
            List<Map<String, Object>> rows = all.getOrDefault(collection, List.of());
            if (!access.canReadCollection(actor, collection)) {
                records.put(collection, List.of());
            } else if (!access.canView(actor, AdminAccess.COLLECTIONS.get(collection))
                && List.of("customers", "bookings", "guides", "providers", "homestays").contains(collection)) {
                records.put(collection, rows.stream().map(AdminWorkspaceService::redact).toList());
            } else {
                records.put(collection, rows);
            }
        }
        records.put("messages", access.canView(actor, "customers") || access.canView(actor, "support") || access.canView(actor, "bookings")
            ? all.getOrDefault("messages", List.of()) : List.of());
        out.put("records", records);

        boolean bookings = any(actor, "dashboard", "bookings", "customers", "finance", "reports", "schedules", "support", "reviews", "homestays", "rooms", "packages", "guides", "transport");
        out.put("bookings", bookings ? app.bookings() : List.of());
        out.put("customers", any(actor, "dashboard", "customers", "bookings", "reports", "support") ? app.accounts().listGuests() : List.of());
        out.put("homestays", app.homestays());
        out.put("tours", app.tours());
        out.put("packages", app.packages());
        out.put("seeded", app.seededSlugs());
        out.put("rooms", app.listStayRoomsAdmin(null));
        out.put("departures", app.listTourDeparturesAdmin(null, true));
        out.put("guides", any(actor, "guides", "schedules", "bookings", "finance", "reviews", "reports") ? app.listTourGuidesAdmin() : List.of());
        out.put("vehicles", any(actor, "transport", "schedules", "bookings", "finance", "reviews") ? app.listTransportVehiclesAdmin() : List.of());
        out.put("expenses", any(actor, "finance", "reports") ? app.listFinanceExpensesAdmin() : List.of());
        out.put("credits", any(actor, "finance", "reports", "bookings", "customers", "dashboard") ? members.recentCredits() : List.of());
        out.put("tickets", any(actor, "support", "dashboard", "customers") ? app.listSupportTicketsAdmin(null) : List.of());
        out.put("promos", any(actor, "promotions", "bookings") ? app.accounts().listPromoCodes() : List.of());
        out.put("reviews", any(actor, "reviews", "reports", "dashboard", "homestays") ? app.listStayReviewsAdmin(null) : List.of());
        out.put("blocks", app.listCalendarBlocks(null));
        out.put("redemptions", any(actor, "customers") ? app.accounts().listRedemptions() : List.of());
        out.put("admins", app.accounts().listAdminUsers());
        out.put("audit", app.auditLog(500).stream()
            .filter(e -> access.canView(actor, "settings") || (actor.email() != null && actor.email().equals(e.adminEmail())))
            .toList());
        Map<String, Object> integrations = new LinkedHashMap<>();
        integrations.put("email", notifier.emailConfigured());
        integrations.put("telegram", notifier.channels().get("telegram"));
        integrations.put("stripe", stripe.stripeEnabled());
        integrations.put("gemini", app.health().aiConfigured());
        integrations.put("database", app.health().database());
        out.put("integrations", integrations);
        out.put("depositDefault", stripe.defaultDepositUsd());
        Map<String, Object> templates = new LinkedHashMap<>();
        AdminRules.TEMPLATES.forEach((k, v) -> templates.put(k, Map.of("subject", v[0], "body", v[1])));
        out.put("emailTemplates", templates);
        return out;
    }

    private boolean any(AdminContext actor, String... modules) {
        for (String module : modules) if (access.canView(actor, module)) return true;
        return false;
    }

    private static Map<String, Object> redact(Map<String, Object> row) {
        Map<String, Object> copy = new LinkedHashMap<>(row);
        for (String key : List.of("notes", "internalNotes", "documents", "participants", "suspicious", "suspiciousNote", "idNumber", "address", "history", "bankAccount")) copy.remove(key);
        return copy;
    }

    // ------------------------------------------------------------ records

    private static void checkId(String id) {
        if (id == null || !id.matches("[A-Za-z0-9_:.-]{1,120}")) throw new ApiException(400, "Invalid id");
    }

    synchronized Map<String, Object> save(AdminContext actor, String collection, String id, Map<String, Object> body, boolean merge) {
        access.requireWriteCollection(actor, collection);
        String key = id == null ? store.newId(collection.substring(0, Math.min(4, collection.length()))) : id;
        checkId(key);
        Map<String, Object> previous = store.find(collection, key);
        Map<String, Object> next = new LinkedHashMap<>();
        if (merge && previous != null) next.putAll(previous);
        next.putAll(body);
        if ("bookings".equals(collection)) keepServerFields(previous, next);
        validate(actor, collection, key, previous, next);
        if (previous == null) next.put("createdBy", actor.email() == null ? "" : actor.email());
        else if (previous.get("createdBy") != null) next.put("createdBy", previous.get("createdBy"));
        next.put("updatedBy", actor.email() == null ? "" : actor.email());
        Map<String, Object> saved = store.put(collection, key, next);
        afterSave(actor, collection, key, previous, saved);
        String before = str(previous, "status");
        String after = str(saved, "status");
        String approvalBefore = str(previous, "approval");
        String approvalAfter = str(saved, "approval");
        String detail = str(saved, "name", str(saved, "title", str(saved, "reference")));
        if (!before.equals(after) && !after.isEmpty()) detail = (detail + " status: " + (before.isEmpty() ? "" : before + " → ") + after).trim();
        if (!approvalBefore.equals(approvalAfter) && !approvalAfter.isEmpty()) detail = (detail + " approval: " + approvalAfter).trim();
        app.recordAudit(actor, collection + (previous == null ? ".create" : ".update"), collection, key, detail.isEmpty() ? null : detail);
        return saved;
    }

    private static void keepServerFields(Map<String, Object> previous, Map<String, Object> next) {
        for (String field : SERVER_FIELDS) {
            Object value = previous == null ? null : previous.get(field);
            if (value != null) next.put(field, value);
            else next.remove(field);
        }
    }

    private void validate(AdminContext actor, String collection, String id, Map<String, Object> previous, Map<String, Object> next) {
        if (MONEY.contains(collection)) {
            double amount = num(next, "amount", Double.NaN);
            if (Double.isNaN(amount) || Math.abs(amount) > 10_000_000) throw new ApiException(400, "Enter a valid amount");
            if (!"adjustments".equals(collection) && amount <= 0) throw new ApiException(400, "Amount must be greater than zero");
            next.put("amount", Math.round(amount * 100) / 100.0);
        }
        if ("payouts".equals(collection) && !access.canEdit(actor, "finance")) {
            String type = str(next, "payeeType");
            boolean ok = ("guide".equals(type) && access.canEdit(actor, "guides"))
                || ("driver".equals(type) && access.canEdit(actor, "transport"));
            if (!ok || (previous != null && !type.equals(str(previous, "payeeType")))) {
                throw new ApiException(403, "Your role cannot change this payout");
            }
        }
        if ("adjustments".equals(collection) && "approved".equals(str(previous, "status"))) {
            AdminAccess.requireOwner(actor);
        }
        if ("adjustments".equals(collection) && "approved".equals(str(next, "status")) && !"approved".equals(str(previous, "status"))) {
            AdminAccess.requireOwner(actor);
            next.put("approvedBy", actor.email());
        }
        if ("refunds".equals(collection)) {
            String bookingId = str(next, "bookingId");
            BookingInquiry booking = app.bookingById(bookingId);
            String status = str(next, "status", "pending");
            if (!List.of("pending", "approved", "rejected", "completed").contains(status)) throw new ApiException(400, "Invalid refund status");
            if ("completed".equals(str(previous, "status")) && !"completed".equals(status)) {
                throw new ApiException(400, "A completed refund cannot be changed");
            }
            if (!"rejected".equals(status)) {
                double paid = paidFor(booking);
                double others = store.list("refunds").stream()
                    .filter(r -> bookingId.equals(str(r, "bookingId")) && !id.equals(str(r, "id")) && !"rejected".equals(str(r, "status")))
                    .mapToDouble(r -> num(r, "amount", 0)).sum();
                others += members.recentCredits().stream()
                    .filter(c -> bookingId.equals(c.bookingId()) && "refund".equals(c.kind()) && c.isActive())
                    .mapToDouble(PaymentCredit::amountUsd).sum();
                double left = paid - others;
                if (num(next, "amount", 0) > left + 0.001) {
                    throw new ApiException(400, String.format(Locale.ROOT, "Refund exceeds the refundable amount ($%.2f)", Math.max(0, left)));
                }
            }
            if ("completed".equals(status) && str(next, "refundedOn").isEmpty()) next.put("refundedOn", today().toString());
        }
        if ("payments".equals(collection)) {
            if (!str(next, "bookingId").isEmpty()) app.bookingById(str(next, "bookingId"));
            if ("paid".equals(str(next, "status")) && !"paid".equals(str(previous, "status"))) {
                next.put("verifiedBy", actor.email());
            }
        }
        if ("schedules".equals(collection)) {
            String end = str(next, "returnDate");
            String start = str(next, "departureDate");
            if (!end.isEmpty() && !start.isEmpty() && end.compareTo(start) < 0) {
                throw new ApiException(400, "Return date must be on or after the departure date");
            }
        }
        if ("promos".equals(collection)) {
            double percent = num(next, "percent", 0);
            if ("percent".equals(str(next, "type")) && (percent <= 0 || percent > 100)) {
                throw new ApiException(400, "Percentage must be between 1 and 100");
            }
        }
        if ("reportSchedules".equals(collection)) {
            if (!str(next, "email").matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw new ApiException(400, "Enter a valid email");
        }
    }

    private void afterSave(AdminContext actor, String collection, String id, Map<String, Object> previous, Map<String, Object> saved) {
        if ("customers".equals(collection) && app.accounts().guestBlocked(id)) {
            app.accounts().adminSignOutGuest(id);
        }
        String bookingId = str(saved, "bookingId");
        if ("refunds".equals(collection)) {
            String status = str(saved, "status");
            boolean changed = !status.equals(str(previous, "status"));
            if ("completed".equals(status) && changed) {
                members.addMoneyMessage(bookingId, "A refund of $" + money(num(saved, "amount", 0)) + " has been processed.");
            }
            if (("completed".equals(status) || "rejected".equals(status))
                && (changed || num(saved, "amount", 0) != num(previous, "amount", 0))) {
                members.syncBookingRefund(bookingId);
            }
        }
        if (("payments".equals(collection) && "paid".equals(str(saved, "status")))
            || ("adjustments".equals(collection) && "approved".equals(str(saved, "status")))) {
            app.retireCoveredDeposit(bookingId);
        }
        if ("schedules".equals(collection) && previous != null) {
            String service = str(saved, "service");
            String from = str(previous, "departureDate");
            String to = str(saved, "departureDate");
            // Tour departures move their bookings in AppService.updateTourDeparture.
            if (service.startsWith("package:") && service.equals(str(previous, "service"))
                && !from.isEmpty() && !to.isEmpty() && !from.equals(to)) {
                app.shiftPackageScheduleBookings(id, service, from, to, "cancelled".equals(str(previous, "status")));
            }
        }
    }

    synchronized void delete(AdminContext actor, String collection, String id) {
        access.requireWriteCollection(actor, collection);
        Map<String, Object> previous = store.find(collection, id);
        if (previous == null) return;
        if ("payouts".equals(collection) && !access.canEdit(actor, "finance")) {
            throw new ApiException(403, "Only finance can delete payouts");
        }
        if ("adjustments".equals(collection) && "approved".equals(str(previous, "status"))) {
            AdminAccess.requireOwner(actor);
        }
        if ("refunds".equals(collection) && "completed".equals(str(previous, "status"))) {
            throw new ApiException(400, "A completed refund cannot be deleted");
        }
        store.delete(collection, id);
        app.recordAudit(actor, collection + ".delete", collection, id, str(previous, "name", null));
    }

    // ------------------------------------------------------------ money

    double totalFor(BookingInquiry b) {
        return app.bookingTotal(b);
    }

    double paidFor(BookingInquiry b) {
        double paid = 0;
        if ("paid".equals(b.depositStatusOrNone())) {
            paid += b.depositAmountUsd() == null ? stripe.defaultDepositUsd() : b.depositAmountUsd();
        }
        return paid + AdminLedger.paid(store, b.id());
    }

    private static String money(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.2f", value);
    }

    // ------------------------------------------------------------ files

    Map<String, Object> upload(AdminContext actor, Map<String, Object> body) {
        String module = str(body, "module");
        if (!AdminAccess.MODULES.contains(module)) throw new ApiException(400, "Unknown module");
        access.requireEdit(actor, module);
        String data = str(body, "data");
        int comma = data.indexOf(',');
        if (comma < 0 || !data.startsWith("data:")) throw new ApiException(400, "Invalid file");
        if (data.length() > MAX_FILE * 4L / 3 + 200) throw new ApiException(413, "Files can be up to 10 MB");
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(data.substring(comma + 1));
        } catch (IllegalArgumentException exception) {
            throw new ApiException(400, "Invalid file");
        }
        String type = detect(bytes);
        if (type == null) throw new ApiException(400, "Upload a JPG, PNG, WebP, PDF, or MP4 file");
        if (bytes.length > MAX_FILE) throw new ApiException(413, "Files can be up to 10 MB");
        if (type.startsWith("image/") && bytes.length > MAX_IMAGE) throw new ApiException(413, "Images can be up to 3 MB");
        boolean isPublic = bool(body, "public", false);
        if (isPublic && "application/pdf".equals(type)) throw new ApiException(400, "PDF files must stay private");
        String name = str(body, "name", "file").replaceAll("[\\\\/\\r\\n\"]", "_");
        if (name.length() > 120) name = name.substring(name.length() - 120);
        String id = store.newId("f");
        store.saveFile(new DatabaseStore.AdminFileRow(id, name, type, isPublic, module, bytes));
        app.recordAudit(actor, "file.upload", module, id, name);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("name", name);
        out.put("type", type);
        out.put("size", bytes.length);
        out.put("url", isPublic ? "/media/" + id : "");
        out.put("uploadedAt", Instant.now().toString());
        return out;
    }

    static String detect(byte[] b) {
        if (b.length < 12) return null;
        if ((b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if ((b[0] & 0xff) == 0xff && (b[1] & 0xff) == 0xd8 && (b[2] & 0xff) == 0xff) return "image/jpeg";
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        if (b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return "application/pdf";
        if (b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p') return "video/mp4";
        return null;
    }

    DatabaseStore.AdminFileRow file(AdminContext actor, String id) {
        DatabaseStore.AdminFileRow file = store.findFile(id);
        if (file == null) throw new ApiException(404, "File not found");
        if (!file.isPublic()) access.requireView(actor, file.module());
        return file;
    }

    void deleteFile(AdminContext actor, String id) {
        DatabaseStore.AdminFileRow file = store.findFile(id);
        if (file == null) return;
        access.requireEdit(actor, file.module());
        store.deleteFile(id);
        app.recordAudit(actor, "file.delete", file.module(), id, file.name());
    }

    // ------------------------------------------------------------ messaging

    private Map<String, String> vars(BookingInquiry b, String note) {
        Map<String, String> vars = new HashMap<>();
        String label = app.bookingSelectionLabel(b.selection());
        vars.put("name", b.name());
        vars.put("service", label == null ? "your trip" : label);
        vars.put("start", b.checkIn());
        vars.put("end", b.checkOut());
        vars.put("guests", String.valueOf(b.guests()));
        vars.put("reference", b.confirmationNumber() == null || b.confirmationNumber().isBlank() ? b.id() : b.confirmationNumber());
        vars.put("balance", "$" + money(Math.max(0, totalFor(b) - paidFor(b))));
        vars.put("note", note == null ? "" : note);
        return vars;
    }

    Map<String, Object> preview(String bookingId, String template, String note) {
        String[] rendered = AdminRules.template(store, template, vars(app.bookingById(bookingId), note));
        return Map.of("subject", rendered[0], "body", rendered[1]);
    }

    /** Delivers by email and, when the customer has an account, to their website inbox. */
    Map<String, Object> send(AdminContext actor, Map<String, Object> body) {
        String bookingId = str(body, "bookingId");
        String userId = str(body, "customerId");
        String ticketId = str(body, "ticketId");
        String email = str(body, "email");
        String subject = str(body, "subject");
        String text = str(body, "body");
        String channel = str(body, "channel", "both");
        String kind = str(body, "kind", "message");
        BookingInquiry booking = bookingId.isEmpty() ? null : app.bookingById(bookingId);
        if (booking != null) {
            if (email.isEmpty()) email = booking.email();
            if (userId.isEmpty() && booking.userId() != null) userId = booking.userId();
            if ((subject.isEmpty() || text.isEmpty()) && AdminRules.TEMPLATES.containsKey(kind)) {
                String[] rendered = AdminRules.template(store, kind, vars(booking, str(body, "note")));
                subject = rendered[0];
                text = rendered[1];
            }
        }
        if (subject.isEmpty() || text.isEmpty()) throw new ApiException(400, "Enter a subject and a message");
        if (subject.length() > 200 || text.length() > 1900) throw new ApiException(400, "Message is too long");
        GuestUserRecord user = !userId.isEmpty() ? app.accounts().findUserById(userId)
            : email.isEmpty() ? null : app.accounts().findUserByEmail(email.toLowerCase(Locale.ROOT));
        if (user != null) {
            userId = user.id();
            if (email.isEmpty()) email = user.email();
        }
        boolean wantEmail = !"website".equals(channel);
        boolean wantSite = !"email".equals(channel) && bool(store.settings(), "notifyWebsite", true);
        boolean inApp = false;
        if (wantSite) {
            if (booking != null && (user != null || booking.userId() != null)) {
                members.addSystemMessage(booking.id(), subject + "\n\n" + text);
                inApp = true;
            } else if (user != null) {
                inApp = true;
            }
        }
        boolean emailed = wantEmail && !email.isEmpty() && notifier.deliver(email, subject, text);
        String delivery = emailed && inApp ? "email+website" : emailed ? "email" : inApp ? "website" : "not_delivered";
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("kind", kind);
        row.put("subject", subject);
        row.put("body", text);
        row.put("email", email);
        row.put("customerId", userId);
        row.put("bookingId", bookingId);
        row.put("ticketId", ticketId);
        row.put("delivery", delivery);
        // Guests cannot open threads on canceled bookings, so those messages also go to the inbox.
        row.put("inbox", inApp && (booking == null || (user != null && "canceled".equals(booking.statusOrNew()))));
        row.put("sentBy", actor.email() == null ? "" : actor.email());
        Map<String, Object> saved = store.put("messages", store.newId("msg"), row);
        app.recordAudit(actor, "message." + kind, booking != null ? "booking" : "customer", booking != null ? booking.id() : userId.isEmpty() ? email : userId, delivery);
        return saved;
    }

    List<Map<String, Object>> notifySchedule(AdminContext actor, String id, String note) {
        TourDepartureAdmin dep = app.listTourDeparturesAdmin(null, true).stream()
            .filter(d -> d.id().equals(id)).findFirst().orElse(null);
        Map<String, Object> ext = store.get("schedules", id);
        String tour = dep != null ? dep.tourSlug() : null;
        String service = dep != null ? "tour:" + tour : str(ext, "service");
        String date = dep != null ? dep.departureDate() : str(ext, "departureDate");
        String previousDate = str(ext, "previousDate");
        if (service.isEmpty()) throw new ApiException(404, "Schedule not found");
        List<Map<String, Object>> sent = new ArrayList<>();
        for (BookingInquiry b : app.bookings()) {
            if (!List.of("new", "replied", "confirmed").contains(b.statusOrNew())) continue;
            boolean linked = id.equals(str(store.get("bookings", b.id()), "scheduleId"));
            boolean match = (service.equals(b.selection()) || (tour != null && tour.equals(app.tourForBooking(b))))
                && (b.checkIn().equals(date) || b.checkIn().equals(previousDate));
            if (!linked && !match) continue;
            Map<String, String> vars = vars(b, note);
            String time = str(ext, "departureTime");
            vars.put("start", time.isEmpty() ? date : date + " " + time);
            String[] rendered = AdminRules.template(store, "schedule", vars);
            sent.add(send(actor, Map.of("bookingId", b.id(), "kind", "schedule", "subject", rendered[0], "body", rendered[1])));
        }
        return sent;
    }

    List<Map<String, Object>> inbox(String userId) {
        return store.safeList("messages").stream()
            .filter(m -> userId.equals(str(m, "customerId")) && bool(m, "inbox", false))
            .map(m -> Map.<String, Object>of("id", str(m, "id"), "subject", str(m, "subject"), "body", str(m, "body"), "createdAt", str(m, "createdAt")))
            .sorted((a, b) -> str(b, "createdAt").compareTo(str(a, "createdAt")))
            .limit(20)
            .toList();
    }

    // ------------------------------------------------------------ automation

    @PostConstruct
    void start() {
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "admin-automation");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleWithFixedDelay(() -> {
            try {
                runAutomation();
            } catch (Exception exception) {
                System.err.println("[automation] failed: " + exception.getMessage());
            }
        }, 2, 60, TimeUnit.MINUTES);
    }

    @PreDestroy
    void stop() {
        if (scheduler != null) scheduler.shutdownNow();
    }

    private static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    synchronized Map<String, Object> runAutomation() {
        int reminders = 0;
        int reports = 0;
        if (!store.available()) return Map.of("reminders", 0, "reports", 0);
        Map<String, Object> settings = store.settings();
        LocalDate now = today();
        boolean trips = bool(settings, "autoReminders", false);
        boolean balances = bool(settings, "autoPaymentReminders", false);
        if (trips || balances) {
            int days = Math.max(1, (int) num(settings, "reminderDays", 2));
            String limit = now.plusDays(days).toString();
            for (BookingInquiry b : app.bookings()) {
                if (!"confirmed".equals(b.statusOrNew())) continue;
                if (b.checkIn().compareTo(now.toString()) < 0 || b.checkIn().compareTo(limit) > 0) continue;
                Map<String, Object> state = store.get("automation", b.id());
                Map<String, Object> update = new LinkedHashMap<>();
                if (trips && !b.checkIn().equals(str(state, "reminded"))) {
                    send(AdminRules.SYSTEM, Map.of("bookingId", b.id(), "kind", "reminder"));
                    update.put("reminded", b.checkIn());
                    reminders++;
                }
                if (balances && str(state, "paymentReminded").isEmpty() && totalFor(b) - paidFor(b) > 0.5) {
                    send(AdminRules.SYSTEM, Map.of("bookingId", b.id(), "kind", "payment"));
                    update.put("paymentReminded", now.toString());
                    reminders++;
                }
                if (!update.isEmpty()) store.patch("automation", b.id(), update);
            }
        }
        for (Map<String, Object> schedule : store.list("reportSchedules")) {
            if (!"active".equals(str(schedule, "status", "active"))) continue;
            String last = str(schedule, "lastRun");
            int every = switch (str(schedule, "frequency")) {
                case "daily" -> 1;
                case "monthly" -> 30;
                default -> 7;
            };
            if (!last.isEmpty() && LocalDate.parse(last).plusDays(every).isAfter(now)) continue;
            if (runReport(schedule)) reports++;
        }
        return Map.of("reminders", reminders, "reports", reports);
    }

    boolean runReport(Map<String, Object> schedule) {
        int every = switch (str(schedule, "frequency")) {
            case "daily" -> 1;
            case "monthly" -> 30;
            default -> 7;
        };
        LocalDate to = today();
        String from = to.minusDays(every - 1L).toString();
        String report = str(schedule, "report", "summary");
        List<BookingInquiry> rows = app.bookings().stream().filter(b -> b.createdAt().compareTo(from) >= 0).toList();
        StringBuilder text = new StringBuilder(str(schedule, "name", "An Việt report")).append('\n')
            .append("Period: ").append(from).append(" to ").append(to).append("\n\n");
        double value = 0;
        double received = 0;
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (BookingInquiry b : rows) {
            String status = switch (b.statusOrNew()) {
                case "confirmed" -> "Confirmed";
                case "closed" -> "Completed";
                case "canceled" -> "Cancelled";
                default -> "Pending";
            };
            counts.merge(status, 1, Integer::sum);
            if ("Confirmed".equals(status) || "Completed".equals(status)) value += totalFor(b);
            received += paidFor(b);
        }
        text.append("Bookings: ").append(rows.size()).append('\n');
        counts.forEach((k, v) -> text.append("  ").append(k).append(": ").append(v).append('\n'));
        text.append("Booking value: $").append(money(value)).append('\n');
        text.append("Payments received: $").append(money(received)).append('\n');
        long customers = app.accounts().listGuests().stream().filter(g -> g.createdAt().compareTo(from) >= 0).count();
        text.append("New customers: ").append(customers).append('\n');
        if ("bookings".equals(report) || "payments".equals(report)) {
            text.append("\nDetails\n");
            for (BookingInquiry b : rows.stream().limit(200).toList()) {
                String label = app.bookingSelectionLabel(b.selection());
                text.append(b.id()).append(" | ").append(b.name()).append(" | ").append(label == null ? b.interest() : label)
                    .append(" | ").append(b.checkIn()).append(" | ").append(b.statusOrNew())
                    .append(" | $").append(money(totalFor(b))).append(" | paid $").append(money(paidFor(b))).append('\n');
            }
        }
        boolean ok = notifier.deliver(str(schedule, "email"), str(schedule, "name", "An Việt report") + " — " + to, text.toString());
        Map<String, Object> update = new LinkedHashMap<>();
        update.put("lastResult", ok ? "Sent" : notifier.emailConfigured() ? "Delivery failed" : "Email not configured");
        update.put("lastContent", text.toString());
        update.put("lastRun", to.toString());
        store.patch("reportSchedules", str(schedule, "id"), update);
        return ok;
    }

    // ------------------------------------------------------------ backup

    Map<String, Object> backup(AdminContext actor) {
        app.recordAudit(actor, "backup.download", "settings", "global");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("format", "anviet-admin-backup");
        out.put("version", 1);
        out.put("createdAt", Instant.now().toString());
        Map<String, List<Map<String, Object>>> records = new LinkedHashMap<>(store.all());
        records.remove("automation");
        out.put("records", records);
        out.put("core", Map.of(
            "homestays", app.homestays(), "tours", app.tours(), "packages", app.packages(),
            "bookings", app.bookings(), "customers", app.accounts().listGuests(),
            "rooms", app.listStayRoomsAdmin(null), "guides", app.listTourGuidesAdmin(),
            "vehicles", app.listTransportVehiclesAdmin(), "expenses", app.listFinanceExpensesAdmin(),
            "tickets", app.listSupportTicketsAdmin(null)
        ));
        return out;
    }

    synchronized int restore(AdminContext actor, Map<String, Object> body) {
        if (!"anviet-admin-backup".equals(str(body, "format"))) throw new ApiException(400, "This is not an An Việt backup file");
        Map<String, Object> records = obj(body, "records");
        List<DatabaseStore.AdminRecordRow> rows = new ArrayList<>();
        Set<String> restored = new java.util.HashSet<>();
        for (String collection : records.keySet()) {
            if (!AdminAccess.COLLECTIONS.containsKey(collection) && !"messages".equals(collection)) continue;
            for (Map<String, Object> row : AdminStore.objs(records, collection)) {
                String id = str(row, "id");
                checkId(id);
                Map<String, Object> payload = store.normalize(id, row, null);
                if ("bookings".equals(collection)) {
                    Map<String, Object> current = store.get(collection, id);
                    for (String field : SERVER_FIELDS) {
                        if (current.get(field) != null) payload.put(field, current.get(field));
                    }
                }
                rows.add(new DatabaseStore.AdminRecordRow(collection, id, payload));
                restored.add(collection + "/" + id);
            }
        }
        int count = rows.size();
        // Dropping these would publish drafts and strip promo limits from records created after the backup.
        for (String collection : ATTACHED) {
            for (Map<String, Object> row : store.list(collection)) {
                String id = str(row, "id");
                if (!id.isEmpty() && !restored.contains(collection + "/" + id)) {
                    rows.add(new DatabaseStore.AdminRecordRow(collection, id, row));
                }
            }
        }
        store.replaceAll(rows, List.of("automation"));
        app.recordAudit(actor, "backup.restore", "settings", "global", count + " records");
        return count;
    }

    // ------------------------------------------------------------ public site

    private static Map<String, Object> pick(Map<String, Object> row, String... keys) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String key : keys) if (row.get(key) != null) out.put(key, row.get(key));
        return out;
    }

    Map<String, Object> siteConfig() {
        Map<String, Object> s = store.settings();
        Map<String, Object> out = pick(s, "siteName", "siteDescription", "logo", "contactEmail", "contactPhone", "contactAddress",
            "maintenanceMode", "maintenanceMessage", "languages", "currencies", "vndPerUsd", "mmkPerUsd",
            "termsText", "privacyText", "cancellationText");
        out.put("content", store.safeList("content").stream()
            .filter(c -> "published".equals(str(c, "status")))
            .map(c -> pick(c, "id", "kind", "title", "summary", "body", "image", "link", "linkLabel")).toList());
        String now = today().toString();
        List<Map<String, Object>> promos = new ArrayList<>();
        List<Map<String, Object>> featured = store.safeList("promos").stream()
            .filter(p -> bool(p, "featured", false) && "active".equals(str(p, "status", "active"))
                && (str(p, "startDate").isEmpty() || str(p, "startDate").compareTo(now) <= 0))
            .toList();
        if (!featured.isEmpty()) {
            for (PromoCode code : app.accounts().listPromoCodes()) {
                if (!code.active() || code.usedCount() >= code.maxRedemptions()) continue;
                if (code.expiresAt() != null && Instant.now().isAfter(Instant.parse(code.expiresAt()))) continue;
                for (Map<String, Object> p : featured) {
                    if (!code.id().equals(str(p, "id"))) continue;
                    Map<String, Object> row = pick(p, "name", "description", "type", "percent", "image");
                    row.put("code", code.code());
                    row.put("discountUsd", code.discountUsd());
                    promos.add(row);
                }
            }
        }
        out.put("promotions", promos);
        return out;
    }

    Map<String, Object> listing(String selection) {
        if (!AdminRules.visible(store, selection)) throw new ApiException(404, "Listing not found");
        Map<String, Object> ext = AdminRules.listing(store, selection);
        Map<String, Object> out = selection.startsWith("homestay:")
            ? pick(ext, "checkInTime", "checkOutTime", "smokingAllowed", "petsAllowed", "houseRules", "featured")
            : pick(ext, "category", "highlights", "exclusions", "inclusions", "meetingPoint", "cancellationPolicy",
                "minParticipants", "maxParticipants", "childPrice", "groupPrice", "groupSize", "images", "videos", "itinerary", "featured");
        out.put("reviews", store.safeList("reviews").stream()
            .filter(r -> selection.equals(str(r, "service")) && "published".equals(str(r, "status"))
                && !List.of("guide", "transport").contains(str(r, "type")))
            .map(r -> pick(r, "customerName", "rating", "comment", "date", "response")).toList());
        return out;
    }
}
