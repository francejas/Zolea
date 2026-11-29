package com.zolea.backend.ai;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * La IA, vista desde la aplicación.
 *
 * <p>Como {@link com.zolea.backend.payments.PaymentGateway}, los nombres no mencionan al proveedor:
 * lo que la aplicación necesita es resumir y entender una frase, no hacerlo <em>con Gemini</em>. El
 * proveedor concreto vive en {@link GeminiAssistant}.
 *
 * <p>Ninguna operación tira excepciones: ante cualquier problema —sin clave, la IA apagada, la
 * cuota agotada, el proveedor caído o una respuesta que no se entiende— devuelven vacío, y quien
 * llama decide qué hacer sin ella.
 */
public interface AiAssistant {

    /**
     * Dos o tres frases con lo que destacan y lo que critican las reseñas de un balneario.
     *
     * @param reviews el puntaje y el comentario de cada reseña; sin autor, a propósito.
     * @return vacío si no se pudo generar.
     */
    Optional<String> summarizeReviews(List<ReviewForSummary> reviews);

    /**
     * Los filtros de la búsqueda que pide una frase como «carpa en Mar del Plata el finde que
     * viene, con pileta». Lo que devuelve no está validado: lo revisa quien llama.
     *
     * @param text      la frase, tal como la escribió la persona.
     * @param today     el día de hoy en Buenos Aires: sin él, «el finde que viene» no se resuelve.
     * @param amenities el catálogo de servicios, para que los nombre por su id.
     * @return vacío si no se pudo interpretar.
     */
    Optional<InterpretedSearch> interpretSearch(String text, LocalDate today, List<AmenityOption> amenities);
}
