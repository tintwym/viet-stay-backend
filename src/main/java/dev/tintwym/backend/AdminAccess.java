package dev.tintwym.backend;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Module-level access for admin roles. Levels: none, view, edit. */
@Component
public class AdminAccess {
    static final List<String> MODULES = List.of(
        "dashboard", "customers", "homestays", "rooms", "packages", "schedules", "guides", "transport",
        "bookings", "finance", "reviews", "promotions", "support", "reports", "plans", "settings"
    );
    static final List<String> ROLES = List.of("owner", "ops", "finance", "support", "viewer");

    /** collection -> owning module */
    static final Map<String, String> COLLECTIONS = new LinkedHashMap<>();
    /** Collections any signed-in admin may read because other modules depend on them. */
    static final Set<String> SHARED = Set.of(
        "settings", "destinations", "categories", "homestays", "rooms", "trips", "schedules",
        "guides", "vehicles", "providers", "templates", "bookings", "customers"
    );

    static {
        COLLECTIONS.put("customers", "customers");
        COLLECTIONS.put("homestays", "homestays");
        COLLECTIONS.put("providers", "homestays");
        COLLECTIONS.put("rooms", "rooms");
        COLLECTIONS.put("trips", "packages");
        COLLECTIONS.put("schedules", "schedules");
        COLLECTIONS.put("guides", "guides");
        COLLECTIONS.put("vehicles", "transport");
        COLLECTIONS.put("drivers", "transport");
        COLLECTIONS.put("transfers", "transport");
        COLLECTIONS.put("bookings", "bookings");
        COLLECTIONS.put("cancellations", "bookings");
        COLLECTIONS.put("payments", "finance");
        COLLECTIONS.put("refunds", "finance");
        COLLECTIONS.put("payouts", "finance");
        COLLECTIONS.put("invoices", "finance");
        COLLECTIONS.put("adjustments", "finance");
        COLLECTIONS.put("reconciliations", "finance");
        COLLECTIONS.put("expenses", "finance");
        COLLECTIONS.put("reviews", "reviews");
        COLLECTIONS.put("promos", "promotions");
        COLLECTIONS.put("tickets", "support");
        COLLECTIONS.put("templates", "support");
        COLLECTIONS.put("faqs", "support");
        COLLECTIONS.put("reportSchedules", "reports");
        COLLECTIONS.put("destinations", "settings");
        COLLECTIONS.put("categories", "settings");
        COLLECTIONS.put("content", "settings");
        COLLECTIONS.put("settings", "settings");
    }

    private final AdminStore store;

    public AdminAccess(AdminStore store) {
        this.store = store;
    }

    static String defaultLevel(String role, String module) {
        return switch (role) {
            case "owner" -> "edit";
            case "ops" -> "edit";
            case "finance" -> switch (module) {
                case "finance", "reports" -> "edit";
                case "dashboard", "bookings", "customers", "guides", "transport", "homestays", "packages" -> "view";
                default -> "none";
            };
            case "support" -> switch (module) {
                case "support", "reviews" -> "edit";
                case "dashboard", "bookings", "customers", "schedules", "plans" -> "view";
                default -> "none";
            };
            case "viewer" -> "view";
            default -> "none";
        };
    }

    String level(String role, String module) {
        if ("owner".equals(role)) return "edit";
        String custom = AdminStore.str(AdminStore.obj(AdminStore.obj(store.settings(), "permissions"), role), module);
        String level = List.of("none", "view", "edit").contains(custom) ? custom : defaultLevel(role, module);
        if ("viewer".equals(role) && "edit".equals(level)) return "view";
        return level;
    }

    Map<String, String> matrix(String role) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String module : MODULES) out.put(module, level(role, module));
        return out;
    }

    boolean canView(AdminContext actor, String module) {
        return !"none".equals(level(actor.role(), module));
    }

    boolean canEdit(AdminContext actor, String module) {
        return "edit".equals(level(actor.role(), module));
    }

    void requireView(AdminContext actor, String module) {
        if (!canView(actor, module)) throw new ApiException(403, "Your role cannot open this module");
    }

    void requireEdit(AdminContext actor, String module) {
        if (!canEdit(actor, module)) throw new ApiException(403, "Your role cannot change this module");
    }

    static void requireOwner(AdminContext actor) {
        if (!"owner".equals(actor.role())) throw new ApiException(403, "Owner role required");
    }

    boolean canReadCollection(AdminContext actor, String collection) {
        String module = COLLECTIONS.get(collection);
        if (module == null) return false;
        if (SHARED.contains(collection) || canView(actor, module)) return true;
        // Finance data feeds reports, customer history, and booking balances.
        return "finance".equals(module) && (canView(actor, "reports")
            || (List.of("payments", "refunds", "invoices", "adjustments").contains(collection)
                && (canView(actor, "bookings") || canView(actor, "customers")))
            || ("payouts".equals(collection) && (canView(actor, "guides") || canView(actor, "transport"))));
    }

    void requireWriteCollection(AdminContext actor, String collection) {
        String module = COLLECTIONS.get(collection);
        if (module == null) throw new ApiException(404, "Unknown collection");
        // Global settings hold permissions and security rules.
        if ("settings".equals(collection)) requireOwner(actor);
        if (canEdit(actor, module)) return;
        if ("providers".equals(collection) && canEdit(actor, "packages")) return;
        if ("payouts".equals(collection) && (canEdit(actor, "guides") || canEdit(actor, "transport"))) return;
        if ("invoices".equals(collection) && canEdit(actor, "bookings")) return;
        throw new ApiException(403, "Your role cannot change this module");
    }

    /** Maps an existing /api/admin path to its module, or null when it is shared. */
    static String moduleForPath(String path) {
        String rest = path.startsWith("/api/admin/") ? path.substring(11) : "";
        String head = rest.split("/")[0];
        return switch (head) {
            case "bookings" -> rest.endsWith("/credit") || rest.contains("/mmqr") ? "finance" : "bookings";
            case "mmqr", "credits", "expenses", "stripe" -> "finance";
            case "trip-plans" -> "plans";
            case "guests", "redemptions" -> "customers";
            case "promos", "price-alerts" -> "promotions";
            case "calendar-blocks" -> "homestays";
            case "alerts", "audit-log" -> "settings";
            case "tour-departures" -> "schedules";
            case "stay-reviews" -> "reviews";
            case "rooms" -> "rooms";
            case "guides" -> "guides";
            case "transport" -> "transport";
            case "support-tickets" -> "support";
            case "analytics" -> "reports";
            case "catalog" -> rest.startsWith("catalog/homestays") ? "homestays" : "packages";
            default -> null;
        };
    }
}
