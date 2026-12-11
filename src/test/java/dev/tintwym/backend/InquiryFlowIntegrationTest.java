package dev.tintwym.backend;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
class InquiryFlowIntegrationTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    RateLimiter rateLimiter;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        System.setProperty("ADMIN_PASSWORD", "p3-smoke-admin");
        System.setProperty("TRUST_PROXY", "true");
        rateLimiter.clear();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void createInquiry_adminConfirm_reflectedInAvailability() throws Exception {
        String adminToken = adminLogin();
        String bookingId = createHomestayInquiry("2027-04-10", "2027-04-14");

        mockMvc.perform(
                patch("/api/admin/bookings/{id}", bookingId)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"confirmed\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("confirmed"));

        mockMvc.perform(get("/api/homestays/my-khe-beach-loft/availability"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.booked[*].start", hasItem("2027-04-10")))
            .andExpect(jsonPath("$.booked[*].end", hasItem("2027-04-14")));
    }

    @Test
    void confirmedOverlap_blocksSecondConfirmAndNewBooking() throws Exception {
        String adminToken = adminLogin();
        String first = createHomestayInquiry("2027-05-01", "2027-05-05");
        String second = createHomestayInquiry("2027-05-03", "2027-05-07");

        mockMvc.perform(
                patch("/api/admin/bookings/{id}", first)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"confirmed\"}"))
            .andExpect(status().isOk());

        mockMvc.perform(
                patch("/api/admin/bookings/{id}", second)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"confirmed\"}"))
            .andExpect(status().isConflict());

        mockMvc.perform(
                post("/api/bookings")
                    .header("X-Forwarded-For", "10.0.0.99")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "name": "Overlap Guest",
                          "email": "overlap@example.com",
                          "interest": "homestay",
                          "selection": "homestay:my-khe-beach-loft",
                          "checkIn": "2027-05-02",
                          "checkOut": "2027-05-04",
                          "guests": 2
                        }
                        """))
            .andExpect(status().isConflict());
    }

  private String adminLogin() throws Exception {
        MvcResult result = mockMvc.perform(
                post("/api/admin/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"password\":\"p3-smoke-admin\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ok").value(true))
            .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.token");
    }

    private String createHomestayInquiry(String checkIn, String checkOut) throws Exception {
        MvcResult result = mockMvc.perform(
                post("/api/bookings")
                    .header("X-Forwarded-For", checkIn + "-" + checkOut)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "name": "P3 Smoke",
                          "email": "p3-smoke@example.com",
                          "interest": "homestay",
                          "selection": "homestay:my-khe-beach-loft",
                          "checkIn": "%s",
                          "checkOut": "%s",
                          "guests": 2
                        }
                        """.formatted(checkIn, checkOut)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ok").value(true))
            .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.inquiry.id");
    }
}