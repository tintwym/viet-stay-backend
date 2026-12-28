package dev.tintwym.backend;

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
    "DATABASE_URL_UNPOOLED="
})
class GuestBookingReviewIntegrationTest {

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
    void guestCanSubmitUnpublishedReviewAfterCheckout() throws Exception {
        String guestToken = registerGuest("review-guest@example.com");
        String adminToken = adminLogin();
        String bookingId = createHomestayInquiry(
            guestToken,
            "review-guest@example.com",
            "2024-01-05",
            "2024-01-08"
        );

        mockMvc.perform(
                patch("/api/admin/bookings/{id}", bookingId)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"confirmed\"}"))
            .andExpect(status().isOk());

        mockMvc.perform(
                post("/api/me/bookings/{id}/review", bookingId)
                    .header("Authorization", "Bearer " + guestToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "rating": 5,
                          "text": { "en": "Lovely stay by the beach.", "my": "Lovely stay by the beach." },
                          "country": "Myanmar"
                        }
                        """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.published").value(false));

        mockMvc.perform(
                post("/api/me/bookings/{id}/review", bookingId)
                    .header("Authorization", "Bearer " + guestToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"rating": 4, "text": { "en": "Again", "my": "Again" }}
                        """))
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

    private String registerGuest(String email) throws Exception {
        MvcResult result = mockMvc.perform(
                post("/api/auth/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "name": "Review Guest",
                          "email": "%s",
                          "password": "Secret-pass-12!"
                        }
                        """.formatted(email)))
            .andExpect(status().isOk())
            .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.token");
    }

    private String createHomestayInquiry(String guestToken, String email, String checkIn, String checkOut)
        throws Exception {
        MvcResult result = mockMvc.perform(
                post("/api/bookings")
                    .header("Authorization", "Bearer " + guestToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "name": "Review Guest",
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