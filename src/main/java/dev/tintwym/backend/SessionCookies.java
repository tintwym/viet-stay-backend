package dev.tintwym.backend;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.Nullable;

/** HttpOnly guest session cookie — used by the web app; mobile keeps Bearer tokens. */
final class SessionCookies {
    static final String GUEST_COOKIE = "anviet_session";
    private static final int GUEST_MAX_AGE_SECONDS = 30 * 24 * 60 * 60;

    private SessionCookies() {}

    static void writeGuest(HttpServletResponse response, String token) {
        boolean secure = secureCookies();
        String sameSite = sameSiteAttribute(secure);
        response.addHeader(
            "Set-Cookie",
            GUEST_COOKIE + "=" + token
                + "; Path=/; Max-Age=" + GUEST_MAX_AGE_SECONDS
                + "; HttpOnly; SameSite=" + sameSite
                + (secure || "None".equalsIgnoreCase(sameSite) ? "; Secure" : "")
        );
    }

    static void clearGuest(HttpServletResponse response) {
        boolean secure = secureCookies();
        String sameSite = sameSiteAttribute(secure);
        response.addHeader(
            "Set-Cookie",
            GUEST_COOKIE + "=; Path=/; Max-Age=0; HttpOnly; SameSite=" + sameSite
                + (secure || "None".equalsIgnoreCase(sameSite) ? "; Secure" : "")
        );
    }

    static @Nullable String readGuest(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) {
            if (GUEST_COOKIE.equals(cookie.getName())) {
                String value = cookie.getValue();
                return value == null || value.isBlank() ? null : value.trim();
            }
        }
        return null;
    }

    /**
     * Cross-origin guest site (e.g. Vercel) → API (Render) needs SameSite=None; Secure.
     * Localhost same-site can use Lax. Override with SESSION_COOKIE_SAMESITE.
     */
    private static String sameSiteAttribute(boolean secure) {
        String configured = Env.get("SESSION_COOKIE_SAMESITE", "").trim();
        if (!configured.isBlank()) return configured;
        return secure ? "None" : "Lax";
    }

    private static boolean secureCookies() {
        return "true".equalsIgnoreCase(Env.get("TRUST_PROXY", "false").trim())
            || "true".equalsIgnoreCase(Env.get("SECURE_COOKIES", "").trim());
    }
}
