package dev.tintwym.backend;

import static dev.tintwym.backend.AdminStore.bool;
import static dev.tintwym.backend.AdminStore.num;
import static dev.tintwym.backend.AdminStore.obj;
import static dev.tintwym.backend.AdminStore.str;
import static dev.tintwym.backend.AdminStore.strings;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Rules configured in the admin workspace that affect the public site. */
final class AdminRules {
    static final AdminContext SYSTEM = new AdminContext("system", "owner", "system");

    private AdminRules() {}

    static Map<String, Object> listing(AdminStore store, String selection) {
        if (selection == null) return Map.of();
        if (selection.startsWith("homestay:")) return store.get("homestays", selection.substring(9));
        return store.get("trips", selection);
    }

    static boolean visible(AdminStore store, String selection) {
        Map<String, Object> ext = listing(store, selection);
        if (ext.isEmpty()) return true;
        String status = str(ext, "status");
        String approval = str(ext, "approval");
        return (status.isEmpty() || "active".equals(status) || "published".equals(status))
            && (approval.isEmpty() || "approved".equals(approval));
    }

    static <T> List<T> publicList(AdminStore store, List<T> items, Function<T, String> key) {
        return items.stream()
            .filter(item -> visible(store, key.apply(item)))
            .sorted(Comparator.comparing(item -> bool(listing(store, key.apply(item)), "featured", false) ? 0 : 1))
            .toList();
    }

    static boolean scheduleCancelled(AdminStore store, String id) {
        return "cancelled".equals(str(store.get("schedules", id), "status"));
    }

    /** A manual status that stops new public bookings; staff can still manage existing ones. */
    static boolean scheduleClosed(Map<String, Object> schedule) {
        return List.of("full", "ongoing", "completed").contains(str(schedule, "status"));
    }

    static boolean scheduleClosed(AdminStore store, String id) {
        return scheduleClosed(store.get("schedules", id));
    }

    static void checkBookingRules(AdminStore store, BookingRequest request, String selection) {
        Map<String, Object> settings = store.settings();
        if (bool(settings, "maintenanceMode", false)) {
            throw new ApiException(503, str(settings, "maintenanceMessage", "The website is under maintenance. Please try again later."));
        }
        LocalDate start = LocalDate.parse(request.checkIn());
        LocalDate end = LocalDate.parse(request.checkOut());
        int lead = (int) num(settings, "minLeadDays", 0);
        if (lead > 0 && start.isBefore(LocalDate.now().plusDays(lead))) {
            throw new ApiException(400, "Please book at least " + lead + " day(s) in advance");
        }
        int maxNights = (int) num(settings, "maxNights", 0);
        if (maxNights > 0 && selection != null && selection.startsWith("homestay:")
            && ChronoUnit.DAYS.between(start, end) > maxNights) {
            throw new ApiException(400, "Stays can be booked for up to " + maxNights + " nights");
        }
        if (selection == null) return;
        if (!visible(store, selection)) throw new ApiException(409, "This listing is not available right now");
        if (!selection.startsWith("homestay:")) {
            Map<String, Object> ext = listing(store, selection);
            int max = (int) num(ext, "maxParticipants", 0);
            if (max > 0 && request.guests() > max) {
                throw new ApiException(400, "This trip takes up to " + max + " participants");
            }
        }
    }

    static int promoDiscount(PromoCode promo, Map<String, Object> ext, String selection, int amount, boolean returning) {
        String scope = str(ext, "scope", "all");
        String kind = selection == null || !selection.contains(":") ? "" : selection.substring(0, selection.indexOf(':'));
        boolean inScope = switch (scope) {
            case "all" -> true;
            case "homestays" -> "homestay".equals(kind);
            case "trips" -> "tour".equals(kind) || "package".equals(kind);
            case "selected" -> selection != null && strings(ext, "services").contains(selection);
            default -> true;
        };
        if (!inScope) throw new ApiException(400, "This promo code does not apply to the selected service");
        if (returning) throw new ApiException(400, "This promo code is for first bookings only");
        double min = num(ext, "minBooking", 0);
        if (min > 0 && amount < min) {
            throw new ApiException(400, "This promo code needs a booking of at least $" + Math.round(min));
        }
        double discount = "percent".equals(str(ext, "type"))
            ? amount * num(ext, "percent", 0) / 100.0
            : promo.discountUsd();
        double cap = num(ext, "maxDiscount", 0);
        if (cap > 0) discount = Math.min(discount, cap);
        if (amount > 0) discount = Math.min(discount, amount);
        return (int) Math.round(discount);
    }

    static final Map<String, String[]> TEMPLATES = Map.of(
        "confirmation", new String[] {
            "Your booking is confirmed — An Việt",
            "Hi {{name}},\n\nYour booking for {{service}} is confirmed.\nDates: {{start}} to {{end}}\nGuests: {{guests}}\nReference: {{reference}}\n\n— An Việt team"},
        "reminder", new String[] {
            "Reminder: {{service}} starts {{start}}",
            "Hi {{name}},\n\nThis is a reminder that {{service}} starts on {{start}}.\nReference: {{reference}}\n\n— An Việt team"},
        "cancellation", new String[] {
            "Your booking was cancelled — An Việt",
            "Hi {{name}},\n\nYour booking for {{service}} ({{start}} to {{end}}) has been cancelled.\nReference: {{reference}}\n\n— An Việt team"},
        "payment", new String[] {
            "Payment reminder for {{service}}",
            "Hi {{name}},\n\nThere is an outstanding balance of {{balance}} for {{service}}.\nReference: {{reference}}\n\n— An Việt team"},
        "schedule", new String[] {
            "Schedule update for {{service}}",
            "Hi {{name}},\n\nThe schedule for {{service}} has changed. Departure: {{start}}.\n\n{{note}}\n\n— An Việt team"}
    );

    static String[] template(AdminStore store, String key, Map<String, String> vars) {
        String[] base = TEMPLATES.getOrDefault(key, new String[] {"Message from An Việt", "{{note}}"});
        Map<String, Object> custom = obj(obj(store.settings(), "emailTemplates"), key);
        String subject = str(custom, "subject", base[0]);
        String body = str(custom, "body", base[1]);
        for (Map.Entry<String, String> entry : vars.entrySet()) {
            String value = entry.getValue() == null ? "" : entry.getValue();
            subject = subject.replace("{{" + entry.getKey() + "}}", value);
            body = body.replace("{{" + entry.getKey() + "}}", value);
        }
        return new String[] {subject, body};
    }
}
