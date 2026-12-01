package com.zolea.backend.support;

import com.zolea.backend.ai.AiAssistant;
import com.zolea.backend.ai.AmenityOption;
import com.zolea.backend.ai.InterpretedSearch;
import com.zolea.backend.ai.ReviewForSummary;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * La IA de mentira (GH-69): responde lo que la prueba le dice y anota lo que le pidieron, sin red.
 * Sin respuesta cargada, devuelve vacío, que es lo que hace la de verdad sin clave, sin cuota (429)
 * o con Gemini caído.
 *
 * <p>La importa {@link IntegrationTest}, así que está en todas las pruebas de integración. Es la
 * misma instancia para todas las que comparten el contexto: las que la usan llaman a
 * {@link #reset()} antes de empezar.
 */
public class FakeAiAssistant implements AiAssistant {

    /** Las reseñas de cada pedido de resumen, en orden. */
    public final List<List<ReviewForSummary>> summaryRequests = new CopyOnWriteArrayList<>();

    /** Cada pedido de búsqueda, en orden. */
    public final List<SearchRequest> searchRequests = new CopyOnWriteArrayList<>();

    private volatile String summary;
    private volatile InterpretedSearch search;

    public record SearchRequest(String text, LocalDate today, List<AmenityOption> amenities) {
    }

    /** Sin respuestas cargadas y sin pedidos anotados: la IA no responde. */
    public void reset() {
        summaryRequests.clear();
        searchRequests.clear();
        summary = null;
        search = null;
    }

    public void willSummarize(String summary) {
        this.summary = summary;
    }

    public void willInterpret(InterpretedSearch search) {
        this.search = search;
    }

    @Override
    public Optional<String> summarizeReviews(List<ReviewForSummary> reviews) {
        summaryRequests.add(List.copyOf(reviews));
        return Optional.ofNullable(summary);
    }

    @Override
    public Optional<InterpretedSearch> interpretSearch(String text, LocalDate today, List<AmenityOption> amenities) {
        searchRequests.add(new SearchRequest(text, today, List.copyOf(amenities)));
        return Optional.ofNullable(search);
    }

    @TestConfiguration
    public static class Config {
        @Bean
        @Primary
        FakeAiAssistant fakeAiAssistant() {
            return new FakeAiAssistant();
        }
    }
}
