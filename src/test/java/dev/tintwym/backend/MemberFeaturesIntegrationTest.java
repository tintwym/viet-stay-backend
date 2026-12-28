package dev.tintwym.backend;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@TestPropertySource(properties = {
    "DATABASE_URL=",
    "DATABASE_URL_UNPOOLED="
})
class MemberFeaturesIntegrationTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    RateLimiter rateLimiter;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        System.setProperty("ADMIN_PASSWORD", "p3-smoke-admin");
        rateLimiter.clear();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void loyaltyMessagesCancelAndCredits() throws Exception {
        MvcResult registered = register("member-a@example.com");
        String guestToken = JsonPath.read(registered.getResponse().getContentAsString(), "$.token");
        String guestId = JsonPath.read(registered.getResponse().getContentAsString(), "$.user.id");
        String adminToken = adminLogin();

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + guestToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.loyaltyTier").value("bronze"))
            .andExpect(jsonPath("$.lifetimePoints").value(0))
            .andExpect(jsonPath("$.pointsToNextTier").value(200));

        String bookingId = createHomestayInquiry(guestToken, "member-a@example.com", "2028-02-01", "2028-02-05");
        adminPatch(adminToken, bookingId, "{\"status\":\"confirmed\"}");

        mockMvc.perform(get("/api/me/loyalty").header("Authorization", "Bearer " + guestToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.tier").value("bronze"))
            .andExpect(jsonPath("$.lifetimePoints").value(100))
            .andExpect(jsonPath("$.pointsToNextTier").value(100))
            .andExpect(jsonPath("$.memberDiscountPercent").value(0))
            .andExpect(jsonPath("$.nextTier").value("silver"))
            .andExpect(jsonPath("$.nextTierAt").value(200));

        mockMvc.perform(
                post("/api/admin/guests/{id}/points", guestId)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"delta\":150,\"reason\":\"Welcome bonus\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.loyaltyTier").value("silver"))
            .andExpect(jsonPath("$.lifetimePoints").value(250));

        mockMvc.perform(get("/api/me/loyalty").header("Authorization", "Bearer " + guestToken))
            .andExpect(jsonPath("$.tier").value("silver"))
            .andExpect(jsonPath("$.memberDiscountPercent").value(5))
            .andExpect(jsonPath("$.nextTier").value("gold"))
            .andExpect(jsonPath("$.pointsToNextTier").value(250));

        mockMvc.perform(
                post("/api/me/bookings/{id}/messages", bookingId)
                    .header("Authorization", "Bearer " + guestToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"body\":\"Can we check in early?\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sender").value("guest"));
        mockMvc.perform(
                post("/api/admin/bookings/{id}/messages", bookingId)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"body\":\"Yes, from 11am.\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sender").value("admin"))
            .andExpect(jsonPath("$.adminEmail").value("admin@anviet.local"));
        mockMvc.perform(get("/api/me/bookings/{id}/messages", bookingId).header("Authorization", "Bearer " + guestToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].sender").value("guest"))
            .andExpect(jsonPath("$[1].sender").value("admin"));
        mockMvc.perform(
                post("/api/me/bookings/{id}/messages", bookingId)
                    .header("Authorization", "Bearer " + guestToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"body\":\"   \"}"))
            .andExpect(status().isBadRequest());

        String otherToken = JsonPath.read(register("member-b@example.com").getResponse().getContentAsString(), "$.token");
        mockMvc.perform(get("/api/me/bookings/{id}/messages", bookingId).header("Authorization", "Bearer " + otherToken))
            .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/me/bookings/{id}/cancel", bookingId).header("Authorization", "Bearer " + guestToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("canceled"))
            .andExpect(jsonPath("$.refundStatus").isEmpty());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + guestToken))
            .andExpect(jsonPath("$.pointsBalance").value(150))
            .andExpect(jsonPath("$.lifetimePoints").value(250));

        mockMvc.perform(
                post("/api/admin/bookings/{id}/credit", bookingId)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"amountUsd\":25,\"kind\":\"credit\",\"note\":\"Sorry for the trouble\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("issued"))
            .andExpect(jsonPath("$.userId").value(guestId));
        String refundJson = mockMvc.perform(
                post("/api/admin/bookings/{id}/credit", bookingId)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"amountUsd\":10,\"kind\":\"refund\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("issued"))
            .andExpect(jsonPath("$.opsNote").value("No paid card deposit — manual refund recorded"))
            .andReturn().getResponse().getContentAsString();
        String refundId = JsonPath.read(refundJson, "$.id");
        mockMvc.perform(
                post("/api/admin/bookings/{id}/credit", bookingId)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"amountUsd\":10,\"kind\":\"bogus\"}"))
            .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/me/bookings").header("Authorization", "Bearer " + guestToken))
            .andExpect(jsonPath("$[?(@.id == '" + bookingId + "')].refundStatus", hasItem("refunded")))
            .andExpect(jsonPath("$[?(@.id == '" + bookingId + "')].refundAmountUsd", hasItem(35)));

        mockMvc.perform(
                patch("/api/admin/credits/{id}", refundId)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"void\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("void"));
        mockMvc.perform(get("/api/me/bookings").header("Authorization", "Bearer " + guestToken))
            .andExpect(jsonPath("$[?(@.id == '" + bookingId + "')].refundStatus", hasItem("credited")))
            .andExpect(jsonPath("$[?(@.id == '" + bookingId + "')].refundAmountUsd", hasItem(25)));

        mockMvc.perform(get("/api/me/credits").header("Authorization", "Bearer " + guestToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[*].opsNote", not(hasItem("No paid card deposit — manual refund recorded"))));
        mockMvc.perform(get("/api/admin/credits").header("Authorization", "Bearer " + adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].bookingId", hasItem(bookingId)));
        mockMvc.perform(get("/api/admin/bookings/{id}/messages", bookingId).header("Authorization", "Bearer " + adminToken))
            .andExpect(jsonPath("$[*].sender", hasItem("system")));
    }

    @Test
    void preferencesBrowseRecommendationsAndBilling() throws Exception {
        String guestToken = JsonPath.read(register("member-c@example.com").getResponse().getContentAsString(), "$.token");

        mockMvc.perform(get("/api/me/preferences").header("Authorization", "Bearer " + guestToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.currency").value("USD"));
        mockMvc.perform(
                put("/api/me/preferences")
                    .header("Authorization", "Bearer " + guestToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"dietary":["vegetarian"," vegetarian ","halal"],"accessibility":[],"defaultGuests":2,
                         "preferredStayType":"Homestay","currency":"vnd","unknownField":true}
                        """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.currency").value("VND"))
            .andExpect(jsonPath("$.dietary.length()").value(2))
            .andExpect(jsonPath("$.preferredStayType").value("homestay"));
        mockMvc.perform(
                put("/api/me/preferences")
                    .header("Authorization", "Bearer " + guestToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"currency\":\"EUR\"}"))
            .andExpect(status().isBadRequest());
        String tooMany = String.join(",", java.util.stream.IntStream.range(0, 21).mapToObj(i -> "\"i" + i + "\"").toList());
        mockMvc.perform(
                put("/api/me/preferences")
                    .header("Authorization", "Bearer " + guestToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"dietary\":[" + tooMany + "]}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(
                put("/api/me/preferences")
                    .header("Authorization", "Bearer " + guestToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"accessibility\":[\"" + "x".repeat(41) + "\"]}"))
            .andExpect(status().isBadRequest());

        String first = browse(guestToken, "homestay", "my-khe-beach-loft");
        String second = browse(guestToken, "homestay", "my-khe-beach-loft");
        org.junit.jupiter.api.Assertions.assertEquals(
            (String) JsonPath.read(first, "$.id"),
            (String) JsonPath.read(second, "$.id")
        );
        mockMvc.perform(
                post("/api/me/browse")
                    .header("Authorization", "Bearer " + guestToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"kind\":\"homestay\",\"slug\":\"does-not-exist\"}"))
            .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/me/browse").header("Authorization", "Bearer " + guestToken))
            .andExpect(jsonPath("$.length()").value(1));

        MvcResult recs = mockMvc.perform(get("/api/me/recommendations").header("Authorization", "Bearer " + guestToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()", lessThanOrEqualTo(12)))
            .andReturn();
        List<String> slugs = JsonPath.read(recs.getResponse().getContentAsString(), "$.items[*].slug");
        org.junit.jupiter.api.Assertions.assertFalse(slugs.isEmpty());
        org.junit.jupiter.api.Assertions.assertFalse(slugs.contains("my-khe-beach-loft"));

        mockMvc.perform(get("/api/me/billing/methods").header("Authorization", "Bearer " + guestToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/me/recommendations")).andExpect(status().isUnauthorized());

        String stripeKey = System.getenv("STRIPE_SECRET_KEY");
        Assumptions.assumeTrue(stripeKey == null || stripeKey.isBlank());
        mockMvc.perform(post("/api/me/billing/setup-intent").header("Authorization", "Bearer " + guestToken))
            .andExpect(status().isServiceUnavailable());
    }

    private String browse(String token, String kind, String slug) throws Exception {
        return mockMvc.perform(
                post("/api/me/browse")
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"kind\":\"%s\",\"slug\":\"%s\"}".formatted(kind, slug)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    }

    private void adminPatch(String adminToken, String bookingId, String json) throws Exception {
        mockMvc.perform(
                patch("/api/admin/bookings/{id}", bookingId)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json))
            .andExpect(status().isOk());
    }

    private String adminLogin() throws Exception {
        MvcResult result = mockMvc.perform(
                post("/api/admin/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"password\":\"p3-smoke-admin\"}"))
            .andExpect(status().isOk())
            .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.token");
    }

    private MvcResult register(String email) throws Exception {
        return mockMvc.perform(
                post("/api/auth/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"name": "Member Guest", "email": "%s", "password": "Secret-pass-12!"}
                        """.formatted(email)))
            .andExpect(status().isOk())
            .andReturn();
    }

    private String createHomestayInquiry(String guestToken, String email, String checkIn, String checkOut)
        throws Exception {
        MvcResult result = mockMvc.perform(
                post("/api/bookings")
                    .header("Authorization", "Bearer " + guestToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "name": "Member Guest",
                          "email": "%s",
                          "interest": "homestay",
                          "selection": "homestay:my-khe-beach-loft",
                          "checkIn": "%s",
                          "checkOut": "%s",
                          "guests": 2
                        }
                        """.formatted(email, checkIn, checkOut)))
            .andExpect(status().isOk())
            .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.inquiry.id");
    }
}
