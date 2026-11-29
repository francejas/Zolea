package com.zolea.backend;

import com.zolea.backend.ai.ReviewForSummary;
import com.zolea.backend.models.Booking;
import com.zolea.backend.models.Client;
import com.zolea.backend.models.Resort;
import com.zolea.backend.models.Review;
import com.zolea.backend.models.Status;
import com.zolea.backend.repositories.ReviewRepository;
import com.zolea.backend.security.JwtUtil;
import com.zolea.backend.security.UserPrincipal;
import com.zolea.backend.services.ReviewSavedEvent;
import com.zolea.backend.services.ReviewSummaryService;
import com.zolea.backend.support.FakeAiAssistant;
import com.zolea.backend.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * «Lo que dicen los clientes» (GH-69): el resumen automático de las reseñas de un balneario.
 *
 * <p>Calificar y editar avisan que hay que rehacer el resumen; el resumen se genera con la IA de
 * mentira y queda guardado en el balneario. Que corra después de confirmar la reseña, en otro hilo,
 * lo prueba {@link ReviewSummaryAfterCommitTest}: acá cada prueba se revierte y nunca confirma.
 */
@AutoConfigureMockMvc
@RecordApplicationEvents
@Import(FakeAiAssistant.Config.class)
@DisplayName("Resumen de las reseñas — lo que dicen los clientes")
class ReviewSummaryTest extends IntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private ReviewRepository reviewRepository;
    @Autowired private ReviewSummaryService summaryService;
    @Autowired private FakeAiAssistant ai;
    @Autowired private ApplicationEvents events;

    @BeforeEach
    void resetAi() {
        ai.reset();
    }

    private String bearer(Client client) {
        return "Bearer " + jwtUtil.generateToken(UserPrincipal.de(client));
    }

    private Booking endedYesterday(Client client, Resort resort) {
        Booking booking = aBooking(client, aUnitIn(resort, 10_000.0),
                today().minusDays(3), today().minusDays(1), Status.CONFIRMED, now().minusDays(30));
        syncWithDatabase();
        return booking;
    }

    private Review aReview(Booking booking, int rating, String comment, LocalDateTime createdAt) {
        Review review = new Review();
        review.setBooking(booking);
        review.setRating(rating);
        review.setComment(comment);
        review.setCreatedAt(createdAt);
        return reviewRepository.save(review);
    }

    private String summaryOf(Resort resort) {
        syncWithDatabase();
        return resortRepository.findById(resort.getIdResort()).orElseThrow().getReviewSummary();
    }

    @Test
    @DisplayName("calificar avisa que hay que rehacer el resumen de ese balneario")
    void review_publishesEvent() throws Exception {
        Client client = aClient();
        Resort resort = aResort();
        Booking booking = endedYesterday(client, resort);

        mockMvc.perform(post("/api/bookings/" + booking.getId() + "/review")
                        .header("Authorization", bearer(client))
                        .contentType("application/json")
                        .content("""
                                {"rating": 5, "comment": "Muy limpio todo."}"""))
                .andExpect(status().isCreated());

        assertThat(events.stream(ReviewSavedEvent.class))
                .containsExactly(new ReviewSavedEvent(resort.getIdResort()));
    }

    @Test
    @DisplayName("editar la reseña también avisa")
    void update_publishesEvent() throws Exception {
        Client client = aClient();
        Resort resort = aResort();
        Booking booking = endedYesterday(client, resort);
        aReview(booking, 3, "Regular.", now().minusDays(1));
        syncWithDatabase();

        mockMvc.perform(put("/api/bookings/" + booking.getId() + "/review")
                        .header("Authorization", bearer(client))
                        .contentType("application/json")
                        .content("""
                                {"rating": 4, "comment": "Mejor de lo que dije."}"""))
                .andExpect(status().isOk());

        assertThat(events.stream(ReviewSavedEvent.class))
                .containsExactly(new ReviewSavedEvent(resort.getIdResort()));
    }

    @Test
    @DisplayName("el resumen que genera la IA queda guardado y la Ficha lo trae")
    void refresh_savesSummary() throws Exception {
        Resort resort = aResort();
        aReview(endedYesterday(aClient(), resort), 5, "La atención, excelente.", now().minusDays(1));
        ai.willSummarize("  Destacan la atención. Nadie se queja de nada.  ");

        summaryService.refresh(resort.getIdResort());

        assertThat(summaryOf(resort)).isEqualTo("Destacan la atención. Nadie se queja de nada.");
        mockMvc.perform(get("/api/resorts/" + resort.getIdResort()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewSummary").value("Destacan la atención. Nadie se queja de nada."));
    }

    @Test
    @DisplayName("a la IA van solo el puntaje y el comentario, de ese balneario, sin el autor")
    void refresh_sendsOnlyRatingAndComment() {
        Resort resort = aResort();
        Client client = aClient();
        client.setFirstName("Santiago");
        clientRepository.save(client);
        aReview(endedYesterday(client, resort), 2, "La carpa estaba sucia.", now().minusDays(2));
        aReview(endedYesterday(aClient(), resort), 5, "Hermoso lugar.", now().minusDays(1));
        aReview(endedYesterday(aClient(), resort), 4, null, now());
        aReview(endedYesterday(aClient(), aResort()), 1, "Otro balneario.", now());
        ai.willSummarize("Un resumen.");

        summaryService.refresh(resort.getIdResort());

        // La más nueva primero; la que no tiene comentario no va.
        assertThat(ai.summaryRequests).containsExactly(java.util.List.of(
                new ReviewForSummary(5, "Hermoso lugar."),
                new ReviewForSummary(2, "La carpa estaba sucia.")));
        assertThat(ai.summaryRequests.toString()).doesNotContain("Santiago");
    }

    @Test
    @DisplayName("si la IA no responde (sin clave, sin cuota), queda el último resumen bueno")
    void refresh_aiFails_keepsLastSummary() {
        Resort resort = aResort();
        resort.setReviewSummary("El resumen de antes.");
        resortRepository.save(resort);
        aReview(endedYesterday(aClient(), resort), 4, "Lindo.", now());

        summaryService.refresh(resort.getIdResort());

        assertThat(ai.summaryRequests).hasSize(1);
        assertThat(summaryOf(resort)).isEqualTo("El resumen de antes.");
    }

    @Test
    @DisplayName("sin reseñas con comentario no hay nada que resumir: no se llama a la IA y queda vacío")
    void refresh_withoutComments_clearsWithoutCallingAi() {
        Resort resort = aResort();
        resort.setReviewSummary("Uno viejo.");
        resortRepository.save(resort);
        aReview(endedYesterday(aClient(), resort), 4, null, now());
        ai.willSummarize("No se tendría que usar.");

        summaryService.refresh(resort.getIdResort());

        assertThat(ai.summaryRequests).isEmpty();
        assertThat(summaryOf(resort)).isNull();
    }

    @Test
    @DisplayName("ver la Ficha no le pide nada a la IA; sin resumen, viene en null")
    void getResort_doesNotCallAi() throws Exception {
        Resort resort = aResort();
        aReview(endedYesterday(aClient(), resort), 5, "Bárbaro.", now());
        syncWithDatabase();

        mockMvc.perform(get("/api/resorts/" + resort.getIdResort()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewSummary").value(nullValue()));
        mockMvc.perform(get("/api/resorts"))
                .andExpect(status().isOk());

        assertThat(ai.summaryRequests).isEmpty();
        assertThat(ai.searchRequests).isEmpty();
    }
}
