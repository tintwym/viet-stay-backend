package dev.tintwym.backend;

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
class TripPlanRateLimitIntegrationTest {

    @Autowired
    WebApplicationContext context;

    @Autowired
    RateLimiter rateLimiter;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        rateLimiter.clear();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    private static final String PLAN_BODY = """
        {
          "locale": "en",
          "budgetUsd": 900,
          "checkIn": "2027-08-01",
          "checkOut": "2027-08-06",
          "guests": 2,
          "interests": ["nature"]
        }
        """;

    @Test
    void tripPlanRateLimit_appliesForAuthenticatedUser() throws Exception {
        String guestToken = registerGuest("rate-limit@example.com");

        for (int i = 0; i < 8; i++) {
            mockMvc.perform(
                    post("/api/ai/trip-plan")
                        .header("Authorization", "Bearer " + guestToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PLAN_BODY))
                .andExpect(status().isOk());
        }

        mockMvc.perform(
                post("/api/ai/trip-plan")
                    .header("Authorization", "Bearer " + guestToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(PLAN_BODY))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.error").value("Too many requests. Please try again later."));
    }

    private String registerGuest(String email) throws Exception {
        MvcResult result = mockMvc.perform(
                post("/api/auth/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "name": "Rate Limit Guest",
                          "email": "%s",
                          "password": "password-long-enough"
                        }
                        """.formatted(email)))
            .andExpect(status().isOk())
            .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.token");
    }
}