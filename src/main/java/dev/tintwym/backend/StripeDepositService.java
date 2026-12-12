package dev.tintwym.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

@Service
public class StripeDepositService {
    private static final DateTimeFormatter CONF_DATE =
        DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public StripeDepositService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public boolean stripeEnabled() {
        return !secretKey().isBlank();
    }

    public String publishableKey() {
        return Env.get("NEXT_PUBLIC_STRIPE_PUBLISHABLE_KEY", "").trim();
    }

    public int defaultDepositUsd() {
        try {
            return Math.max(1, Integer.parseInt(Env.get("DEPOSIT_AMOUNT_USD", "50").trim()));
        } catch (NumberFormatException e) {
            return 50;
        }
    }

    public LocalizedString manualDepositInstructions() {
        return new LocalizedString(
            Env.get("DEPOSIT_INSTRUCTIONS_EN", "").trim(),
            Env.get("DEPOSIT_INSTRUCTIONS_MY", "").trim(),
            nullIfBlank(Env.get("DEPOSIT_INSTRUCTIONS_VI", "").trim())
        );
    }

    public DepositPublicConfig publicConfig() {
        return new DepositPublicConfig(
            stripeEnabled(),
            stripeEnabled() ? publishableKey() : "",
            defaultDepositUsd(),
            manualDepositInstructions()
        );
    }

    public record CheckoutSession(String url, String sessionId, int amountUsd) {}

    public CheckoutSession createCheckout(BookingInquiry booking, String successUrl, String cancelUrl) {
        assertDepositPayable(booking);
        int amountUsd = booking.depositAmountUsd() != null ? booking.depositAmountUsd() : defaultDepositUsd();
        if (!stripeEnabled()) {
            throw new ApiException(503, "Card payments are not configured");
        }
        return createCheckoutSession(booking, amountUsd, successUrl, cancelUrl);
    }

    public void assertDepositPayable(BookingInquiry booking) {
        if (!booking.isDepositRequested()) {
            throw new ApiException(400, "No deposit requested for this inquiry");
        }
        if ("paid".equals(booking.depositStatusOrNone())) {
            throw new ApiException(409, "Deposit already paid");
        }
    }

    public String newConfirmationNumber() {
        String day = CONF_DATE.format(Instant.now());
        int suffix = (int) (Instant.now().toEpochMilli() % 10000);
        return "AV-" + day + "-" + String.format(Locale.ROOT, "%04d", suffix);
    }

    public record StripePaymentEvent(String bookingId, String sessionId, String paymentIntentId) {}

    @Nullable
    public StripePaymentEvent parsePaymentEvent(String payload, @Nullable String signatureHeader) {
        String secret = webhookSecret();
        if (secret.isBlank()) {
            throw new ApiException(503, "Stripe webhook not configured");
        }
        if (signatureHeader == null || signatureHeader.isBlank()) {
            throw new ApiException(400, "Missing Stripe signature");
        }
        verifySignature(payload, signatureHeader, secret);
        JsonNode root;
        try {
            root = objectMapper.readTree(payload);
        } catch (Exception e) {
            throw new ApiException(400, "Invalid webhook payload");
        }
        String type = root.path("type").asText("");
        JsonNode data = root.path("data").path("object");
        if ("checkout.session.completed".equals(type)) {
            return checkoutCompletedEvent(data);
        }
        if ("payment_intent.succeeded".equals(type)) {
            return paymentIntentEvent(data);
        }
        return null;
    }

    private @Nullable StripePaymentEvent checkoutCompletedEvent(JsonNode session) {
        String sessionId = session.path("id").asText("");
        String paymentIntent = session.path("payment_intent").asText("");
        String bookingId = session.path("metadata").path("bookingId").asText("");
        if (bookingId.isBlank()) {
            bookingId = session.path("client_reference_id").asText("");
        }
        if (bookingId.isBlank()) {
            return null;
        }
        return new StripePaymentEvent(bookingId, sessionId, paymentIntent);
    }

