package com.zolea.backend.ai;

import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.types.Content;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.Part;
import com.google.genai.types.Schema;
import com.google.genai.types.Type;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * La implementación de {@link AiAssistant} contra Gemini, con el SDK oficial
 * ({@code com.google.genai:google-genai}).
 *
 * <p>Es el único archivo del proyecto que sabe que la IA es Gemini. Se configura con:
 * <ul>
 *   <li>{@code GEMINI_API_KEY}, en el {@code .env}. Vacía, la IA no hace nada.</li>
 *   <li>{@code zolea.ai.enabled}: en {@code false} la apaga aunque haya clave (por ejemplo, en una
 *       demo).</li>
 *   <li>{@code zolea.ai.model}: el nombre del modelo, sin alias {@code -latest}, porque los
 *       modelos cambian de nombre cada pocos meses.</li>
 *   <li>{@code zolea.ai.api-version}: la versión de la API; si el modelo o la salida con esquema
 *       no anduvieran en {@code v1}, se pasa a {@code v1beta} sin tocar el código.</li>
 * </ul>
 *
 * <p><b>Límites del nivel gratuito.</b> Google no los publica: rondan los 15 pedidos por minuto y los
 * 500 por día. Al pasarse, la API responde 429; sobrecargada, 503. Ante esos dos hay un tiempo de
 * espera corto y un solo reintento, salvo que el 429 sea por el cupo del día: ese no vuelve hasta
 * las 05:00 de Argentina y reintentar solo gasta tiempo.
 *
 * <p><b>Nada de datos personales.</b> En el nivel gratuito Google usa lo que se le manda y puede
 * leerlo una persona. Además, cada pedido va con {@code store(false)}: le pide a Google que no lo
 * guarde en los registros del proyecto.
 */
@Slf4j
@Service
public class GeminiAssistant implements AiAssistant {

    /** Cuánto se espera cada respuesta. La búsqueda la espera alguien mirando la pantalla. */
    private static final int TIMEOUT_MS = 10_000;

    /** El primer intento y un reintento, solo ante un 503 o un 429 que no sea el cupo del día. */
    private static final int ATTEMPTS = 2;
    private static final long RETRY_WAIT_MS = 1_500;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final Locale ARGENTINA = Locale.of("es", "AR");

    static final String SUMMARY_INSTRUCTIONS = """
            Resumís las reseñas de un balneario de la costa argentina para quien está por reservar.
            Escribí dos o tres frases en español rioplatense, de «vos» si hace falta: qué destacan los \
            clientes y qué critican. Solo lo que dicen las reseñas, sin inventar nada. No nombres a \
            ninguna persona, no cites reseñas textuales y no uses listas, títulos ni formato: solo texto.""";

    static final String SEARCH_INSTRUCTIONS = """
            Convertís la frase de alguien que busca lugar en un balneario de la costa argentina en los \
            filtros de una búsqueda. Respondé solo con el JSON del esquema, con todas las claves.
            - q: la ciudad, la localidad o el nombre del balneario, bien escrito (por ejemplo «Mar del \
            Plata»). null si no nombra ninguno.
            - from y to: el primer y el último día, AAAA-MM-DD, los dos o ninguno. Resolvé las fechas \
            relativas («mañana», «el finde que viene», «del 3 al 5 de enero») con la fecha de hoy que viene \
            en el pedido. El finde es sábado y domingo. Un solo día: from y to iguales. Nunca un día \
            anterior a hoy. null si no habla de fechas.
            - type: TENT si pide carpa, UMBRELLA si pide sombrilla. null si no dice o si le sirven las dos.
            - maxPrice: el precio máximo por día, en pesos, solo el número. null si no lo dice.
            - amenityIds: los id del catálogo de los servicios que pide, solo de la lista que viene en \
            el pedido. Vacío si no pide ninguno.
            - minRating: el promedio mínimo de las reseñas, de 1 a 5, si pide un lugar bien calificado \
            («bien puntuado» es 4). null si no lo dice.
            No agregues filtros que la frase no pide.""";

    /** El esquema de la respuesta de la búsqueda: cada clave puede venir en null. */
    static final Schema SEARCH_SCHEMA = searchSchema();

    private final String model;

    /** Null cuando la IA está apagada o no hay clave: cada operación devuelve vacío sin llamar. */
    private final Client client;

    public GeminiAssistant(@Value("${zolea.ai.enabled:true}") boolean enabled,
                           @Value("${GEMINI_API_KEY:}") String apiKey,
                           @Value("${zolea.ai.model:gemini-3.5-flash-lite}") String model,
                           @Value("${zolea.ai.api-version:v1}") String apiVersion) {
        this.model = model;
        if (!enabled || apiKey == null || apiKey.isBlank()) {
            log.info("La IA está apagada{}: la Ficha no muestra resumen nuevo y la búsqueda con una "
                    + "frase responde 503.", enabled ? " (no hay GEMINI_API_KEY)" : " (zolea.ai.enabled=false)");
            this.client = null;
            return;
        }
        this.client = Client.builder()
                .apiKey(apiKey)
                .httpOptions(HttpOptions.builder()
                        .apiVersion(apiVersion)
                        .timeout(TIMEOUT_MS)
                        .build())
                .build();
    }

    /** Si hay con qué llamar a Gemini. */
    boolean isEnabled() {
        return client != null;
    }

    @PreDestroy
    void close() {
        if (client != null) {
            client.close();
        }
    }

