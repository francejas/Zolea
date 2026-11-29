package com.zolea.backend.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lo que se le arma a Gemini, sin llamarlo (GH-69): no hay clave en las pruebas y no se le pega a la
 * red. La prueba con la clave de verdad se hace a mano (ver el README).
 */
@DisplayName("GeminiAssistant — lo que se manda y cuándo se reintenta, sin red")
class GeminiAssistantTest {

    private static final String MODEL = "gemini-3.5-flash-lite";

    @Test
    @DisplayName("sin clave no hace nada: las dos funciones devuelven vacío sin llamar")
    void withoutKey_disabled() {
        GeminiAssistant assistant = new GeminiAssistant(true, "", MODEL, "v1");

        assertThat(assistant.isEnabled()).isFalse();
        assertThat(assistant.summarizeReviews(List.of(new ReviewForSummary(5, "Lindo")))).isEmpty();
        assertThat(assistant.interpretSearch("carpa", LocalDate.of(2026, 1, 10), List.of())).isEmpty();
    }

    @Test
    @DisplayName("apagada con zolea.ai.enabled=false no hace nada aunque haya clave")
    void switchedOff_disabled() {
        GeminiAssistant assistant = new GeminiAssistant(false, "una-clave", MODEL, "v1");

        assertThat(assistant.isEnabled()).isFalse();
        assertThat(assistant.summarizeReviews(List.of(new ReviewForSummary(5, "Lindo")))).isEmpty();
    }

    @Test
    @DisplayName("con clave arma el cliente sin conectarse")
    void withKey_buildsClient() {
        GeminiAssistant assistant = new GeminiAssistant(true, "clave-de-prueba", MODEL, "v1");

        assertThat(assistant.isEnabled()).isTrue();
        assistant.close();
    }

    @Test
    @DisplayName("el pedido del resumen lleva solo el puntaje y el comentario, en una línea cada uno")
    void summaryPrompt_onlyRatingAndComment() {
        String prompt = GeminiAssistant.summaryPrompt(List.of(
                new ReviewForSummary(5, "Muy limpio.\nVolvemos seguro."),
                new ReviewForSummary(2, "  El baño, un desastre. ")));

        assertThat(prompt).endsWith("- 5/5: Muy limpio. Volvemos seguro.\n- 2/5: El baño, un desastre.");
    }

    @Test
    @DisplayName("el pedido de la búsqueda lleva el día de hoy con su nombre, el catálogo y la frase")
    void searchPrompt_hasTodayAndCatalog() {
        String prompt = GeminiAssistant.searchPrompt("  carpa el finde ", LocalDate.of(2026, 1, 10),
                List.of(new AmenityOption(1L, "Pileta"), new AmenityOption(2L, "Wi-Fi")));

        assertThat(prompt)
                .contains("Hoy es sábado 2026-01-10.")
                .contains("1: Pileta\n2: Wi-Fi")
                .endsWith("Frase: carpa el finde");
    }

    @Test
    @DisplayName("la respuesta de la búsqueda se lee del JSON; si no se entiende, es como no responder")
    void parseSearch() {
        assertThat(GeminiAssistant.parseSearch("""
                {"q": "Pinamar", "from": "2026-01-17", "to": "2026-01-18", "type": "TENT",
                 "maxPrice": 25000, "amenityIds": [1, 3], "minRating": null}"""))
                .contains(new InterpretedSearch("Pinamar", "2026-01-17", "2026-01-18", "TENT",
                        new BigDecimal("25000"), List.of(1L, 3L), null));
        assertThat(GeminiAssistant.parseSearch("no es JSON")).isEmpty();
    }

    @Test
    @DisplayName("el esquema pide todas las claves de los filtros")
    void searchSchema_requiresEveryFilter() {
        assertThat(GeminiAssistant.SEARCH_SCHEMA.required().orElseThrow())
                .containsExactly("q", "from", "to", "type", "maxPrice", "amenityIds", "minRating");
    }

    @Test
    @DisplayName("se reintenta un 503 y un 429 por minuto; el 429 del cupo del día y los demás errores, no")
    void retryPolicy() {
        assertThat(GeminiAssistant.isRetryable(503, "The model is overloaded.")).isTrue();
        assertThat(GeminiAssistant.isRetryable(429,
                "Quota exceeded for quota metric 'GenerateRequestsPerMinutePerProjectPerModel-FreeTier'")).isTrue();
        assertThat(GeminiAssistant.isRetryable(429,
                "Quota exceeded for quota metric 'GenerateRequestsPerDayPerProjectPerModel-FreeTier'")).isFalse();
        assertThat(GeminiAssistant.isRetryable(400, "Invalid argument")).isFalse();
        assertThat(GeminiAssistant.isRetryable(403, "API key not valid")).isFalse();
    }
}
