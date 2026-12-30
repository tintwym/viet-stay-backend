package dev.tintwym.backend;

import static dev.tintwym.backend.AdminStore.str;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@RestController
@RequestMapping("/api")
public class AdminWorkspaceController {
    private static final String AUTH = "Authorization";
    private final AppService app;
    private final AdminWorkspaceService service;
    private final AdminAccess access;
    private final AdminStore store;
    private final RateLimiter limiter;

    public AdminWorkspaceController(AppService app, AdminWorkspaceService service, AdminAccess access, AdminStore store, RateLimiter limiter) {
        this.app = app;
        this.service = service;
        this.access = access;
        this.store = store;
        this.limiter = limiter;
    }

    private AdminContext editor(String auth, String module) {
        AdminContext actor = app.requireAdmin(auth);
        access.requireEdit(actor, module);
        return actor;
    }

    private AdminContext owner(String auth) {
        AdminContext actor = app.requireAdmin(auth);
        AdminAccess.requireOwner(actor);
        return actor;
    }

    @GetMapping("/admin/workspace")
    public Map<String, Object> snapshot(@RequestHeader(value = AUTH, required = false) String auth) {
        return service.snapshot(app.requireAdmin(auth));
    }

    @PostMapping("/admin/workspace/logout")
    public Map<String, Boolean> logout(@RequestHeader(value = AUTH, required = false) String auth) {
        app.accounts().adminLogout(auth);
        return Map.of("ok", true);
    }

    @PostMapping("/admin/workspace/records/{collection}")
    public Map<String, Object> create(@RequestHeader(value = AUTH, required = false) String auth,
                                      @PathVariable String collection, @RequestBody Map<String, Object> body) {
        return service.save(app.requireAdmin(auth), collection, null, body, false);
    }

    @PutMapping("/admin/workspace/records/{collection}/{id}")
    public Map<String, Object> put(@RequestHeader(value = AUTH, required = false) String auth,
                                   @PathVariable String collection, @PathVariable String id, @RequestBody Map<String, Object> body) {
        return service.save(app.requireAdmin(auth), collection, id, body, false);
    }

    @PatchMapping("/admin/workspace/records/{collection}/{id}")
    public Map<String, Object> patch(@RequestHeader(value = AUTH, required = false) String auth,
                                     @PathVariable String collection, @PathVariable String id, @RequestBody Map<String, Object> body) {
        return service.save(app.requireAdmin(auth), collection, id, body, true);
    }

    @DeleteMapping("/admin/workspace/records/{collection}/{id}")
    public Map<String, Boolean> delete(@RequestHeader(value = AUTH, required = false) String auth,
                                       @PathVariable String collection, @PathVariable String id) {
        service.delete(app.requireAdmin(auth), collection, id);
        return Map.of("ok", true);
    }

    @PostMapping("/admin/workspace/files")
    public Map<String, Object> upload(@RequestHeader(value = AUTH, required = false) String auth, @RequestBody Map<String, Object> body) {
        return service.upload(app.requireAdmin(auth), body);
    }

