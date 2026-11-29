package dev.tintwym.backend;

final class Env {
    private Env() {}

    static String get(String key) {
        return get(key, "");
    }

    static String get(String key, String fallback) {
        String property = System.getProperty(key);
        if (property != null && !property.isBlank()) {
            return property;
        }
        String env = System.getenv(key);
        if (env != null && !env.isBlank()) {
            return env;
        }
        return fallback;
    }
}
