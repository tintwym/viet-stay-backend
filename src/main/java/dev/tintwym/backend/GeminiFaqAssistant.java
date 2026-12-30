package dev.tintwym.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Answers guest FAQ questions from a fixed knowledge base. Falls back to keyword replies. */
@Component
public class GeminiFaqAssistant {
    private static final Set<String> HREFS = Set.of(
        "/plan", "/booking", "/travel-tips", "/terms", "/privacy", "/homestays", "/tours", "/packages"
    );

    private static final Set<String> COMMON_WORDS = Set.of(
        "what", "when", "where", "which", "while", "with", "without", "about", "does", "have", "there", "their",
        "this", "that", "these", "those", "your", "yours", "from", "will", "would", "could", "should", "please",
        "tell", "know", "need", "want", "info", "information", "help", "much", "many", "some", "they", "them",
        "into", "also", "just", "like", "been", "were", "here", "offer", "provide", "available", "allowed", "possible"
    );

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @org.springframework.beans.factory.annotation.Autowired
    private AdminStore adminStore;

    private List<Map<String, Object>> managedFaqs() {
        if (adminStore == null) return List.of();
        return adminStore.safeList("faqs").stream()
            .filter(f -> "published".equals(AdminStore.str(f, "status", "published")))
            .filter(f -> !AdminStore.str(f, "answer").isEmpty())
            .limit(50)
            .toList();
    }

    private FaqResponse matchManaged(String question) {
        String q = question.toLowerCase(Locale.ROOT);
        FaqResponse best = null;
        Set<String> meaningful = new java.util.HashSet<>();
        for (String word : q.split("[^\\p{L}\\p{M}]+")) {
            if (word.length() > 3 && !COMMON_WORDS.contains(word)) meaningful.add(word);
        }
        String single = meaningful.size() == 1 ? meaningful.iterator().next() : null;
        FaqResponse singleMatch = null;
        int bestScore = 1;
        for (Map<String, Object> faq : managedFaqs()) {
            int score = 0;
            for (String keyword : AdminStore.strings(faq, "keywords")) {
                if (!keyword.isBlank() && q.contains(keyword.toLowerCase(Locale.ROOT))) score += 3;
            }
            for (String word : AdminStore.str(faq, "question").toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{M}]+")) {
                if (word.length() > 3 && q.contains(word)) score += 1;
                if (singleMatch == null && word.equals(single)) {
                    singleMatch = new FaqResponse(AdminStore.str(faq, "answer"), null);
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = new FaqResponse(AdminStore.str(faq, "answer"), null);
            }
        }
        return best != null ? best : singleMatch;
    }

