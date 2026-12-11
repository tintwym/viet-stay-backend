package dev.tintwym.backend;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class RateLimiter {
    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    /** Clears all buckets — used by integration tests that share one Spring context. */
    public void clear() {
        hits.clear();
    }

    /** Throws 429 once {@code key} has made {@code limit} calls inside {@code windowMillis}. */
    public void check(String key, int limit, long windowMillis) {
        long now = System.currentTimeMillis();
        Deque<Long> window = hits.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (window) {
            while (!window.isEmpty() && now - window.peekFirst() > windowMillis) {
                window.pollFirst();
            }
            if (window.size() >= limit) {
                throw new ApiException(429, "Too many requests. Please try again later.");
            }
            window.addLast(now);
        }
        if (hits.size() > 10_000) {
            hits.entrySet().removeIf(entry -> {
                synchronized (entry.getValue()) {
                    Long last = entry.getValue().peekLast();
                    return last == null || now - last > windowMillis;
                }
            });
        }
    }
}