    private @Nullable StripePaymentEvent paymentIntentEvent(JsonNode intent) {
        String paymentIntent = intent.path("id").asText("");
        String bookingId = intent.path("metadata").path("bookingId").asText("");
        if (bookingId.isBlank()) {
            return null;
        }
        return new StripePaymentEvent(bookingId, null, paymentIntent);
    }

    private CheckoutSession createCheckoutSession(BookingInquiry booking, int amountUsd, String successUrl, String cancelUrl) {
        long amountCents = amountUsd * 100L;
        String label = booking.selection() != null && !booking.selection().isBlank()
            ? booking.selection()
            : booking.interest();
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("mode", "payment");
        fields.put("success_url", successUrl);
        fields.put("cancel_url", cancelUrl);
        fields.put("client_reference_id", booking.id());
        fields.put("line_items[0][price_data][currency]", "usd");
        fields.put("line_items[0][price_data][unit_amount]", String.valueOf(amountCents));
        fields.put("line_items[0][price_data][product_data][name]", "An Việt trip deposit");
        fields.put("line_items[0][price_data][product_data][description]", label);
        fields.put("line_items[0][quantity]", "1");
        fields.put("metadata[bookingId]", booking.id());
        fields.put("payment_intent_data[metadata][bookingId]", booking.id());
        String body = formBody(fields);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.stripe.com/v1/checkout/sessions"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + secretKey())
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 300) {
                throw new ApiException(502, "Stripe checkout failed");
            }
            JsonNode json = objectMapper.readTree(response.body());
            String sessionId = json.path("id").asText("");
            String url = json.path("url").asText("");
            if (url.isBlank() || sessionId.isBlank()) {
                throw new ApiException(502, "Stripe checkout incomplete");
            }
            return new CheckoutSession(url, sessionId, amountUsd);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(502, "Stripe checkout unavailable");
        }
    }

    public record PaymentMethodInfo(
        String id,
        String type,
        @Nullable String customerId,
        @Nullable String brand,
        @Nullable String last4,
        @Nullable Integer expMonth,
        @Nullable Integer expYear
    ) {}

    public record RefundResult(String id, String status) {}

    public String createCustomer(String userId, String email, @Nullable String name) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("email", email);
        if (name != null && !name.isBlank()) fields.put("name", name);
        fields.put("metadata[userId]", userId);
        JsonNode json = stripeRequest("POST", "/v1/customers", fields, "cus-" + userId);
        String id = json.path("id").asText("");
        if (id.isBlank()) throw new ApiException(502, "Stripe customer incomplete");
        return id;
    }

    /** Off-session card SetupIntent; the client confirms it with Stripe.js so card data never touches this API. */
    public String createSetupIntent(String customerId, String userId) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("customer", customerId);
        fields.put("usage", "off_session");
        fields.put("payment_method_types[0]", "card");
        fields.put("metadata[userId]", userId);
        JsonNode json = stripeRequest("POST", "/v1/setup_intents", fields, null);
        String secret = json.path("client_secret").asText("");
        if (secret.isBlank()) throw new ApiException(502, "Stripe setup intent incomplete");
        return secret;
    }

    public PaymentMethodInfo retrievePaymentMethod(String paymentMethodId) {
        JsonNode json = stripeRequest("GET", "/v1/payment_methods/" + encode(paymentMethodId), Map.of(), null);
        return toPaymentMethodInfo(json);
    }

    public PaymentMethodInfo attachPaymentMethod(String paymentMethodId, String customerId) {
        JsonNode json = stripeRequest(
            "POST",
            "/v1/payment_methods/" + encode(paymentMethodId) + "/attach",
            Map.of("customer", customerId),
            null
        );
        return toPaymentMethodInfo(json);
    }

    public void detachPaymentMethod(String paymentMethodId) {
        stripeRequest("POST", "/v1/payment_methods/" + encode(paymentMethodId) + "/detach", Map.of(), null);
    }

    /** Partial or full refund of a deposit PaymentIntent. */
    public RefundResult createRefund(String paymentIntentId, int amountUsd, String bookingId, String idempotencyKey) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("payment_intent", paymentIntentId);
        fields.put("amount", String.valueOf(amountUsd * 100L));
        fields.put("reason", "requested_by_customer");
        fields.put("metadata[bookingId]", bookingId);
        JsonNode json = stripeRequest("POST", "/v1/refunds", fields, idempotencyKey);
        String id = json.path("id").asText("");
        if (id.isBlank()) throw new ApiException(502, "Stripe refund incomplete");
        return new RefundResult(id, json.path("status").asText("pending"));
    }

    private PaymentMethodInfo toPaymentMethodInfo(JsonNode json) {
        JsonNode card = json.path("card");
        JsonNode customer = json.path("customer");
        return new PaymentMethodInfo(
            json.path("id").asText(""),
            json.path("type").asText(""),
            customer.isTextual() ? customer.asText() : null,
            card.hasNonNull("brand") ? card.path("brand").asText() : null,
            card.hasNonNull("last4") ? card.path("last4").asText() : null,
            card.hasNonNull("exp_month") ? card.path("exp_month").asInt() : null,
            card.hasNonNull("exp_year") ? card.path("exp_year").asInt() : null
        );
    }

    private JsonNode stripeRequest(String method, String path, Map<String, String> fields, @Nullable String idempotencyKey) {
        if (!stripeEnabled()) {
            throw new ApiException(503, "Card payments are not configured");
        }
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("https://api.stripe.com" + path))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + secretKey());
            if ("GET".equals(method)) {
                request.GET();
            } else {
                request.header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(formBody(fields)));
            }
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                request.header("Idempotency-Key", idempotencyKey);
            }
            HttpResponse<String> response = httpClient.send(request.build(), HttpResponse.BodyHandlers.ofString());
            JsonNode json = objectMapper.readTree(response.body());
            if (response.statusCode() >= 300) {
                String message = json.path("error").path("message").asText("");
                int code = response.statusCode();
                int status = code == 400 || code == 402 || code == 404 ? 400 : 502;
                throw new ApiException(status, message.isBlank() ? "Stripe request failed" : "Stripe: " + message);
            }
            return json;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(502, "Stripe unavailable");
        }
    }

    private static String formBody(Map<String, String> fields) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            if (sb.length() > 0) sb.append('&');
            sb.append(encode(entry.getKey())).append('=').append(encode(entry.getValue()));
        }
        return sb.toString();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private void verifySignature(String payload, String header, String secret) {
        long timestamp = 0;
        String v1 = null;
        for (String part : header.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length != 2) continue;
            if ("t".equals(kv[0])) {
                try {
                    timestamp = Long.parseLong(kv[1]);
                } catch (NumberFormatException ignored) {
                    // fall through to invalid signature
                }
            } else if ("v1".equals(kv[0])) {
                v1 = kv[1];
            }
        }
        if (v1 == null) {
            throw new ApiException(400, "Invalid Stripe signature");
        }
        String signed = timestamp + "." + payload;
        String expected = hmacSha256(secret, signed);
        if (!constantTimeEquals(expected, v1)) {
            throw new ApiException(400, "Invalid Stripe signature");
        }
    }

    private static String hmacSha256(String secret, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new ApiException(500, "Signature check failed");
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) return false;
        int result = 0;
        for (int i = 0; i < a.length(); i++) {
            result |= a.charAt(i) ^ b.charAt(i);
        }
        return result == 0;
    }

    private static String secretKey() {
        return Env.get("STRIPE_SECRET_KEY", "").trim();
    }

    private static String webhookSecret() {
        return Env.get("STRIPE_WEBHOOK_SECRET", "").trim();
    }

    private static @Nullable String nullIfBlank(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}