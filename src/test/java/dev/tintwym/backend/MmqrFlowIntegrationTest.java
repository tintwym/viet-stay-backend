package dev.tintwym.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@TestPropertySource(properties = {
    "DATABASE_URL=",
    "DATABASE_URL_UNPOOLED=",
    "TRUST_PROXY=true"
})
class MmqrFlowIntegrationTest {
    private static final String PNG = "data:image/png;base64,"
        + "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";

    @Autowired
    WebApplicationContext context;

    @Autowired
    RateLimiter rateLimiter;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        System.setProperty("ADMIN_PASSWORD", "p3-smoke-admin");
        System.setProperty("TRUST_PROXY", "true");
        System.setProperty("MANUAL_PAYMENTS_ENABLED", "true");
        rateLimiter.clear();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @AfterEach
    void tearDown() {
        System.clearProperty("MANUAL_PAYMENTS_ENABLED");
        System.clearProperty("DEPOSIT_INSTRUCTIONS_EN");
    }

    @Test
    void manualPaymentsAreOffByDefault() throws Exception {
        System.clearProperty("MANUAL_PAYMENTS_ENABLED");
        System.setProperty("DEPOSIT_INSTRUCTIONS_EN", "Bank transfer");
        String admin = "Bearer " + read(json(post("/api/admin/login"), "{\"password\":\"p3-smoke-admin\"}"), "$.token");
        mockMvc.perform(json(put("/api/admin/mmqr/settings").header("Authorization", admin), """
            {"enabled":true,"merchantName":"An Viet","qrImage":"%s","walletLabel":"KBZPay",
             "walletPhone":"09123456789","mmkPerUsd":4000}
            """.formatted(PNG))).andExpect(status().isOk());
        String bookingId = read(json(post("/api/bookings").header("X-Forwarded-For", "mmqr-off"), """
            {"name":"Card Guest","email":"card@example.com","interest":"homestay",
             "selection":"homestay:my-khe-beach-loft","checkIn":"2028-08-10","checkOut":"2028-08-12","guests":2}
            """), "$.inquiry.id");
        mockMvc.perform(json(patch("/api/admin/bookings/{id}", bookingId).header("Authorization", admin),
            "{\"status\":\"new\",\"depositRequested\":true}")).andExpect(status().isOk());
        String token = read(json(post("/api/admin/bookings/{id}/guest-share", bookingId).header("Authorization", admin), "{}"), "$.token");
        mockMvc.perform(get("/api/share/quote/{token}/mmqr", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.available").value(false));
        mockMvc.perform(get("/api/share/quote/{token}", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.depositInstructions.en").value(""));
    }

    @Test
    void guestSubmitsProofAndAdminMarksPaid() throws Exception {
        String admin = "Bearer " + read(json(post("/api/admin/login"), "{\"password\":\"p3-smoke-admin\"}"), "$.token");

        mockMvc.perform(get("/api/admin/mmqr/settings")).andExpect(status().isUnauthorized());

        mockMvc.perform(json(put("/api/admin/mmqr/settings").header("Authorization", admin), """
            {"enabled":true,"merchantName":"An Viet","qrImage":"%s","walletLabel":"KBZPay",
             "walletPhone":"09123456789","mmkPerUsd":4000}
            """.formatted(PNG))).andExpect(status().isOk());

        String bookingId = read(json(post("/api/bookings").header("X-Forwarded-For", "mmqr-1"), """
            {"name":"Mmqr Guest","email":"mmqr@example.com","interest":"homestay",
             "selection":"homestay:my-khe-beach-loft","checkIn":"2027-08-10","checkOut":"2027-08-12","guests":2}
            """), "$.inquiry.id");

        String token = read(json(patch("/api/admin/bookings/{id}", bookingId).header("Authorization", admin),
            "{\"status\":\"new\",\"depositRequested\":true}"), "$.guestShareToken");

        mockMvc.perform(get("/api/share/quote/{token}/mmqr", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.available").value(true))
            .andExpect(jsonPath("$.amountMmk").value(200000))
            .andExpect(jsonPath("$.status").value("awaiting"));

        mockMvc.perform(json(put("/api/admin/bookings/{id}/mmqr", bookingId).header("Authorization", admin),
            "{\"amountMmk\":210000}")).andExpect(jsonPath("$.payment.amountMmk").value(210000));

        mockMvc.perform(json(post("/api/share/quote/{token}/mmqr/proof", token),
            "{\"transactionId\":\"TX12345\",\"image\":\"data:image/png;base64,aGVsbG8gd29ybGQ=\"}"))
            .andExpect(status().isBadRequest());

        String proof = "{\"transactionId\":\"TX12345\",\"image\":\"" + PNG + "\"}";
        mockMvc.perform(json(post("/api/share/quote/{token}/mmqr/proof", token), proof))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("review"))
            .andExpect(jsonPath("$.proofImage").doesNotExist());

        mockMvc.perform(json(post("/api/admin/bookings/{id}/mmqr/review", bookingId).header("Authorization", admin),
            "{\"action\":\"reject\",\"reason\":\"Not received\"}"))
            .andExpect(jsonPath("$.payment.status").value("rejected"));

        mockMvc.perform(json(post("/api/share/quote/{token}/mmqr/proof", token), proof))
            .andExpect(jsonPath("$.status").value("review"));

        mockMvc.perform(json(post("/api/admin/bookings/{id}/mmqr/review", bookingId).header("Authorization", admin),
            "{\"action\":\"approve\"}"))
            .andExpect(jsonPath("$.payment.status").value("paid"))
            .andExpect(jsonPath("$.booking.depositStatus").value("paid"));

        mockMvc.perform(get("/api/share/quote/{token}/mmqr", token))
            .andExpect(jsonPath("$.status").value("paid"));

        mockMvc.perform(json(post("/api/share/quote/{token}/mmqr/proof", token), proof))
            .andExpect(status().isConflict());
    }

    @Test
    void reviewBlocksCheckoutAndClosedBookingsCannotPay() throws Exception {
        String admin = "Bearer " + read(json(post("/api/admin/login"), "{\"password\":\"p3-smoke-admin\"}"), "$.token");
        String settings = """
            {"enabled":%s,"merchantName":"An Viet","qrImage":"%s","walletLabel":"KBZPay",
             "walletPhone":"09123456789","mmkPerUsd":4000}
            """;
        mockMvc.perform(json(put("/api/admin/mmqr/settings").header("Authorization", admin),
            settings.formatted("true", PNG))).andExpect(status().isOk());
        String bookingId = read(json(post("/api/bookings").header("X-Forwarded-For", "mmqr-2"), """
            {"name":"Guard Guest","email":"guard@example.com","interest":"both",
             "checkIn":"2027-09-10","checkOut":"2027-09-12","guests":2}
            """), "$.inquiry.id");
        String token = read(json(patch("/api/admin/bookings/{id}", bookingId).header("Authorization", admin),
            "{\"status\":\"new\",\"depositRequested\":true}"), "$.guestShareToken");
        mockMvc.perform(json(post("/api/share/quote/{token}/mmqr/proof", token),
            "{\"transactionId\":\"TX99999\",\"image\":\"" + PNG + "\"}")).andExpect(status().isOk());

        mockMvc.perform(json(post("/api/share/quote/{token}/deposit-checkout", token), "{}"))
            .andExpect(status().isConflict());

        mockMvc.perform(json(put("/api/admin/mmqr/settings").header("Authorization", admin),
            settings.formatted("false", PNG))).andExpect(status().isOk());
        mockMvc.perform(get("/api/share/quote/{token}/mmqr", token))
            .andExpect(jsonPath("$.available").value(true))
            .andExpect(jsonPath("$.status").value("review"));

        mockMvc.perform(json(patch("/api/admin/bookings/{id}", bookingId).header("Authorization", admin),
            "{\"status\":\"closed\"}")).andExpect(status().isOk());
        mockMvc.perform(get("/api/share/quote/{token}", token))
            .andExpect(jsonPath("$.canPayDeposit").value(false));
    }

    @Test
    void guestRegisteredAfterInquiryCanOpenDepositLink() throws Exception {
        String admin = "Bearer " + read(json(post("/api/admin/login"), "{\"password\":\"p3-smoke-admin\"}"), "$.token");
        String bookingId = read(json(post("/api/bookings").header("X-Forwarded-For", "mmqr-3"), """
            {"name":"Late Guest","email":"late@example.com","interest":"both",
             "checkIn":"2027-10-10","checkOut":"2027-10-12","guests":2}
            """), "$.inquiry.id");
        mockMvc.perform(json(patch("/api/admin/bookings/{id}", bookingId).header("Authorization", admin),
            "{\"status\":\"new\",\"depositRequested\":true}")).andExpect(status().isOk());

        String register = "{\"name\":\"Guest\",\"email\":\"%s\",\"password\":\"Secret-pass-12!\"}";
        String other = "Bearer " + read(json(post("/api/auth/register"), register.formatted("other@example.com")), "$.token");
        String owner = "Bearer " + read(json(post("/api/auth/register"), register.formatted("late@example.com")), "$.token");

        mockMvc.perform(post("/api/me/bookings/{id}/deposit-link", bookingId).header("Authorization", other))
            .andExpect(status().isForbidden());
        String token = read(post("/api/me/bookings/{id}/deposit-link", bookingId).header("Authorization", owner), "$.token");
        mockMvc.perform(get("/api/share/quote/{token}/deposit-status", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("open"));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
        return builder.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String read(MockHttpServletRequestBuilder builder, String path) throws Exception {
        String body = mockMvc.perform(builder).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, path);
    }
}
