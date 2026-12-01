package com.zolea.backend.ai;

/**
 * Lo que se manda de cada reseña para el resumen: el puntaje y el comentario. No tiene el autor ni
 * la fecha, y es a propósito: no hay forma de mandarle a la IA quién la escribió.
 *
 * @param rating  de 1 a 5.
 * @param comment lo que escribió el cliente.
 */
public record ReviewForSummary(int rating, String comment) {
}
