package com.zolea.backend.ai;

import java.math.BigDecimal;
import java.util.List;

/**
 * Los filtros que la IA sacó de una frase, <b>sin validar</b>: las fechas y el tipo llegan como
 * texto porque pueden venir mal escritos, y un servicio puede no existir. Los revisa
 * {@link com.zolea.backend.services.SearchInterpretService} antes de devolverlos.
 *
 * @param q          el balneario o la ciudad.
 * @param from       el primer día, AAAA-MM-DD.
 * @param to         el último día, incluido, AAAA-MM-DD.
 * @param type       {@code TENT} o {@code UMBRELLA}.
 * @param maxPrice   el precio diario máximo.
 * @param amenityIds los servicios pedidos, por id.
 * @param minRating  el promedio mínimo de las reseñas, de 1 a 5.
 */
public record InterpretedSearch(
        String q,
        String from,
        String to,
        String type,
        BigDecimal maxPrice,
        List<Long> amenityIds,
        BigDecimal minRating
) {
}
