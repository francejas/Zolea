package com.zolea.backend.services;

/**
 * Se creó o se editó una reseña de ese balneario: hay que volver a generar su resumen (GH-69).
 *
 * @param resortId el balneario de la reseña.
 */
public record ReviewSavedEvent(Long resortId) {
}
