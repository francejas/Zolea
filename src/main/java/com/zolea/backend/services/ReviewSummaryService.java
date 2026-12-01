package com.zolea.backend.services;

import com.zolea.backend.ai.AiAssistant;
import com.zolea.backend.ai.ReviewForSummary;
import com.zolea.backend.repositories.ResortRepository;
import com.zolea.backend.repositories.ReviewRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

/**
 * «Lo que dicen los clientes» (GH-69): el resumen automático de las reseñas de un balneario.
 *
 * <p>Se genera <b>después</b> de guardar la reseña, en otro hilo y recién cuando la transacción se
 * confirmó: calificar no espera a la IA ni falla por ella, y el resumen ya incluye la reseña nueva.
 * Queda guardado en el balneario, así que ver la Ficha no le pide nada a la IA.
 *
 * <p>Si la IA no responde (sin clave, apagada, sin cuota), queda el último resumen bueno.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReviewSummaryService {

    /** Cuántas reseñas, las más nuevas, entran en el resumen: mantiene acotado cada pedido. */
    static final int MAX_REVIEWS = 50;

    /** El largo máximo que se guarda. Lo normal son dos o tres frases; esto corta una respuesta rara. */
    static final int MAX_LENGTH = 1_000;

    private final ReviewRepository reviewRepository;
    private final ResortRepository resortRepository;
    private final AiAssistant ai;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onReviewSaved(ReviewSavedEvent event) {
        refresh(event.resortId());
    }

    /**
     * Vuelve a generar el resumen del balneario con sus reseñas que tienen comentario. Sin ninguna,
     * no hay nada que resumir y el resumen queda vacío. Nunca tira una excepción: corre aparte y no
     * tiene a quién avisarle.
     */
    public void refresh(Long resortId) {
        try {
            List<ReviewForSummary> reviews =
                    reviewRepository.findForSummary(resortId, PageRequest.of(0, MAX_REVIEWS));
            if (reviews.isEmpty()) {
                resortRepository.updateReviewSummary(resortId, null);
                return;
            }
            ai.summarizeReviews(reviews)
                    .filter(summary -> !summary.isBlank())
                    .ifPresent(summary -> resortRepository.updateReviewSummary(resortId, cut(summary)));
        } catch (RuntimeException e) {
            log.warn("No se pudo actualizar el resumen de las reseñas del balneario {}", resortId, e);
        }
    }

    private static String cut(String summary) {
        String text = summary.strip();
        return text.length() <= MAX_LENGTH ? text : text.substring(0, MAX_LENGTH).strip();
    }
}
