package com.zolea.backend.mail;

import java.util.List;

/**
 * Un email listo para salir: el HTML y su versión en texto, con las imágenes que el HTML muestra
 * incrustadas (los QR), cada una por su {@code cid}.
 *
 * @param to      la casilla de destino.
 * @param subject el asunto.
 * @param html    el cuerpo en HTML; las imágenes se nombran {@code cid:<contentId>}.
 * @param text    el mismo contenido en texto, para los programas que no muestran HTML.
 * @param images  las imágenes incrustadas; vacía si no hay.
 */
public record EmailMessage(String to, String subject, String html, String text, List<InlineImage> images) {

    public EmailMessage {
        images = images == null ? List.of() : List.copyOf(images);
    }

    /** Una imagen dentro del email: el HTML la muestra con {@code <img src="cid:contentId">}. */
    public record InlineImage(String contentId, byte[] bytes, String contentType) {
    }
}
