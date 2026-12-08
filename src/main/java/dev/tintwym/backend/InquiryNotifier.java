package dev.tintwym.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Sends new-inquiry alerts to the team (Telegram and/or email) and an auto-reply to the guest.
 * Each channel is optional and only runs when its .env keys are set:
 * TELEGRAM_BOT_TOKEN + TELEGRAM_CHAT_ID, RESEND_API_KEY + NOTIFY_EMAIL_FROM (+ NOTIFY_EMAIL_TO).
 */
@Component
public class InquiryNotifier {
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    public InquiryNotifier(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public Map<String, Boolean> channels() {
        return Map.of("telegram", telegramReady(), "email", emailReady());
    }

    public void notifyNewInquiry(BookingInquiry inquiry, String selectionLabel) {
        if (!telegramReady() && !emailReady()) {
            return;
        }
        Thread.ofVirtual().name("inquiry-notify-" + inquiry.id()).start(() -> {
            String summary = teamSummary(inquiry, selectionLabel);
            if (telegramReady()) {
                sendTelegram(summary);
            }
            if (emailReady()) {
                String teamInbox = Env.get("NOTIFY_EMAIL_TO").trim();
                if (!teamInbox.isBlank()) {
                    sendEmail(teamInbox, "New inquiry — " + inquiry.name(), summary, inquiry.email());
                }
                sendEmail(inquiry.email(), "We received your inquiry — An Việt", guestReply(inquiry, selectionLabel), null);
            }
        });
    }

    private boolean telegramReady() {
        return !Env.get("TELEGRAM_BOT_TOKEN").isBlank() && !Env.get("TELEGRAM_CHAT_ID").isBlank();
    }

    private boolean emailReady() {
        return !Env.get("RESEND_API_KEY").isBlank() && !Env.get("NOTIFY_EMAIL_FROM").isBlank();
    }

    private String teamSummary(BookingInquiry inquiry, String selectionLabel) {
        StringBuilder text = new StringBuilder()
            .append("New inquiry ").append(inquiry.id()).append('\n')
            .append("Name: ").append(inquiry.name()).append('\n')
            .append("Email: ").append(inquiry.email()).append('\n');
        if (inquiry.phone() != null) text.append("Phone: ").append(inquiry.phone()).append('\n');
        text.append("Interest: ").append(inquiry.interest()).append('\n');
        if (selectionLabel != null) text.append("For: ").append(selectionLabel).append('\n');
        text.append("Dates: ").append(inquiry.checkIn()).append(" → ").append(inquiry.checkOut()).append('\n')
            .append("Guests: ").append(inquiry.guests()).append('\n');
        if (inquiry.message() != null) text.append("Message: ").append(inquiry.message()).append('\n');
        return text.toString();
    }

    private String guestReply(BookingInquiry inquiry, String selectionLabel) {
        return """
            Hi %s,

            Thanks for your inquiry with An Việt. We reply within one business day.

            %s
            Dates: %s → %s
            Guests: %d

            No payment is taken online — we will confirm availability and price with you first.

            — An Việt team
            """.formatted(
            inquiry.name(),
            selectionLabel == null ? "Interest: " + inquiry.interest() : "For: " + selectionLabel,
            inquiry.checkIn(),
            inquiry.checkOut(),
            inquiry.guests()
        );
    }

    private void sendTelegram(String text) {
        String url = "https://api.telegram.org/bot" + Env.get("TELEGRAM_BOT_TOKEN").trim() + "/sendMessage";
        post(url, Map.of("chat_id", Env.get("TELEGRAM_CHAT_ID").trim(), "text", text), null, "telegram");
    }

    public void sendGuestMail(String to, String subject, String text) {
        if (!emailReady()) {
            throw new ApiException(503, "Email is not configured");
        }
        sendEmail(to, subject, text, null);
    }

    private void sendEmail(String to, String subject, String text, String replyTo) {
        Map<String, Object> body = new java.util.HashMap<>(Map.of(
            "from", Env.get("NOTIFY_EMAIL_FROM").trim(),
            "to", List.of(to),
            "subject", subject,
            "text", text
        ));
        if (replyTo != null) body.put("reply_to", replyTo);
        post("https://api.resend.com/emails", body, "Bearer " + Env.get("RESEND_API_KEY").trim(), "email");
    }

    private void post(String url, Map<String, ?> body, String authorization, String channel) {
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
            if (authorization != null) request.header("Authorization", authorization);
            HttpResponse<String> response = httpClient.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 300) {
                System.err.println("[notify] " + channel + " failed: HTTP " + response.statusCode());
            }
        } catch (Exception exception) {
            System.err.println("[notify] " + channel + " failed: " + exception.getMessage());
        }
    }
}
