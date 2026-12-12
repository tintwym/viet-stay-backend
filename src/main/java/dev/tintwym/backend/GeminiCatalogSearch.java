package dev.tintwym.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class GeminiCatalogSearch {
    private static final Set<String> STAY_TAGS = Set.of(
        "beach", "city-center", "near-airport", "family", "wifi", "ac"
    );
    private static final Set<String> STAY_TYPES = Set.of("homestay", "hotel");
    private static final Set<String> TOUR_HUBS = Set.of("all", "da-nang", "north", "mekong", "central");
    private static final Set<String> TOUR_FORMATS = Set.of("any", "day", "multi");

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public GeminiCatalogSearch(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public CatalogSearchResponse interpret(
        String query,
        String kind,
        List<String> neighborhoods,
        List<String> tourRegions
    ) {
        String trimmed = query == null ? "" : query.trim();
        String normalizedKind = "tours".equalsIgnoreCase(kind) ? "tours" : "stays";
        if (trimmed.isBlank()) {
            return fallback(normalizedKind, "");
        }

        String apiKey = Env.get("GEMINI_API_KEY").trim();
        if (apiKey.isBlank()) {
            return fallback(normalizedKind, trimmed);
        }

        try {
            String instruction = """
                You are An Viet catalog search interpreter for Vietnam tours and Da Nang stays.
                Return ONLY valid JSON with this exact shape:
                {
                  "understood": {"en": string, "my": string, "vi": string},
                  "stays": {
                    "guests": number|null,
                    "neighborhood": string|null,
                    "tag": string|null,
                    "stayType": string|null,
                    "q": string|null,
                    "checkIn": string|null,
                    "checkOut": string|null
                  },
                  "tours": {
                    "baseHub": string|null,
                    "region": string|null,
                    "format": string|null,
                    "q": string|null
                  }
                }
                Rules:
                - Fill only the object matching kind ("%s"); set the other to nulls or omit unused fields.
                - stays.tag must be one of: beach, city-center, near-airport, family, wifi, ac (or null).
                - stays.stayType must be homestay or hotel (or null).
                - stays.neighborhood must be one of the provided neighborhoods (or null).
                - stays.checkIn/checkOut ISO YYYY-MM-DD only when clearly stated; else null.
                - stays.guests integer 1-20 when stated; else null.
                - stays.q short keyword leftover (place name fragment) or null — do not echo the full sentence.
                - tours.baseHub must be one of: all, da-nang, north, mekong, central (or null → all).
                - tours.region must match one provided region.en exactly (or null).
                - tours.format must be any, day, or multi (or null → any).
                - tours.q short keyword or null.
                - understood: one short phrase EN + Burmese (my) + Vietnamese (vi) summarizing filters (not the raw query).
                - Return raw JSON only.
                """.formatted(normalizedKind);

            String userPayload = objectMapper.writeValueAsString(Map.of(
                "query", trimmed,
                "kind", normalizedKind,
                "neighborhoods", neighborhoods,
                "tourRegions", tourRegions,
                "stayTags", STAY_TAGS,
                "stayTypes", STAY_TYPES,
                "tourHubs", TOUR_HUBS,
                "tourFormats", TOUR_FORMATS
            ));

            String requestBody = objectMapper.writeValueAsString(Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", instruction))),
                "contents", List.of(Map.of("parts", List.of(Map.of("text", userPayload)))),
                "generationConfig", Map.of(
                    "temperature", 0.2,
                    "responseMimeType", "application/json"
                )
            ));

            String model = Env.get("GEMINI_MODEL", "gemini-3.8-flash");
            HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + apiKey))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(14))
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (isTransient(response.statusCode())) {
                Thread.sleep(500L);
                response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            }
            if (response.statusCode() >= 400) {
                throw new IllegalStateException("Gemini error (" + response.statusCode() + ")");
            }

            JsonNode root = objectMapper.readTree(response.body());
            String content = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText();
            if (content == null || content.isBlank()) {
                throw new IllegalStateException("Gemini returned empty content");
            }

            GeminiPayload payload = objectMapper.readValue(content, GeminiPayload.class);
            return sanitize(normalizedKind, payload, neighborhoods, tourRegions, trimmed);
        } catch (Exception exception) {
            System.err.println("[gemini] catalog-search failed, using fallback: " + exception.getMessage());
            return fallback(normalizedKind, trimmed);
        }
    }

    private CatalogSearchResponse sanitize(
        String kind,
        GeminiPayload payload,
        List<String> neighborhoods,
        List<String> tourRegions,
        String originalQuery
    ) {
        LocalizedString understood = payload.understood() != null
            ? ensureUnderstoodVi(payload.understood())
            : new LocalizedString(
                "Matched catalog filters",
                "ကတ်တလော့ စစ်ထုတ်မှု ချိန်ပြီး",
                "Đã khớp bộ lọc danh mục"
            );

        if ("tours".equals(kind)) {
            CatalogSearchTourFilters raw = payload.tours() == null
                ? new CatalogSearchTourFilters(null, null, null, null)
                : payload.tours();
            String hub = normalizeHub(raw.baseHub());
            String region = matchAllowed(raw.region(), tourRegions);
            String format = normalizeFormat(raw.format());
            String q = blankToNull(raw.q());
            return new CatalogSearchResponse(
                "gemini",
                kind,
                understood,
                null,
                new CatalogSearchTourFilters(hub, region, format, q)
            );
        }

        CatalogSearchStayFilters raw = payload.stays() == null
            ? new CatalogSearchStayFilters(null, null, null, null, null, null, null)
            : payload.stays();
        Integer guests = raw.guests() == null ? null : Math.max(1, Math.min(20, raw.guests()));
        String neighborhood = matchAllowed(raw.neighborhood(), neighborhoods);
        String tag = normalizeTag(raw.tag());
        String stayType = normalizeStayType(raw.stayType());
        String q = blankToNull(raw.q());
        String checkIn = isoDateOrNull(raw.checkIn());
        String checkOut = isoDateOrNull(raw.checkOut());
        if (checkIn != null && checkOut != null && checkOut.compareTo(checkIn) <= 0) {
            checkIn = null;
            checkOut = null;
        }
        return new CatalogSearchResponse(
            "gemini",
            kind,
            understood,
            new CatalogSearchStayFilters(guests, neighborhood, tag, stayType, q, checkIn, checkOut),
            null
        );
    }

    static CatalogSearchResponse fallback(String kind, String query) {
        String q = blankToNull(query);
        LocalizedString understood = new LocalizedString(
            q == null ? "Showing all results" : "Keyword search",
            q == null ? "အားလုံး ပြသမယ်" : "စာလုံးဖြင့် ရှာမယ်",
            q == null ? "Hiển thị tất cả kết quả" : "Tìm theo từ khóa"
        );
        if ("tours".equals(kind)) {
            return new CatalogSearchResponse(
                "fallback",
                kind,
                understood,
                null,
                new CatalogSearchTourFilters("all", null, "any", q)
            );
        }
        return new CatalogSearchResponse(
            "fallback",
            kind,
            understood,
            new CatalogSearchStayFilters(null, null, null, null, q, null, null),
            null
        );
    }

    private static String normalizeTag(String tag) {
        if (tag == null || tag.isBlank()) return null;
        String key = tag.trim().toLowerCase(Locale.ROOT);
        return STAY_TAGS.contains(key) ? key : null;
    }

    private static String normalizeStayType(String stayType) {
        if (stayType == null || stayType.isBlank()) return null;
        String key = stayType.trim().toLowerCase(Locale.ROOT);
        return STAY_TYPES.contains(key) ? key : null;
    }

    private static String normalizeHub(String hub) {
        if (hub == null || hub.isBlank()) return "all";
        String key = hub.trim().toLowerCase(Locale.ROOT);
        return TOUR_HUBS.contains(key) ? key : "all";
    }

    private static String normalizeFormat(String format) {
        if (format == null || format.isBlank()) return "any";
        String key = format.trim().toLowerCase(Locale.ROOT);
        return TOUR_FORMATS.contains(key) ? key : "any";
    }

    private static String matchAllowed(String value, List<String> allowed) {
        if (value == null || value.isBlank() || allowed == null) return null;
        String needle = value.trim();
        for (String item : allowed) {
            if (item != null && item.equalsIgnoreCase(needle)) {
                return item;
            }
        }
        return null;
    }

    private static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String isoDateOrNull(String value) {
        String trimmed = blankToNull(value);
        if (trimmed == null) return null;
        return trimmed.matches("\\d{4}-\\d{2}-\\d{2}") ? trimmed : null;
    }

    private static boolean isTransient(int status) {
        return status == 429 || status == 500 || status == 503;
    }

    private static LocalizedString ensureUnderstoodVi(LocalizedString value) {
        String en = value.en() == null ? "" : value.en().trim();
        String my = value.my() == null ? "" : value.my().trim();
        String vi = value.vi() == null ? null : value.vi().trim();
        if (vi == null || vi.isBlank()) {
            vi = en.isBlank() ? "Đã khớp bộ lọc" : en;
        }
        return new LocalizedString(en, my, vi);
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    private record GeminiPayload(
        LocalizedString understood,
        CatalogSearchStayFilters stays,
        CatalogSearchTourFilters tours
    ) {}
}
