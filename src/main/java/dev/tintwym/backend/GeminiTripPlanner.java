package dev.tintwym.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class GeminiTripPlanner {
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public GeminiTripPlanner(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public TripPlanResponse generate(TripPlanRequest request, List<Tour> tours, List<Homestay> homestays) {
        String apiKey = Env.get("GEMINI_API_KEY").trim();
        if (apiKey.isBlank()) {
            return null;
        }

        try {
            long nights = Math.max(1, ChronoUnit.DAYS.between(LocalDate.parse(request.checkIn()), LocalDate.parse(request.checkOut())));
            String instruction = """
                You are An Viet trip planner for Vietnam tours and family homestays.
                Return ONLY valid JSON with this exact shape:
                {
                  "summary": {"en": string, "my": string, "vi": string},
                  "days": [{
                    "day": number,
                    "title": {"en": string, "my": string, "vi": string},
                    "blocks": [{
                      "part": "morning"|"afternoon"|"evening",
                      "title": {"en": string, "my": string, "vi": string},
                      "detail": {"en": string, "my": string, "vi": string}
                    }],
                    "suggestedTourSlug": string,
                    "suggestedHomestaySlug": string
                  }],
                  "estimatedUsd": number
                }
                Rules:
                - Use only slugs from the catalog.
                - budgetUsd is the total budget for the whole group.
                - If startRegion is north, central, or south, begin the trip in Hanoi, Da Nang, or Ho Chi Minh City respectively and keep the route realistic for that region. Leave suggestedHomestaySlug empty on days spent outside that stay's city.
                - Respect pace: relaxed means one main activity a day with free time, balanced means two, packed means a full schedule.
                - Keep day count close to trip nights, between 2 and 6.
                - Write all localized fields in English, Burmese, and Vietnamese.
                - Day titles must NOT include "Day 1", "Day 2", or "ngày N" — the UI already shows the day number.
                - Evening blocks should name a real local dish or restaurant style (e.g. cao lầu, mi Quang, bay seafood) — do not repeat the same generic "Dinner & settle" text every day.
                - Do not include setup notes, API keys, sample/fallback wording, or developer disclaimers.
                - Return raw JSON only.
                """;

            String userPayload = objectMapper.writeValueAsString(Map.of(
                "request", request,
                "nights", nights,
                "tours", tours.stream().map(tour -> Map.of(
                    "slug", tour.slug(),
                    "title", tour.title(),
                    "region", tour.region(),
                    "days", tour.days(),
                    "priceFromUsd", tour.priceFromUsd(),
                    "summary", tour.summary()
                )).toList(),
                "homestays", homestays.stream().map(stay -> Map.of(
                    "slug", stay.slug(),
                    "title", stay.title(),
                    "city", stay.city(),
                    "neighborhood", stay.neighborhood(),
                    "priceFromUsd", stay.priceFromUsd(),
                    "maxGuests", stay.maxGuests(),
                    "summary", stay.summary()
                )).toList()
            ));

            String requestBody = objectMapper.writeValueAsString(Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", instruction))),
                "contents", List.of(Map.of("parts", List.of(Map.of("text", userPayload)))),
                "generationConfig", Map.of(
                    "temperature", 0.4,
                    "responseMimeType", "application/json"
                )
            ));

            String model = Env.get("GEMINI_MODEL", "gemini-3.8-flash");
            HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + apiKey))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(18))
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (isTransient(response.statusCode())) {
                Thread.sleep(600L);
                response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            }
            if (response.statusCode() >= 400) {
                throw new IllegalStateException("Gemini error (" + response.statusCode() + "): " + response.body());
            }

            JsonNode root = objectMapper.readTree(response.body());
            String content = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText();
            if (content == null || content.isBlank()) {
                throw new IllegalStateException("Gemini returned empty content");
            }

            GeminiPlanPayload payload = objectMapper.readValue(content, GeminiPlanPayload.class);
            LocalizedString summary = complete(payload.summary());
            List<TripPlanDay> days = completeDays(payload.days());
            if (summary.en().isBlank() || days.isEmpty()) {
                throw new IllegalStateException("Gemini returned an incomplete plan");
            }
            return new TripPlanResponse(
                "plan_gemini_" + Instant.now().toEpochMilli(),
                summary,
                days,
                Math.max(0, payload.estimatedUsd()),
                new LocalizedString("", ""),
                "gemini",
                Instant.now().toString(),
                null,
                null,
                null,
                null,
                null,
                null,
                null
            );
        } catch (Exception exception) {
            System.err.println("[gemini] planner failed, using sample fallback: " + exception.getMessage());
            return null;
        }
    }

    private static List<TripPlanDay> completeDays(List<TripPlanDay> days) {
        List<TripPlanDay> out = new ArrayList<>();
        if (days == null) return out;
        for (TripPlanDay day : days) {
            if (day == null || day.blocks() == null) continue;
            List<ItineraryBlock> blocks = new ArrayList<>();
            for (ItineraryBlock block : day.blocks()) {
                if (block == null) continue;
                String part = block.part() == null ? "" : block.part().trim().toLowerCase(Locale.ROOT);
                if (!List.of("morning", "afternoon", "evening").contains(part)) {
                    part = List.of("morning", "afternoon", "evening").get(Math.min(blocks.size(), 2));
                }
                LocalizedString title = complete(block.title());
                if (title.en().isBlank()) continue;
                blocks.add(new ItineraryBlock(part, title, complete(block.detail())));
            }
            LocalizedString title = complete(day.title());
            if (blocks.isEmpty() || title.en().isBlank()) continue;
            out.add(new TripPlanDay(out.size() + 1, title, blocks, day.suggestedTourSlug(), day.suggestedHomestaySlug()));
        }
        return out;
    }

    private static LocalizedString complete(LocalizedString value) {
        if (value == null) return new LocalizedString("", "");
        String en = value.en() == null ? "" : value.en();
        String my = value.my() == null || value.my().isBlank() ? en : value.my();
        if (en.isBlank()) en = my;
        return new LocalizedString(en, my, value.vi());
    }

    private static boolean isTransient(int status) {
        return status == 429 || status == 500 || status == 503;
    }

    private record GeminiPlanPayload(
        LocalizedString summary,
        List<TripPlanDay> days,
        int estimatedUsd
    ) {}
}