    @GetMapping("/admin/workspace/files/{id}")
    public ResponseEntity<byte[]> file(@RequestHeader(value = AUTH, required = false) String auth, @PathVariable String id) {
        DatabaseStore.AdminFileRow file = service.file(app.requireAdmin(auth), id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.contentType()))
            .cacheControl(CacheControl.noStore()).body(file.content());
    }

    @DeleteMapping("/admin/workspace/files/{id}")
    public Map<String, Boolean> deleteFile(@RequestHeader(value = AUTH, required = false) String auth, @PathVariable String id) {
        service.deleteFile(app.requireAdmin(auth), id);
        return Map.of("ok", true);
    }

    @PostMapping("/admin/workspace/customers")
    public GuestProfile createCustomer(@RequestHeader(value = AUTH, required = false) String auth, @RequestBody Map<String, Object> body) {
        AdminContext actor = editor(auth, "customers");
        GuestProfile guest = app.accounts().adminCreateGuest(str(body, "name"), str(body, "email"), str(body, "phone"));
        app.recordAudit(actor, "customer.create", "customer", guest.id(), guest.email());
        if (AdminStore.bool(body, "invite", false)) app.accounts().requestPasswordReset(guest.email());
        return guest;
    }

    @PatchMapping("/admin/workspace/customers/{id}")
    public GuestProfile updateCustomer(@RequestHeader(value = AUTH, required = false) String auth, @PathVariable String id,
                                       @RequestBody Map<String, Object> body) {
        AdminContext actor = editor(auth, "customers");
        GuestUserRecord current = app.accounts().findUserById(id);
        if (current == null) throw new ApiException(404, "Customer not found");
        String email = str(body, "email");
        // Changing the sign-in email allows taking over the account, so only owners may do it.
        if (!email.isEmpty() && !email.equalsIgnoreCase(current.email())) AdminAccess.requireOwner(actor);
        Boolean verified = body.get("emailVerified") instanceof Boolean b ? b : null;
        GuestProfile guest = app.accounts().adminUpdateGuest(id, str(body, "name"), email,
            body.containsKey("phone") ? str(body, "phone") : null, verified);
        if (!current.email().equalsIgnoreCase(guest.email())) app.keepBookingsLinked(id, current.email());
        app.recordAudit(actor, "customer.update", "customer", id, guest.email());
        return guest;
    }

    @PostMapping("/admin/workspace/customers/{id}/{action}")
    public Map<String, Boolean> customerAction(@RequestHeader(value = AUTH, required = false) String auth,
                                               @PathVariable String id, @PathVariable String action) {
        AdminContext actor = editor(auth, "customers");
        GuestUserRecord user = app.accounts().findUserById(id);
        if (user == null) throw new ApiException(404, "Customer not found");
        switch (action) {
            case "sign-out" -> app.accounts().adminSignOutGuest(id);
            case "reset-password" -> {
                if (!Boolean.TRUE.equals(app.notifyChannels().get("email"))) throw new ApiException(503, "Email is not configured");
                app.accounts().requestPasswordReset(user.email());
            }
            default -> throw new ApiException(404, "Unknown action");
        }
        app.recordAudit(actor, "customer." + action, "customer", id, user.email());
        return Map.of("ok", true);
    }

    @PatchMapping("/admin/workspace/bookings/{id}")
    public BookingInquiry editBooking(@RequestHeader(value = AUTH, required = false) String auth, @PathVariable String id,
                                      @RequestBody Map<String, Object> body) {
        return app.editBooking(editor(auth, "bookings"), id, body);
    }

    @PostMapping("/admin/workspace/bookings/{id}/refund-request")
    public Map<String, Object> refundRequest(@RequestHeader(value = AUTH, required = false) String auth, @PathVariable String id,
                                             @RequestBody Map<String, Object> body) {
        AdminContext actor = editor(auth, "bookings");
        AdminContext asFinance = new AdminContext(actor.adminId(), "owner", actor.email());
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("bookingId", id);
        row.put("amount", body.get("amount"));
        row.put("reason", str(body, "reason"));
        row.put("status", "pending");
        return service.save(asFinance, "refunds", null, row, false);
    }

    @GetMapping("/admin/workspace/bookings/{id}/preview")
    public Map<String, Object> preview(@RequestHeader(value = AUTH, required = false) String auth, @PathVariable String id,
                                       @RequestParam String template) {
        access.requireView(app.requireAdmin(auth), "bookings");
        return service.preview(id, template, "");
    }

    @PostMapping("/admin/workspace/messages")
    public Map<String, Object> message(@RequestHeader(value = AUTH, required = false) String auth, @RequestBody Map<String, Object> body) {
        String module = !str(body, "ticketId").isEmpty() ? "support" : !str(body, "bookingId").isEmpty() ? "bookings" : "customers";
        AdminContext actor = editor(auth, module);
        limiter.check("admin-message:" + actor.adminId(), 200, 60 * 60_000L);
        return service.send(actor, body);
    }

    @PostMapping("/admin/workspace/schedules/{id}/notify")
    public List<Map<String, Object>> notifySchedule(@RequestHeader(value = AUTH, required = false) String auth, @PathVariable String id,
                                                    @RequestBody Map<String, Object> body) {
        AdminContext actor = editor(auth, "schedules");
        limiter.check("admin-notify:" + actor.adminId(), 30, 60 * 60_000L);
        return service.notifySchedule(actor, id, str(body, "note"));
    }

    @PostMapping("/admin/workspace/coupon-check")
    public Map<String, Object> couponCheck(@RequestHeader(value = AUTH, required = false) String auth, @RequestBody Map<String, Object> body) {
        AdminContext actor = app.requireAdmin(auth);
        if (!access.canView(actor, "bookings")) access.requireView(actor, "promotions");
        PromoCode promo = app.accounts().usablePromo(str(body, "code"));
        if (promo.usedCount() >= promo.maxRedemptions()) throw new ApiException(400, "Promo code is fully redeemed");
        String email = str(body, "email").toLowerCase(java.util.Locale.ROOT);
        GuestUserRecord user = email.isEmpty() ? null : app.accounts().findUserByEmail(email);
        if (user != null) app.accounts().checkPromoEligible(promo, user.id());
        else if (!"all".equals(str(store.get("promos", promo.id()), "eligibility", "all"))) {
            throw new ApiException(400, "Enter the email of an eligible customer");
        }
        String selection = str(body, "selection");
        int guests = (int) AdminStore.num(body, "guests", 1);
        double custom = AdminStore.num(body, "amount", 0);
        boolean useCustom = custom > 0 && custom <= 10_000_000 && access.canEdit(actor, "bookings");
        int amount = useCustom ? (int) Math.max(1, Math.round(custom))
            : app.estimateUsd(selection, str(body, "checkIn"), str(body, "checkOut"), guests);
        int discount = app.promoDiscountFor(promo, user == null ? null : user.id(), selection.isEmpty() ? null : selection, amount);
        Number shown = useCustom && custom != amount ? (Number) custom : (Number) amount;
        return Map.of("code", promo.code(), "amount", shown, "discount", discount);
    }

    @PostMapping("/admin/workspace/automation/run")
    public Map<String, Object> runAutomation(@RequestHeader(value = AUTH, required = false) String auth) {
        owner(auth);
        return service.runAutomation();
    }

    @PostMapping("/admin/workspace/report-schedules/{id}/run")
    public Map<String, Object> runReport(@RequestHeader(value = AUTH, required = false) String auth, @PathVariable String id) {
        editor(auth, "reports");
        Map<String, Object> schedule = store.find("reportSchedules", id);
        if (schedule == null) throw new ApiException(404, "Schedule not found");
        service.runReport(schedule);
        return store.get("reportSchedules", id);
    }

    @PatchMapping("/admin/workspace/admins/{id}")
    public AdminUserPublic updateAdmin(@RequestHeader(value = AUTH, required = false) String auth, @PathVariable String id,
                                       @RequestBody Map<String, Object> body) {
        AdminContext actor = owner(auth);
        String password = body.get("password") instanceof String s ? s : null;
        AdminUserPublic updated = app.accounts().adminUpdateAdmin(actor, id, str(body, "role"), password);
        app.recordAudit(actor, "admin.update", "admin", id, updated.email() + " " + updated.role());
        return updated;
    }

    @DeleteMapping("/admin/workspace/admins/{id}")
    public Map<String, Boolean> deleteAdmin(@RequestHeader(value = AUTH, required = false) String auth, @PathVariable String id) {
        AdminContext actor = owner(auth);
        app.accounts().adminDeleteAdmin(actor, id);
        app.recordAudit(actor, "admin.delete", "admin", id);
        return Map.of("ok", true);
    }

    @GetMapping("/admin/workspace/backup")
    public Map<String, Object> backup(@RequestHeader(value = AUTH, required = false) String auth) {
        return service.backup(owner(auth));
    }

    @PostMapping("/admin/workspace/restore")
    public Map<String, Object> restore(@RequestHeader(value = AUTH, required = false) String auth, @RequestBody Map<String, Object> body) {
        return Map.of("restored", service.restore(owner(auth), body));
    }

    // ------------------------------------------------------------ public

    @GetMapping("/media/{id}")
    public ResponseEntity<org.springframework.core.io.Resource> media(@PathVariable String id) {
        DatabaseStore.AdminFileRow file = store.findFile(id);
        if (file == null || !file.isPublic()) throw new ApiException(404, "Not found");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.contentType()))
            .cacheControl(CacheControl.maxAge(30, TimeUnit.DAYS).cachePublic().immutable())
            .body(new org.springframework.core.io.ByteArrayResource(file.content()));
    }

    @GetMapping("/site-config")
    public Map<String, Object> siteConfig() {
        return service.siteConfig();
    }

    @GetMapping("/listing/{kind}/{slug}")
    public Map<String, Object> listing(@PathVariable String kind, @PathVariable String slug) {
        return service.listing(kind + ":" + slug);
    }

    @GetMapping("/me/inbox")
    public List<Map<String, Object>> inbox(@RequestHeader(value = AUTH, required = false) String auth, HttpServletRequest http) {
        return service.inbox(app.accounts().requireGuest(auth, SessionCookies.readGuest(http)).id());
    }
}

