package dev.tintwym.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@TestPropertySource(properties = {
    "DATABASE_URL=",
    "DATABASE_URL_UNPOOLED=",
    "TRUST_PROXY=true"
})
class AdminWorkspaceFixesIntegrationTest {
    private static final String TOUR = "ba-na-hills-day";
    private static final String PACKAGE = "package:halong-lagoon-escape";

    @Autowired WebApplicationContext context;
    @Autowired RateLimiter rateLimiter;
    @Autowired AppService app;
    @Autowired AccountService accounts;
    @Autowired MemberService members;
    @Autowired AdminWorkspaceService workspace;
    @Autowired AdminStore store;
    @Autowired StripeIntentService intents;
    @Autowired GeminiFaqAssistant faq;

    MockMvc mockMvc;
    String auth;
    AdminContext owner;

    @BeforeEach
    void setUp() {
        System.setProperty("ADMIN_PASSWORD", "p3-smoke-admin");
        rateLimiter.clear();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        auth = "Bearer " + app.login(null, "p3-smoke-admin").token();
        owner = app.requireAdmin(auth);
    }

    @Test
    void bootstrapAdminCannotBeChangedWhileEnvPasswordIsSet() {
        AdminContext other = new AdminContext("adm_other", "owner", "other@example.com");
        String id = owner.adminId();
        assertTrue(assertThrows(ApiException.class, () -> accounts.adminUpdateAdmin(other, id, "owner", "New-pass-123!"))
            .getMessage().contains("ADMIN_PASSWORD"));
        assertThrows(ApiException.class, () -> accounts.adminUpdateAdmin(other, id, "viewer", ""));
        assertThrows(ApiException.class, () -> accounts.adminDeleteAdmin(other, id));
        assertEquals("owner", accounts.adminUpdateAdmin(other, id, "owner", "").role());
    }

    @Test
    void workspaceRefundsAndCreditsShareOneBalance() {
        String userId = guest("fix-refund@example.com");
        BookingInquiry booking = paidBooking("fix-refund@example.com");
        assertFalse(AdminStore.str(store.get("bookings", booking.id()), "depositPaidAt").isEmpty());

        members.cancelBookingForUser(userId, booking.id());
        List<Map<String, Object>> requests = AdminLedger.refunds(store, booking.id());
        assertEquals(1, requests.size());
        String requestId = AdminStore.str(requests.get(0), "id");
        assertEquals(50, AdminStore.num(requests.get(0), "amount", 0));

        members.issueCredit(owner, booking.id(), new AdminCreditRequest(20, "refund", null));
        assertEquals(30, AdminStore.num(store.get("refunds", requestId), "amount", 0));
        assertEquals(1, workspace.inbox(userId).size());

        workspace.save(owner, "refunds", requestId, Map.of("status", "completed"), true);
        BookingInquiry after = app.bookingById(booking.id());
        assertEquals("refunded", after.refundStatus());
        assertEquals(50, after.refundAmountUsd());
        assertThrows(ApiException.class, () -> members.issueCredit(owner, booking.id(), new AdminCreditRequest(5, "refund", null)));

        BookingInquiry second = paidBooking("fix-refund@example.com");
        members.cancelBookingForUser(userId, second.id());
        String secondRequest = AdminStore.str(AdminLedger.refunds(store, second.id()).get(0), "id");
        workspace.save(owner, "refunds", secondRequest, Map.of("status", "rejected"), true);
        assertEquals("none", app.bookingById(second.id()).refundStatus());

        BookingInquiry third = paidBooking("fix-refund@example.com");
        members.cancelBookingForUser(userId, third.id());
        members.issueCredit(owner, third.id(), new AdminCreditRequest(50, "refund", null));
        Map<String, Object> settled = AdminLedger.refunds(store, third.id()).get(0);
        assertEquals("rejected", settled.get("status"));
        assertEquals("Settled through Credits", settled.get("adminNote"));
        assertEquals("refunded", app.bookingById(third.id()).refundStatus());
    }

    @Test
    void ledgerPaymentBlocksSecondDeposit() {
        String userId = guest("fix-ledger@example.com");
        BookingInquiry booking = adminBooking("fix-ledger@example.com", "tour:" + TOUR, "2029-03-01", "2029-03-02", 1);
        app.updateBookingStatus(owner, booking.id(), "confirmed", null, null, null, true, null, null, null);
        String token = app.ensureBookingGuestShare(booking.id()).token();
        workspace.save(owner, "payments", null, Map.of("bookingId", booking.id(), "amount", 50, "status", "paid"), false);

        assertEquals("paid", app.publicGuestQuote(token).depositStatus());
        assertFalse(app.publicGuestQuote(token).canPayDeposit());
        assertEquals("paid", app.guestBookingsForUser(userId).get(0).inquiry().depositStatus());
        assertEquals("requested", app.bookingById(booking.id()).depositStatus());
        assertEquals(409, assertThrows(ApiException.class, () -> intents.startCheckout(token, null, null, "fix")).status());
        assertThrows(ApiException.class, () -> members.cancelBookingForUser(userId, booking.id()));
    }

