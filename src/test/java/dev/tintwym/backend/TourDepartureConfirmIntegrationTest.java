package dev.tintwym.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
    "DATABASE_URL_UNPOOLED=",
    "TRUST_PROXY=true"
})
class TourDepartureConfirmIntegrationTest {

    @Autowired
    WebApplicationContext context;

    MockMvc mockMvc;

    static final String DEPARTURE_DATE = "2027-11-11";

    String departureId;

    @Autowired
    RateLimiter rateLimiter;

    @BeforeEach
    void setUp() throws Exception {
        System.setProperty("ADMIN_PASSWORD", "p3-smoke-admin");
        System.setProperty("TRUST_PROXY", "true");
        rateLimiter.clear();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        String adminToken = adminLogin();
        MvcResult created = mockMvc.perform(
                post("/api/admin/tour-departures")
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "tourSlug": "ba-na-hills-day",
                          "departureDate": "%s",
                          "capacity": 10,
                          "notes": "integration cap"
                        }
                        """.formatted(DEPARTURE_DATE)))
            .andExpect(status().isOk())
            .andReturn();
        departureId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
    }

    @Test
    void confirmingTourBooking_failsWhenCapacityShrinksBelowSeatCount() throws Exception {
        String adminToken = adminLogin();
        String first = createTourInquiry("seats-a@example.com", 5, "10.0.0.1");
        createTourInquiry("seats-b@example.com", 5, "10.0.0.2");

        mockMvc.perform(
                patch("/api/admin/tour-departures/{id}", departureId)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "tourSlug": "ba-na-hills-day",
                          "departureDate": "%s",
                          "capacity": 8,
                          "notes": "tight cap"
                        }
                        """.formatted(DEPARTURE_DATE)))
            .andExpect(status().isOk());

        mockMvc.perform(
                patch("/api/admin/bookings/{id}", first)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"confirmed\"}"))
            .andExpect(status().isConflict());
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

    private String createTourInquiry(String email, int guests, String clientIp) throws Exception {
        MvcResult result = mockMvc.perform(
                post("/api/bookings")
                    .header("X-Forwarded-For", clientIp)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "name": "Tour Guest",
                          "email": "%s",
                          "interest": "tour",
                          "selection": "tour:ba-na-hills-day",
                          "checkIn": "%s",
                          "checkOut": "2027-11-12",
                          "guests": %d
                        }
                        """.formatted(email, DEPARTURE_DATE, guests)))
            .andExpect(status().isOk())
            .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.inquiry.id");
    }
}