/** Applies module permissions to the existing admin endpoints. */
@Configuration
class AdminAccessConfig implements WebMvcConfigurer {
    private final AppService app;
    private final AdminAccess access;

    AdminAccessConfig(AppService app, AdminAccess access) {
        this.app = app;
        this.access = access;
    }

    /** Endpoints used from more than one module. */
    private boolean shared(AdminContext actor, String path, boolean edit) {
        String other = path.contains("/mmqr") || path.endsWith("/credit") || path.startsWith("/api/admin/stripe") ? "bookings"
            : path.startsWith("/api/admin/calendar-blocks") ? "rooms" : null;
        return other != null && (edit ? access.canEdit(actor, other) : access.canView(actor, other));
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                Object pattern = request.getAttribute(org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                String path = pattern == null ? request.getRequestURI() : pattern.toString();
                String module = AdminAccess.moduleForPath(path);
                if (module == null || "OPTIONS".equals(request.getMethod())) return true;
                AdminContext actor = app.requireAdmin(request.getHeader("Authorization"));
                if ("owner".equals(actor.role())) return true;
                boolean read = "GET".equals(request.getMethod());
                if (!read) {
                    if (!shared(actor, path, true)) {
                        access.requireEdit(actor, module);
                    }
                } else if (List.of("finance", "customers", "support", "plans", "reports", "promotions", "settings").contains(module)
                    && !shared(actor, path, false)) {
                    access.requireView(actor, module);
                }
                return true;
            }
        }).addPathPatterns("/api/admin/**");
    }
}
