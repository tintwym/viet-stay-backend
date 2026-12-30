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

    @org.springframework.beans.factory.annotation.Autowired
    private AdminStore adminStore;

    private boolean on(String key) {
        return adminStore == null || AdminStore.bool(adminStore.settings(), key, true);
    }

    public InquiryNotifier(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public Map<String, Boolean> channels() {
        return Map.of("telegram", telegramReady(), "email", emailReady());
    }

    /** Guest email (Resend) when status becomes replied/confirmed; optional Telegram to ops inbox. */
    public void notifyGuestStatusChange(BookingInquiry inquiry, String selectionLabel, String status) {
        if (!emailReady() && !telegramReady()) {
            return;
        }
        Thread.ofVirtual().name("inquiry-status-" + inquiry.id()).start(() -> {
            String guestBody = guestStatusMail(inquiry, selectionLabel, status);
            String subject = "confirmed".equals(status)
                ? "Your trip is confirmed — An Việt"
                : "Update on your inquiry — An Việt";
            if ("confirmed".equals(status) && adminStore != null) {
                Map<String, Object> custom = AdminStore.obj(AdminStore.obj(adminStore.settings(), "emailTemplates"), "confirmation");
                if (!custom.isEmpty()) {
                    String[] rendered = AdminRules.template(adminStore, "confirmation", Map.of(
                        "name", inquiry.name(),
                        "service", selectionLabel == null ? "your trip" : selectionLabel,
                        "start", inquiry.checkIn(),
                        "end", inquiry.checkOut(),
                        "guests", String.valueOf(inquiry.guests()),
                        "reference", inquiry.confirmationNumber() == null ? inquiry.id() : inquiry.confirmationNumber()
                    ));
                    subject = rendered[0];
                    guestBody = rendered[1] + "\n" + guestLinks(inquiry);
                }
            }
            if (emailReady() && on("notifyGuestEmail") && inquiry.email() != null && !inquiry.email().isBlank()) {
                sendEmail(inquiry.email().trim(), subject, guestBody, null);
            }
            if (telegramReady() && on("notifyTelegram")) {
                sendTelegram(teamStatusSummary(inquiry, selectionLabel, status));
            }
        });
    }

    public void notifyNewInquiry(BookingInquiry inquiry, String selectionLabel) {
        if (!telegramReady() && !emailReady()) {
            return;
        }
        Thread.ofVirtual().name("inquiry-notify-" + inquiry.id()).start(() -> {
            String summary = teamSummary(inquiry, selectionLabel);
            if (telegramReady() && on("notifyTelegram")) {
                sendTelegram(summary);
            }
            if (emailReady()) {
                String teamInbox = Env.get("NOTIFY_EMAIL_TO").trim();
                if (!teamInbox.isBlank() && on("notifyTeamEmail")) {
                    sendEmail(teamInbox, "New inquiry — " + inquiry.name(), summary, inquiry.email());
                }
                if (on("notifyGuestEmail")) sendEmail(inquiry.email(), "We received your inquiry — An Việt", guestReply(inquiry, selectionLabel), null);
            }
        });
    }

    /** Guest thread message → ops (Telegram / team inbox); admin message → guest email. Best-effort, async. */
    public void notifyInquiryMessage(BookingInquiry inquiry, InquiryMessage message, String selectionLabel) {
        if (!telegramReady() && !emailReady()) {
            return;
        }
        Thread.ofVirtual().name("inquiry-message-" + message.id()).start(() -> {
            if ("guest".equals(message.sender())) {
                String summary = "Guest message on " + inquiry.id()
                    + (selectionLabel == null ? "" : " (" + selectionLabel + ")") + "\n"
                    + "From: " + inquiry.name() + " <" + inquiry.email() + ">\n\n"
                    + message.body();
                if (telegramReady() && on("notifyTelegram")) {
                    sendTelegram(summary);
                }
                String teamInbox = Env.get("NOTIFY_EMAIL_TO").trim();
                if (emailReady() && on("notifyTeamEmail") && !teamInbox.isBlank()) {
                    sendEmail(teamInbox, "Guest message — " + inquiry.name(), summary, inquiry.email());
                }
            } else if ("admin".equals(message.sender()) && emailReady() && on("notifyGuestEmail")
                && inquiry.email() != null && !inquiry.email().isBlank()) {
                String body = """
                    Hi %s,

                    You have a new message about your inquiry%s:

                    %s

                    Reply from your account: %s

                    — An Việt team
                    """.formatted(
                    inquiry.name(),
                    selectionLabel == null ? "" : " for " + selectionLabel,
                    message.body(),
                    guestSiteUrl() + "/account#trips"
                );
                sendEmail(inquiry.email().trim(), "New message about your trip — An Việt", body, null);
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

    private String guestSiteUrl() {
        String raw = Env.get("GUEST_SITE_URL", Env.get("NEXT_PUBLIC_SITE_URL", "http://localhost:3847")).trim();
        return raw.replaceAll("/+$", "");
    }

    /** Account and quote links plus host notes, included in every guest status email. */
    private String guestLinks(BookingInquiry inquiry) {
        String accountLink = guestSiteUrl() + "/account#trips";
        String quoteLink = inquiry.guestShareToken() != null && !inquiry.guestShareToken().isBlank()
            ? guestSiteUrl() + "/share/quote/" + inquiry.guestShareToken().trim()
            : null;
        StringBuilder links = new StringBuilder().append("\nYour account: ").append(accountLink).append('\n');
        if (quoteLink != null) {
            links.append("Trip quote: ").append(quoteLink).append('\n');
        }
        if (inquiry.hostItineraryNotes() != null && !inquiry.hostItineraryNotes().isBlank()) {
            links.append("\nHost notes:\n").append(inquiry.hostItineraryNotes().trim()).append('\n');
        }
        return links.toString();
    }

    private String guestStatusMail(BookingInquiry inquiry, String selectionLabel, String status) {
        String statusLine = "confirmed".equals(status)
            ? "Your dates are confirmed."
            : "We replied to your inquiry — check your trip details below.";
        String links = guestLinks(inquiry);
        return """
            Hi %s,

            %s

            %s
            Dates: %s → %s
            Guests: %d
            %s
            — An Việt team
            """.formatted(
            inquiry.name(),
            statusLine,
            selectionLabel == null ? "Interest: " + inquiry.interest() : "For: " + selectionLabel,
            inquiry.checkIn(),
            inquiry.checkOut(),
            inquiry.guests() == null ? 1 : inquiry.guests(),
            links
        );
    }

    private String teamStatusSummary(BookingInquiry inquiry, String selectionLabel, String status) {
        StringBuilder text = new StringBuilder()
            .append("Inquiry ").append(inquiry.id()).append(" → ").append(status).append('\n')
            .append("Guest: ").append(inquiry.name()).append(" <").append(inquiry.email()).append(">\n");
        if (selectionLabel != null) text.append("For: ").append(selectionLabel).append('\n');
        text.append("Dates: ").append(inquiry.checkIn()).append(" → ").append(inquiry.checkOut());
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
            inquiry.guests() == null ? 1 : inquiry.guests()
        );
    }

    private void sendTelegram(String text) {
        String url = "https://api.telegram.org/bot" + Env.get("TELEGRAM_BOT_TOKEN").trim() + "/sendMessage";
        post(url, Map.of("chat_id", Env.get("TELEGRAM_CHAT_ID").trim(), "text", text), null, "telegram");
    }

    boolean emailConfigured() {
        return emailReady();
    }

    /** Returns true when the provider accepted the email. */
    boolean deliver(String to, String subject, String text) {
        return emailReady() && sendEmail(to, subject, text, null);
    }

    public void sendGuestMail(String to, String subject, String text) {
        if (!emailReady()) {
            throw new ApiException(503, "Email is not configured");
        }
        sendEmail(to, subject, text, null);
    }

    private boolean sendEmail(String to, String subject, String text, String replyTo) {
        Map<String, Object> body = new java.util.HashMap<>(Map.of(
            "from", Env.get("NOTIFY_EMAIL_FROM").trim(),
            "to", List.of(to),
            "subject", subject,
            "text", text
        ));
        if (replyTo != null) body.put("reply_to", replyTo);
        return post("https://api.resend.com/emails", body, "Bearer " + Env.get("RESEND_API_KEY").trim(), "email");
    }

    private boolean post(String url, Map<String, ?> body, String authorization, String channel) {
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
            if (authorization != null) request.header("Authorization", authorization);
            HttpResponse<String> response = httpClient.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 300) {
                System.err.println("[notify] " + channel + " failed: HTTP " + response.statusCode());
                return false;
            }
            return true;
        } catch (Exception exception) {
            System.err.println("[notify] " + channel + " failed: " + exception.getMessage());
            return false;
        }
    }
}
