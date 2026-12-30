package dev.tintwym.backend;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RootController {
    /** Render's default health check hits `/`. Keep this cheap and always 200. */
    @GetMapping("/")
    public Map<String, Object> root() {
        return Map.of("ok", true, "service", "an-viet-api");
    }
}
