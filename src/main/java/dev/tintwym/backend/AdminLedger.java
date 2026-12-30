package dev.tintwym.backend;

import static dev.tintwym.backend.AdminStore.num;
import static dev.tintwym.backend.AdminStore.str;

import java.util.List;
import java.util.Map;

/** Money recorded in the admin workspace ledger, shared by services that must not call each other. */
final class AdminLedger {
    private AdminLedger() {}

    /** Paid ledger payments plus approved adjustments. Excludes the Stripe deposit. */
    static double paid(AdminStore store, String bookingId) {
        if (store == null) return 0;
        double paid = 0;
        for (Map<String, Object> p : store.safeList("payments")) {
            if (bookingId.equals(str(p, "bookingId")) && "paid".equals(str(p, "status"))) paid += num(p, "amount", 0);
        }
        for (Map<String, Object> a : store.safeList("adjustments")) {
            if (bookingId.equals(str(a, "bookingId")) && "approved".equals(str(a, "status"))) paid += num(a, "amount", 0);
        }
        return paid;
    }

    static List<Map<String, Object>> refunds(AdminStore store, String bookingId) {
        if (store == null) return List.of();
        return store.safeList("refunds").stream().filter(r -> bookingId.equals(str(r, "bookingId"))).toList();
    }

    static String status(Map<String, Object> refund) {
        return str(refund, "status", "pending");
    }

    static boolean open(Map<String, Object> refund) {
        String status = status(refund);
        return "pending".equals(status) || "approved".equals(status);
    }

    static double completed(List<Map<String, Object>> refunds) {
        return refunds.stream().filter(r -> "completed".equals(status(r))).mapToDouble(r -> num(r, "amount", 0)).sum();
    }

    static double active(List<Map<String, Object>> refunds) {
        return refunds.stream().filter(r -> !"rejected".equals(status(r))).mapToDouble(r -> num(r, "amount", 0)).sum();
    }
}
