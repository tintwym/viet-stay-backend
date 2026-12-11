package dev.tintwym.backend;

import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
class PackageHomestaySearchIntegrationTest {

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
    void confirmedPackageBooking_excludesBundledHomestayFromSearch() throws Exception {
        String adminToken = adminLogin();
        String bookingId = createPackageInquiry("2027-09-10", "2027-09-15");

        mockMvc.perform(
                patch("/api/admin/bookings/{id}", bookingId)
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"status\":\"confirmed\"}"))
            .andExpect(status().isOk());

        mockMvc.perform(
                get("/api/homestays")
                    .queryParam("checkIn", "2027-09-12")
                    .queryParam("checkOut", "2027-09-14"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].slug", not(org.hamcrest.Matchers.hasItem("my-khe-beach-loft"))));
    }

    @Test
    void closedPackage_notInBookingTargets_andRejectedOnSubmit() throws Exception {
        String adminToken = adminLogin();
        mockMvc.perform(
                put("/api/admin/catalog/packages/son-tra-slow-ridge")
                    .header("Authorization", "Bearer " + adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "slug": "son-tra-slow-ridge",
                          "title": { "en": "Son Tra slow ridge", "my": "" },
                          "region": { "en": "Da Nang peninsula", "my": "" },
                          "summary": { "en": "Slow days.", "my": "" },
                          "pullQuote": { "en": "Slow.", "my": "" },
                          "nightsHint": 3,
                          "daysHint": 4,
                          "priceFromUsd": 620,
                          "image": "/images/stays/son-tra-1.jpg",
                          "imageAlt": { "en": "", "my": "" },
                          "items": [
                            { "kind": "tour", "slug": "son-tra-nature" },
                            { "kind": "homestay", "slug": "son-tra-garden-house" }
                          ],
                          "highlights": [],
                          "inquiryOpen": false
                        }
                        """))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/booking-targets"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.value == 'package:son-tra-slow-ridge')]").isEmpty());

        mockMvc.perform(
                post("/api/bookings")
                    .header("X-Forwarded-For", "10.0.0.55")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "name": "Closed Pkg",
                          "email": "closed-pkg@example.com",
                          "interest": "package",
                          "selection": "package:son-tra-slow-ridge",
                          "checkIn": "2027-10-01",
                          "checkOut": "2027-10-05",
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
            .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.token");
    }

    private String createPackageInquiry(String checkIn, String checkOut) throws Exception {
        MvcResult result = mockMvc.perform(
                post("/api/bookings")
                    .header("X-Forwarded-For", checkIn + "-pkg")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {
                          "name": "Package Guest",
                          "email": "package-search@example.com",
                          "interest": "package",
                          "selection": "package:halong-lagoon-escape",
                          "checkIn": "%s",
                          "checkOut": "%s",
                          "guests": 2
                        }
                        """.formatted(checkIn, checkOut)))
            .andExpect(status().isOk())
            .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.inquiry.id");
    }
}