    @Override
    public Optional<String> summarizeReviews(List<ReviewForSummary> reviews) {
        if (client == null || reviews.isEmpty()) {
            return Optional.empty();
        }
        GenerateContentConfig config = GenerateContentConfig.builder()
                .systemInstruction(Content.fromParts(Part.fromText(SUMMARY_INSTRUCTIONS)))
                .temperature(0.3f)
                .store(false)
                .build();
        return generate(summaryPrompt(reviews), config).map(String::strip);
    }

    @Override
    public Optional<InterpretedSearch> interpretSearch(String text, LocalDate today,
                                                       List<AmenityOption> amenities) {
        if (client == null) {
            return Optional.empty();
        }
        GenerateContentConfig config = GenerateContentConfig.builder()
                .systemInstruction(Content.fromParts(Part.fromText(SEARCH_INSTRUCTIONS)))
                .responseMimeType("application/json")
                .responseSchema(SEARCH_SCHEMA)
                .temperature(0f)
                .store(false)
                .build();
        return generate(searchPrompt(text, today, amenities), config).flatMap(GeminiAssistant::parseSearch);
    }

    /** Lo que se manda para el resumen: el puntaje y el comentario de cada reseña, una por línea. */
    static String summaryPrompt(List<ReviewForSummary> reviews) {
        return "Reseñas del balneario, una por línea, con su puntaje de 1 a 5:\n"
                + reviews.stream()
                .map(r -> "- " + r.rating() + "/5: " + r.comment().replaceAll("\\s+", " ").strip())
                .collect(Collectors.joining("\n"));
    }

    /** Lo que se manda para la búsqueda: hoy, el catálogo de servicios y la frase. */
    static String searchPrompt(String text, LocalDate today, List<AmenityOption> amenities) {
        String catalog = amenities.isEmpty() ? "(no hay servicios cargados)"
                : amenities.stream().map(a -> a.id() + ": " + a.name()).collect(Collectors.joining("\n"));
        return "Hoy es " + today.getDayOfWeek().getDisplayName(TextStyle.FULL, ARGENTINA) + " " + today + ".\n"
                + "Catálogo de servicios (id: nombre):\n" + catalog + "\n"
                + "Frase: " + text.strip();
    }

    /** La respuesta de la búsqueda. Si no se entiende, es como si no hubiera respondido. */
    static Optional<InterpretedSearch> parseSearch(String json) {
        try {
            return Optional.ofNullable(JSON.readValue(json, InterpretedSearch.class));
        } catch (RuntimeException e) {
            log.warn("Gemini devolvió una búsqueda que no se puede leer: {}", e.toString());
            return Optional.empty();
        }
    }

    /**
     * Un pedido a Gemini, con un reintento ante un 503 o un 429 que no sea el cupo del día. Ante
     * cualquier problema devuelve vacío: quien llama sigue sin IA.
     */
    private Optional<String> generate(String prompt, GenerateContentConfig config) {
        for (int attempt = 1; ; attempt++) {
            try {
                String text = client.models.generateContent(model, prompt, config).text();
                return Optional.ofNullable(text).filter(t -> !t.isBlank());
            } catch (ApiException e) {
                if (attempt < ATTEMPTS && isRetryable(e.code(), e.message())) {
                    if (!waitBeforeRetry()) {
                        return Optional.empty();
                    }
                    continue;
                }
                log.warn("Gemini respondió {} {}: {}", e.code(), e.status(), e.message());
                return Optional.empty();
            } catch (RuntimeException e) {
                log.warn("No se pudo consultar a Gemini: {}", e.toString());
                return Optional.empty();
            }
        }
    }

    /**
     * Si vale la pena reintentar: un 503 (sobrecargado) o un 429 por minuto. El 429 del cupo del día
     * no: Google lo marca con un {@code quotaId} que dice «PerDay».
     */
    static boolean isRetryable(int code, String message) {
        if (code == 503) {
            return true;
        }
        return code == 429 && !isDailyQuota(message);
    }

    static boolean isDailyQuota(String message) {
        String text = message == null ? "" : message.toLowerCase(Locale.ROOT);
        return text.contains("perday") || text.contains("per day");
    }

    private static boolean waitBeforeRetry() {
        try {
            Thread.sleep(RETRY_WAIT_MS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static Schema searchSchema() {
        Map<String, Schema> properties = new LinkedHashMap<>();
        properties.put("q", nullable(Type.Known.STRING, "La ciudad, la localidad o el balneario"));
        properties.put("from", nullable(Type.Known.STRING, "El primer día, AAAA-MM-DD"));
        properties.put("to", nullable(Type.Known.STRING, "El último día, incluido, AAAA-MM-DD"));
        properties.put("type", Schema.builder().type(Type.Known.STRING).nullable(true)
                .enum_(List.of("TENT", "UMBRELLA")).description("Carpa o sombrilla").build());
        properties.put("maxPrice", nullable(Type.Known.NUMBER, "El precio máximo por día, en pesos"));
        properties.put("amenityIds", Schema.builder().type(Type.Known.ARRAY)
                .items(Schema.builder().type(Type.Known.INTEGER).build())
                .description("Los id de los servicios pedidos, del catálogo").build());
        properties.put("minRating", nullable(Type.Known.NUMBER, "El promedio mínimo de las reseñas, de 1 a 5"));
        return Schema.builder()
                .type(Type.Known.OBJECT)
                .properties(properties)
                .required(List.copyOf(properties.keySet()))
                .build();
    }

    private static Schema nullable(Type.Known type, String description) {
        return Schema.builder().type(type).nullable(true).description(description).build();
    }
}
