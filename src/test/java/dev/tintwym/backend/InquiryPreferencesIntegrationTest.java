package dev.tintwym.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@TestPropertySource(properties = {
    "DATABASE_URL=",
    "DATABASE_URL_UNPOOLED="
})
class InquiryPreferencesIntegrationTest {
    @Autowired
    WebApplicationContext context;

    @Autowired
    RateLimiter rateLimiter;

    @Autowired
    AppService appService;

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        rateLimiter.clear();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void storesFlexibleDatesAndContactMethod() throws Exception {
        String body = book("\"+84 912345678\"", "zalo")
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.inquiry.id");
        assertEquals(
            "Flexible dates: yes\nPreferred contact: Zalo\n\nHello",
            appService.bookingById(id).message()
        );
    }

    @Test
    void rejectsPhoneContactWithoutPhone() throws Exception {
        book("null", "whatsapp").andExpect(status().isBadRequest());
        book("null", "fax").andExpect(status().isBadRequest());
    }

    @Test
    void fallbackPlanFollowsStartRegionAndPace() {
        TripPlanResponse plan = appService.createTripPlan(new TripPlanRequest(
            "en", 900, "2030-01-10", "2030-01-15", 2, List.of("food"), null, "south", "relaxed"
        ), null);
        if (!"sample".equals(plan.source())) return;
        TripPlanDay first = plan.days().get(0);
        assertEquals("mekong-delta-slow", first.suggestedTourSlug());
        assertNull(first.suggestedHomestaySlug());
        assertEquals("Free time", first.blocks().get(1).title().en());
        assertEquals("Farewell morning", plan.days().get(plan.days().size() - 1).title().en());
    }

    private ResultActions book(String phone, String method) throws Exception {
        return mockMvc.perform(post("/api/bookings")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"name":"Guest","email":"prefs@example.com","phone":%s,"interest":"both",
                 "checkIn":"2030-02-01","checkOut":"2030-02-03","guests":2,"message":"Hello",
                 "flexibleDates":true,"contactMethod":"%s"}
                """.formatted(phone, method)));
    }
}
