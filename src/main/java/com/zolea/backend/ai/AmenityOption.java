package com.zolea.backend.ai;

/**
 * Un servicio del catálogo, como se le muestra a la IA para que interprete una búsqueda.
 *
 * @param id   el {@code idAmenity}.
 * @param name el nombre, como «Pileta».
 */
public record AmenityOption(Long id, String name) {
}
