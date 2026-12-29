package dev.tintwym.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FaqAssistantTest {
    @Test
    void fallbackAnswersVisaInBurmese() {
        FaqResponse response = GeminiFaqAssistant.fallback("my", "ဗီဇာ လိုလား");
        assertEquals("/travel-tips", response.href());
        assertTrue(response.answer().contains("e-visa"));
    }

    @Test
    void fallbackSendsTripPlanningToPlanPage() {
        FaqResponse response = GeminiFaqAssistant.fallback("en", "Can you plan a 4 day itinerary?");
        assertEquals("/plan", response.href());
    }
}
