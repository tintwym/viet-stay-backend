package dev.tintwym.backend;

import static org.hamcrest.Matchers.hasSize;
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
    "DATABASE_URL_UNPOOLED="
})
class StayReviewModerationIntegrationTest {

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
    void publishedReview_appearsOnGuestApiAndHomestayAggregates() throws Exception {
        String adminToken = adminLogin();
        String slug = "my-khe-beach-loft";

        // Catalog samples fill the guest list until a published moderated review exists.
        mockMvc.perform(get("/api/homestays/{slug}/reviews", slug))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].source").value("sample"));

        // Listing aggregates still count only moderated published reviews.
        mockMvc.perform(get("/api/homestays/{slug}", slug))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.reviewCount").value(0))
            .andExpect(jsonPath("$.rating").value(0));

        MvcResult created = mockMvc.perform(
                post("/api/admin/stay-reviews")
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "slug": "%s",
                          "name": "Smoke Guest",
                          "country": "Myanmar",
                          "date": "2026-11",
                          "rating": 5,
                          "text": { "en": "Great stay for review smoke.", "my": "" },
                          "published": false
                        }
                        """.formatted(slug)))
            .andExpect(status().isOk())
            .andReturn();
        String reviewId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(get("/api/homestays/{slug}/reviews", slug))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].source").value("sample"));

        mockMvc.perform(
                patch("/api/admin/stay-reviews/{id}/published", reviewId)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"published\":true}"))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/homestays/{slug}/reviews", slug))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].name").value("Smoke Guest"))
            .andExpect(jsonPath("$[0].source").value("moderated"));

        mockMvc.perform(get("/api/homestays/{slug}", slug))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.reviewCount").value(1))
            .andExpect(jsonPath("$.rating").value(5.0));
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
}