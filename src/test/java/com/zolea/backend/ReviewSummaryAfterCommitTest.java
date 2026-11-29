package com.zolea.backend;

import com.zolea.backend.dtos.review.ReviewRequest;
import com.zolea.backend.models.Booking;
import com.zolea.backend.models.Resort;
import com.zolea.backend.models.Status;
import com.zolea.backend.repositories.ReviewRepository;
import com.zolea.backend.services.ReviewService;
import com.zolea.backend.support.FakeAiAssistant;
import com.zolea.backend.support.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El resumen de las reseñas se genera de verdad después de calificar y de editar (GH-69): cuando la
 * reseña ya se confirmó en la base, en otro hilo, sin demorar ni hacer fallar la reseña.
 *
 * <p>No corre dentro de la transacción de {@link IntegrationTest}, que se revierte y nunca llega a
 * confirmar: sin confirmación no hay aviso. Por eso lo que arma queda en la base y se borra al
 * terminar, como en {@link ConcurrentBookingTest}.
 */
@Import(FakeAiAssistant.Config.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Resumen de las reseñas — se genera después de confirmar la reseña")
class ReviewSummaryAfterCommitTest extends IntegrationTest {

    /** Lo que se espera, como máximo, a que el otro hilo guarde el resumen. */
    private static final long WAIT_MS = 5_000;

    @Autowired private ReviewService reviewService;
    @Autowired private ReviewRepository reviewRepository;
    @Autowired private FakeAiAssistant ai;

    private Resort resort;
    private Booking booking;

    @BeforeEach
    void setUp() {
        ai.reset();
        resort = aResort();
        booking = aBooking(aClient(), aUnitIn(resort, 10_000.0),
                today().minusDays(3), today().minusDays(1), Status.CONFIRMED, now().minusDays(30));
    }

    @AfterEach
    void cleanUp() {
        reviewRepository.deleteAll();
        bookingRepository.deleteAll();
        rentalUnitRepository.deleteAll();
        clientRepository.deleteAll();
        resortRepository.deleteAll();
    }

    private String summary() {
        return resortRepository.findById(resort.getIdResort()).orElseThrow().getReviewSummary();
    }

    /** Espera a que se cumpla, o a que pase el plazo. */
    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long until = System.currentTimeMillis() + WAIT_MS;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < until) {
            Thread.sleep(50);
        }
    }

    @Test
    @DisplayName("al calificar, el resumen queda guardado en el balneario")
    void review_generatesSummary() throws InterruptedException {
        ai.willSummarize("Destacan la limpieza.");

        reviewService.review(booking.getId(), new ReviewRequest(5, "Todo impecable."));

        waitUntil(() -> summary() != null);
        assertThat(summary()).isEqualTo("Destacan la limpieza.");
    }

    @Test
    @DisplayName("al editar, el resumen se vuelve a generar con el comentario nuevo")
    void update_regeneratesSummary() throws InterruptedException {
        ai.willSummarize("El primero.");
        reviewService.review(booking.getId(), new ReviewRequest(2, "Sucio."));
        waitUntil(() -> summary() != null);
        assertThat(summary()).isEqualTo("El primero.");

        ai.willSummarize("El segundo.");
        reviewService.update(booking.getId(), new ReviewRequest(4, "Lo limpiaron enseguida."));

        waitUntil(() -> "El segundo.".equals(summary()));
        assertThat(summary()).isEqualTo("El segundo.");
        assertThat(ai.summaryRequests.getLast()).extracting("comment").containsExactly("Lo limpiaron enseguida.");
    }

    @Test
    @DisplayName("si la IA no responde (por ejemplo, un 429), la reseña se guarda igual y no hay resumen")
    void aiFails_reviewIsSaved() throws InterruptedException {
        reviewService.review(booking.getId(), new ReviewRequest(5, "Todo impecable."));

        assertThat(reviewRepository.findByBookingId(booking.getId())).isPresent();
        waitUntil(() -> !ai.summaryRequests.isEmpty());
        assertThat(ai.summaryRequests).hasSize(1);
        assertThat(summary()).isNull();
    }
}