    @Test
    void changingCustomerEmailKeepsGuestBookings() throws Exception {
        BookingInquiry booking = adminBooking("fix-before@example.com", "tour:" + TOUR, "2029-05-01", "2029-05-02", 1);
        assertNull(booking.userId());
        String userId = guest("fix-before@example.com");
        mockMvc.perform(patch("/api/admin/workspace/customers/" + userId).header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"fix-after@example.com\"}"))
            .andExpect(status().isOk());
        assertEquals(userId, app.bookingById(booking.id()).userId());
        assertEquals(1, app.bookingsForUser(userId).size());
    }

    @Test
    void couponsCountOnceAndEmailEditsRelink() throws Exception {
        PromoCode promo = accounts.createPromoCode(new PromoCodeCreateRequest("FIXTEST10", 10, 1, true, null, null));
        store.patch("promos", promo.id(), Map.of("type", "percent", "percent", 10));
        mockMvc.perform(post("/api/admin/workspace/coupon-check").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"FIXTEST10\",\"selection\":\"tour:" + TOUR + "\",\"amount\":400}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.amount").value(400))
            .andExpect(jsonPath("$.discount").value(40));

        BookingInquiry booking = adminBooking("walkin@example.com", "tour:" + TOUR, "2029-04-01", "2029-04-02", 1);
        app.editBooking(owner, booking.id(), Map.of("discountUsd", 40, "couponCode", "fixtest10"));
        workspace.save(owner, "bookings", booking.id(), Map.of("coupon", "FIXTEST10"), false);
        app.editBooking(owner, booking.id(), Map.of("couponCode", "FIXTEST10"));
        assertEquals(1, accounts.usablePromo("FIXTEST10").usedCount());
        BookingInquiry other = adminBooking("walkin2@example.com", "tour:" + TOUR, "2029-04-01", "2029-04-02", 1);
        assertThrows(ApiException.class, () -> app.editBooking(owner, other.id(), Map.of("couponCode", "FIXTEST10")));

        String userId = guest("fix-relink@example.com");
        assertEquals(userId, app.editBooking(owner, booking.id(), Map.of("email", "fix-relink@example.com")).userId());
        assertNull(app.editBooking(owner, booking.id(), Map.of("email", "nobody@example.com")).userId());
    }

    @Test
    void schedulesCloseAndMoveBookings() {
        String dep = app.createTourDeparture(owner, departure("2029-05-01", 4)).id();
        BookingInquiry booking = publicBooking("tour:" + TOUR, "2029-05-01", "2029-05-03", 2);
        assertThrows(ApiException.class, () -> adminBooking("cap@example.com", "tour:" + TOUR, "2029-05-01", "2029-05-02", 3));

        workspace.save(owner, "schedules", dep, Map.of("status", "full"), true);
        assertEquals(0, app.publicTourDepartures(TOUR).stream().filter(d -> d.id().equals(dep)).findFirst().orElseThrow().seatsLeft());
        assertEquals(409, assertThrows(ApiException.class, () -> publicBooking("tour:" + TOUR, "2029-05-01", "2029-05-02", 1)).status());
        app.updateBookingStatus(owner, booking.id(), "confirmed", null, null, null, null, null, null, null);

        app.updateTourDeparture(owner, dep, departure("2029-05-05", 4));
        workspace.save(owner, "schedules", dep, Map.of("service", "tour:" + TOUR, "departureDate", "2029-05-05"), true);
        assertEquals("2029-05-05", app.bookingById(booking.id()).checkIn());
        assertEquals("2029-05-07", app.bookingById(booking.id()).checkOut());

        String combo = AdminStore.str(workspace.save(owner, "schedules", null,
            Map.of("service", PACKAGE, "departureDate", "2029-06-01", "capacity", 3, "status", "auto"), false), "id");
        BookingInquiry comboBooking = publicBooking(PACKAGE, "2029-06-01", "2029-06-05", 2);
        assertThrows(ApiException.class, () -> publicBooking(PACKAGE, "2029-06-01", "2029-06-05", 2));
        workspace.save(owner, "schedules", combo, Map.of("departureDate", "2029-06-03"), true);
        assertEquals("2029-06-03", app.bookingById(comboBooking.id()).checkIn());
        workspace.save(owner, "schedules", combo, Map.of("status", "cancelled"), true);
        assertThrows(ApiException.class, () -> publicBooking(PACKAGE, "2029-06-03", "2029-06-07", 1));
    }

    @Test
    void restoreKeepsNewerExtensionsAndGroupPriceApplies() throws Exception {
        Map<String, Object> backup = workspace.backup(owner);
        store.patch("trips", "tour:" + TOUR, Map.of("groupPrice", 20.5, "groupSize", 4));
        store.patch("providers", "fix_provider", Map.of("name", "Temp"));
        workspace.restore(owner, backup);
        assertTrue(store.get("providers", "fix_provider").isEmpty());
        assertEquals(103, app.estimateUsd("tour:" + TOUR, "2029-01-01", "2029-01-02", 5));
        assertEquals(app.getTour(TOUR).priceFromUsd() * 3, app.estimateUsd("tour:" + TOUR, "2029-01-01", "2029-01-02", 3));
        store.delete("trips", "tour:" + TOUR);

        store.saveFile(new DatabaseStore.AdminFileRow("f_range", "a.mp4", "video/mp4", true, "packages", "0123456789".getBytes()));
        mockMvc.perform(get("/api/media/f_range").header("Range", "bytes=2-5"))
            .andExpect(status().isPartialContent())
            .andExpect(content().string("2345"));
        mockMvc.perform(get("/api/media/f_range")).andExpect(status().isOk()).andExpect(content().string("0123456789"));

        Assumptions.assumeTrue(Env.get("GEMINI_API_KEY").isBlank());
        store.patch("faqs", "fix_faq", Map.of("question", "Is parking included at homestays?", "answer", "Parking is free."));
        assertEquals("Parking is free.", faq.answer(new FaqRequest("Do you have parking?", "en", null)).answer());
        store.delete("faqs", "fix_faq");
    }

    @Test
    void catalogKeepsSeedsAndRespectsEdits() {
        List<Tour> tours = CatalogData.tours();
        List<Homestay> stays = CatalogData.homestays();
        List<TravelPackage> packages = CatalogData.packages();
        assertEquals(CatalogVi.applyTours(tours), CatalogVi.mergeTours(tours, tours));
        assertEquals(CatalogVi.applyHomestays(stays), CatalogVi.mergeHomestays(stays, stays));
        assertEquals(CatalogVi.applyPackages(packages), CatalogVi.mergePackages(packages, packages));

        Tour t = tours.get(0);
        Tour edited = new Tour(t.slug(), new LocalizedString("Renamed", "Renamed"),
            new LocalizedString(t.region().en(), t.region().my()), t.summary(), t.days(), t.priceFromUsd(),
            t.image(), t.imageAlt(), t.inclusions(), t.itinerary(), "custom-hub", new LocalizedString("Any time", "Any time"));
        Tour merged = CatalogVi.mergeTours(List.of(edited), tours).get(0);
        assertNull(merged.title().vi());
        assertEquals(t.region().vi(), merged.region().vi());
        assertEquals("custom-hub", merged.baseCity());
        assertEquals("Any time", merged.seasonNote().en());
    }

    private String guest(String email) {
        return accounts.adminCreateGuest("Fix Guest", email, null).id();
    }

    private BookingInquiry adminBooking(String email, String selection, String in, String out, int guests) {
        return app.createAdminBooking(owner, new AdminCreateBookingRequest(
            "Fix Guest", email, null, selection.split(":")[0], selection, in, out, guests, null, null, null, null));
    }

    private BookingInquiry paidBooking(String email) {
        BookingInquiry booking = adminBooking(email, "tour:" + TOUR, "2029-02-01", "2029-02-02", 1);
        BookingInquiry paid = booking.withDepositRequested(true).withStripePayment(null, null, 50, "paid");
        app.saveBookingUpdate(paid);
        return paid;
    }

    private BookingInquiry publicBooking(String selection, String in, String out, int guests) {
        rateLimiter.clear();
        return app.createBooking(new BookingRequest("Fix Guest", "public@example.com", null, selection.split(":")[0],
            selection, in, out, guests, null, null, null, null, null, null), "fix", null, null);
    }

    private static TourDepartureRequest departure(String date, int capacity) {
        return new TourDepartureRequest(TOUR, date, capacity, null, null, null, null);
    }
}