    public GeminiFaqAssistant(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public FaqResponse answer(FaqRequest request) {
        String locale = normalizeLocale(request.locale());
        String question = request.question() == null ? "" : request.question().trim();
        if (question.isBlank()) {
            throw new ApiException(400, "Enter a question");
        }

        String apiKey = Env.get("GEMINI_API_KEY").trim();
        if (!apiKey.isBlank()) {
            try {
                return askGemini(apiKey, locale, question, request.history());
            } catch (Exception exception) {
                System.err.println("[gemini] faq failed, using fallback: " + exception.getMessage());
            }
        }
        FaqResponse managed = matchManaged(question);
        return managed != null ? managed : fallback(locale, question);
    }

    private FaqResponse askGemini(String apiKey, String locale, String question, List<FaqTurn> history)
        throws Exception {
        String instruction = """
            You are the An Việt guest FAQ assistant for Vietnam tours and Da Nang stays.
            Answer only from the knowledge below. If the knowledge does not cover the question, say you are not sure and suggest sending an inquiry or messaging WhatsApp.
            Reply in the guest locale: en, my (Burmese), or vi (Vietnamese).
            Keep the answer under 90 words. Do not invent prices, availability, visa decisions, or payment confirmation.
            If the guest asks to plan a day-by-day trip, tell them to use Plan with AI and set href to /plan.
            Return ONLY valid JSON: {"answer": string, "href": string|null}
            href must be one of /plan, /booking, /travel-tips, /terms, /privacy, /homestays, /tours, /packages, or null.

            Knowledge:
            - An Việt is a planning and coordination service, not a visa agency and not an instant checkout.
            - Sending an inquiry is free. We usually reply within one business day. Guests are not obliged to book.
            - A trip is confirmed only after dates, availability, and next steps are agreed by email or message.
            - A deposit is requested later on the guest quote link. Guests pay it by card through secure Stripe checkout. Stripe card payment is the only payment method we accept.
            - Prices are shown in USD, with optional VND or MMK display. Those display rates are estimates.
            - Before a host confirms, dates can be changed or cancelled by email or WhatsApp at no charge. After confirmation, the host policy and our terms apply.
            - Many Myanmar passport holders use Vietnam's e-visa. Rules change; guests should confirm on the official e-visa site or with the embassy. We can share a plain checklist.
            - Common flight path: Yangon to Bangkok or Singapore, then Da Nang (DAD). From DAD, Grab or taxi to My Khe or Hai Chau is usually 15-25 minutes.
            - An Points are a thank-you for confirmed trips. They are not cash.
            - Plan with AI at /plan builds a sample itinerary. This chat only answers questions.
            - Contact: the email and WhatsApp in the site footer.
            """;

        StringBuilder extra = new StringBuilder(instruction);
        for (Map<String, Object> faq : managedFaqs()) {
            extra.append("- Q: ").append(AdminStore.str(faq, "question")).append(" A: ").append(AdminStore.str(faq, "answer")).append('\n');
        }
        instruction = extra.toString();

        List<Map<String, Object>> contents = new ArrayList<>();
        if (history != null) {
            for (FaqTurn turn : history) {
                if (turn == null || turn.text() == null || turn.text().isBlank()) continue;
                String role = "assistant".equalsIgnoreCase(turn.role()) ? "model" : "user";
                contents.add(Map.of(
                    "role", role,
                    "parts", List.of(Map.of("text", turn.text().trim()))
                ));
            }
        }
        contents.add(Map.of(
            "role", "user",
            "parts", List.of(Map.of("text", "Locale: " + locale + "\nQuestion: " + question))
        ));

        String requestBody = objectMapper.writeValueAsString(Map.of(
            "systemInstruction", Map.of("parts", List.of(Map.of("text", instruction))),
            "contents", contents,
            "generationConfig", Map.of(
                "temperature", 0.2,
                "responseMimeType", "application/json"
            )
        ));

        String model = Env.get("GEMINI_MODEL", "gemini-3.8-flash");
        HttpRequest httpRequest = HttpRequest.newBuilder()
            .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + apiKey))
            .header("Content-Type", "application/json")
            .timeout(Duration.ofSeconds(16))
            .POST(HttpRequest.BodyPublishers.ofString(requestBody))
            .build();

        HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 429 || response.statusCode() >= 500) {
            Thread.sleep(400L);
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
        GeminiFaqPayload payload = objectMapper.readValue(content, GeminiFaqPayload.class);
        String answer = payload.answer() == null ? "" : payload.answer().trim();
        if (answer.isBlank()) {
            throw new IllegalStateException("Gemini returned empty answer");
        }
        if (answer.length() > 900) answer = answer.substring(0, 900).trim();
        return new FaqResponse(answer, safeHref(payload.href()));
    }

    static FaqResponse fallback(String locale, String question) {
        String q = question.toLowerCase(Locale.ROOT);
        if (containsAny(q, "visa", "ဗီဇာ", "thị thực", "e-visa", "evisa")) {
            return new FaqResponse(text(locale,
                "Many Myanmar passport holders use Vietnam’s e-visa. Rules change, so confirm on the official e-visa site or with the embassy before you fly. We are not a visa agency. Travel Tips has a short checklist.",
                "မြန်မာနိုင်ငံကူးအများစု ဗီယက်နမ် e-visa သုံးကြပါတယ်။ စည်းကမ်း ပြောင်းတတ်လို့ မပျံခင် တရားဝင် e-visa ဆိုက် သို့မဟုတ် သံရုံးနဲ့ စစ်ပါ။ ကျွန်တော်တို့ ဗီဇာအေဂျင်စီ မဟုတ်ပါ။ Travel Tips မှာ စာရင်းတို ရှိပါတယ်။",
                "Nhiều người mang hộ chiếu Myanmar dùng e-visa Việt Nam. Quy định hay đổi, hãy kiểm tra trang e-visa chính thức hoặc đại sứ quán trước khi bay. Chúng tôi không phải đại lý visa. Trang Mẹo du lịch có danh sách ngắn."
            ), "/travel-tips");
        }
        if (containsAny(q, "mmqr", "kbz", "wave", "aya", "deposit", "အပ်ငွေ", "đặt cọc", "pay", "payment", "ငွေ")) {
            return new FaqResponse(text(locale,
                "Sending an inquiry is free. When we request a deposit, you can pay it by card through secure Stripe checkout on your quote link.",
                "မေးမြန်းစာ ပို့တာ အခမဲ့ပါ။ အပ်ငွေ တောင်းရင် စာရင်းလင့်ကနေ Stripe မှတစ်ဆင့် ကတ်နဲ့ လုံခြုံစွာ ပေးနိုင်ပါတယ်။",
                "Gửi yêu cầu là miễn phí. Khi chúng tôi yêu cầu đặt cọc, bạn có thể thanh toán bằng thẻ an toàn qua Stripe trên đường dẫn báo giá."
            ), "/booking");
        }
        if (containsAny(q, "cancel", "refund", "ပယ်", "hủy", "hoàn")) {
            return new FaqResponse(text(locale,
                "Before the host confirms, you can change dates or cancel by email or WhatsApp at no charge. After confirmation, the host’s policy and our terms apply.",
                "အိမ်ရှင် မအတည်မပြုခင် အီးမေးလ် သို့မဟုတ် WhatsApp နဲ့ ရက်ပြောင်း သို့မဟုတ် အခမဲ့ ပယ်နိုင်ပါတယ်။ အတည်ပြုပြီးရင် အိမ်ရှင်စည်းကမ်းနဲ့ ကျွန်တော်တို့ စည်းကမ်း သက်ရောက်ပါတယ်။",
                "Trước khi chủ nhà xác nhận, bạn có thể đổi ngày hoặc hủy qua email hoặc WhatsApp mà không mất phí. Sau khi xác nhận, chính sách của chủ nhà và điều khoản của chúng tôi được áp dụng."
            ), "/terms");
        }
        if (containsAny(q, "plan", "itinerary", "ခရီးစဉ်", "စီစဉ်", "lịch trình")) {
            return new FaqResponse(text(locale,
                "This chat answers common questions. For a day-by-day sample itinerary, open Plan with AI.",
                "ဒီချတ်က မေးခွန်းအဖြစ်များကို ဖြေပါတယ်။ နေ့ချင်းစီ နမူနာအစီအစဉ်အတွက် Plan with AI ကို ဖွင့်ပါ။",
                "Khung chat này trả lời câu hỏi thường gặp. Để có lịch trình mẫu theo ngày, hãy mở Lên kế hoạch với AI."
            ), "/plan");
        }
        if (containsAny(q, "inquiry", "book", "မေးမြန်း", "မှာ", "đặt", "yêu cầu")) {
            return new FaqResponse(text(locale,
                "Sending an inquiry is free. Share your dates, guest count, and notes. We usually reply within one business day, and you are not obliged to book.",
                "မေးမြန်းစာ ပို့တာ အခမဲ့ပါ။ ရက်၊ လူဦးရေနဲ့ မှတ်ချက် ပေးပါ။ ပုံမှန် တစ်ရက်အတွင်း ပြန်ပြောပြီး မမှာယူချင်ရင် မယူလည်း ရပါတယ်။",
                "Gửi yêu cầu là miễn phí. Hãy gửi ngày, số khách và ghi chú. Chúng tôi thường trả lời trong một ngày làm việc, và bạn không bắt buộc phải đặt."
            ), "/booking");
        }
        return new FaqResponse(text(locale,
            "I can help with inquiries, deposits, visas, and cancellation. If you need a person, send an inquiry or message us on WhatsApp.",
            "မေးမြန်းမှု၊ အပ်ငွေ၊ ဗီဇာနဲ့ ပယ်ဖျက်ခြင်းကို ကူညီနိုင်ပါတယ်။ လူနဲ့ ပြောချင်ရင် မေးမြန်းစာ ပို့ပါ သို့မဟုတ် WhatsApp ကနေ ဆက်သွယ်ပါ။",
            "Tôi có thể giúp về yêu cầu, đặt cọc, visa và hủy. Nếu cần người hỗ trợ, hãy gửi yêu cầu hoặc nhắn WhatsApp."
        ), "/booking");
    }

    private static boolean containsAny(String question, String... needles) {
        for (String needle : needles) {
            if (question.contains(needle.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private static String text(String locale, String en, String my, String vi) {
        if ("my".equals(locale)) return my;
        if ("vi".equals(locale)) return vi;
        return en;
    }

    private static String normalizeLocale(String locale) {
        if (locale == null) return "en";
        String value = locale.trim().toLowerCase(Locale.ROOT);
        if ("my".equals(value) || "vi".equals(value)) return value;
        return "en";
    }

    private static String safeHref(String href) {
        if (href == null) return null;
        String value = href.trim();
        return HREFS.contains(value) ? value : null;
    }

    private record GeminiFaqPayload(String answer, String href) {}
}
