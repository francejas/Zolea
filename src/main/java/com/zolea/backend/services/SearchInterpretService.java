package com.zolea.backend.services;

import com.zolea.backend.ai.AiAssistant;
import com.zolea.backend.ai.AmenityOption;
import com.zolea.backend.ai.InterpretedSearch;
import com.zolea.backend.dtos.resort.SearchInterpretResponse;
import com.zolea.backend.exceptions.ai.AiUnavailableException;
import com.zolea.backend.models.Amenity;
import com.zolea.backend.models.UnitType;
import com.zolea.backend.repositories.AmenityRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * La búsqueda con una frase de la Portada (GH-69): «carpa en Mar del Plata el finde que viene, con
 * pileta» se convierte en los filtros de la búsqueda que ya existe.
 *
 * <p>La IA propone y este servicio revisa cada valor: fechas que existen, las dos o ninguna, en
 * orden y desde hoy; un tipo de unidad que existe; un precio y un puntaje con sentido; servicios
 * que están en el catálogo. Lo que no pasa se descarta y el resto se devuelve igual.
 *
 * <p>Las frases repetidas no vuelven a la IA: la respuesta queda en memoria junto con el día en que
 * se pidió, porque «el finde que viene» cambia con la fecha. El nivel gratuito tiene pocos pedidos
 * por día.
 *
 * <p>No es transaccional a propósito: la consulta del catálogo es una sola, y una transacción
 * dejaría tomada una conexión a la base mientras se espera a la IA.
 */
@Service
@RequiredArgsConstructor
public class SearchInterpretService {

    static final String UNAVAILABLE =
            "La búsqueda con una frase no está disponible ahora. Usá los filtros de abajo.";

    /** Cuántas frases se recuerdan. Pasado eso, se olvida la que se usó hace más tiempo. */
    private static final int CACHE_SIZE = 200;

    /** El texto más largo que se acepta como balneario o ciudad. */
    private static final int MAX_QUERY = 100;

    private final AiAssistant ai;
    private final AmenityRepository amenityRepository;
    private final Clock clock;

    private final Map<CacheKey, InterpretedSearch> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<CacheKey, InterpretedSearch> eldest) {
                    return size() > CACHE_SIZE;
                }
            });

    private record CacheKey(String text, LocalDate today) {
    }

    /**
     * Los filtros de esa frase, ya revisados.
     *
     * @throws AiUnavailableException si la IA no respondió: sin clave, apagada, sin cuota o caída.
     */
    public SearchInterpretResponse interpret(String text) {
        LocalDate today = LocalDate.now(clock);
        List<Amenity> catalog = amenityRepository.findAll();
        CacheKey key = new CacheKey(normalize(text), today);

        InterpretedSearch raw = cache.get(key);
        if (raw == null) {
            List<AmenityOption> options = catalog.stream()
                    .map(a -> new AmenityOption(a.getIdAmenity(), a.getName()))
                    .toList();
            raw = ai.interpretSearch(text.strip(), today, options)
                    .orElseThrow(() -> new AiUnavailableException(UNAVAILABLE));
            cache.put(key, raw);
        }
        Set<Long> catalogIds = catalog.stream().map(Amenity::getIdAmenity).collect(Collectors.toSet());
        return validated(raw, today, catalogIds);
    }

    private static SearchInterpretResponse validated(InterpretedSearch raw, LocalDate today, Set<Long> catalogIds) {
        LocalDate from = parse(raw.from());
        LocalDate to = parse(raw.to());
        // Las dos o ninguna, en orden y desde hoy, como pide GET /api/resorts.
        if (from == null || to == null || from.isBefore(today) || to.isBefore(from)) {
            from = null;
            to = null;
        }
        List<Long> amenityIds = raw.amenityIds() == null ? List.of()
                : raw.amenityIds().stream()
                .filter(Objects::nonNull)
                .filter(catalogIds::contains)
                .distinct()
                .sorted()
                .toList();
        return new SearchInterpretResponse(query(raw.q()), from, to, type(raw.type()), price(raw.maxPrice()),
                amenityIds, rating(raw.minRating()));
    }

    private static String query(String q) {
        if (q == null || q.isBlank()) {
            return null;
        }
        String text = q.strip();
        return text.length() > MAX_QUERY ? null : text;
    }

    private static LocalDate parse(String date) {
        if (date == null || date.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(date.strip());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static UnitType type(String type) {
        if (type == null) {
            return null;
        }
        try {
            return UnitType.valueOf(type.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** En pesos enteros, como lo carga el filtro de la Portada. */
    private static BigDecimal price(BigDecimal maxPrice) {
        if (maxPrice == null) {
            return null;
        }
        BigDecimal rounded = maxPrice.setScale(0, RoundingMode.HALF_UP);
        return rounded.signum() > 0 ? rounded : null;
    }

    private static BigDecimal rating(BigDecimal minRating) {
        if (minRating == null || minRating.compareTo(BigDecimal.ONE) < 0
                || minRating.compareTo(BigDecimal.valueOf(5)) > 0) {
            return null;
        }
        return minRating.setScale(1, RoundingMode.HALF_UP);
    }

    /** Sin mayúsculas ni espacios de más: «Carpa  en Pinamar» y «carpa en pinamar» son la misma frase. */
    private static String normalize(String text) {
        return text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
