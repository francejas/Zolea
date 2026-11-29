package com.zolea.backend;

import com.zolea.backend.ai.AmenityOption;
import com.zolea.backend.ai.InterpretedSearch;
import com.zolea.backend.config.TimeConfig;
import com.zolea.backend.models.Amenity;
import com.zolea.backend.repositories.AmenityRepository;
import com.zolea.backend.support.FakeAiAssistant;
import com.zolea.backend.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * La búsqueda con una frase de la Portada (GH-69): {@code POST /api/resorts/search/interpret}.
 *
 * <p>La IA de mentira devuelve lo que cada prueba le carga, como lo devolvería Gemini, y la prueba
 * mira que el backend revise cada valor: lo que no sirve se descarta y lo demás se devuelve igual.
 * Hoy es el sábado 10 de enero de 2026, a las 10 de la mañana en Buenos Aires.
 */
@AutoConfigureMockMvc
@Import({FakeAiAssistant.Config.class, SearchInterpretTest.FixedClock.class})
@DisplayName("Búsqueda con una frase — POST /api/resorts/search/interpret")
class SearchInterpretTest extends IntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 1, 10);

    @Autowired private MockMvc mockMvc;
    @Autowired private FakeAiAssistant ai;
    @Autowired private AmenityRepository amenityRepository;

    private Amenity pool;

    @BeforeEach
    void setUp() {
        ai.reset();
        pool = new Amenity();
        pool.setName("Pileta");
        pool = amenityRepository.save(pool);
    }

    /** Cada prueba usa su propia frase: las repetidas quedan en memoria y no vuelven a la IA. */
    private ResultActions interpret(String text) throws Exception {
        return mockMvc.perform(post("/api/resorts/search/interpret")
                .contentType("application/json")
                .content("{\"text\": \"" + text + "\"}"));
    }

    private static InterpretedSearch search(String q, String from, String to, String type, String maxPrice,
                                            List<Long> amenityIds, String minRating) {
        return new InterpretedSearch(q, from, to, type, maxPrice == null ? null : new BigDecimal(maxPrice),
                amenityIds, minRating == null ? null : new BigDecimal(minRating));
    }

    @Test
    @DisplayName("una interpretación válida vuelve como filtros, sin sesión")
    void valid_returnsFilters() throws Exception {
        ai.willInterpret(search("Mar del Plata", "2026-01-17", "2026-01-18", "TENT", "30000",
                List.of(pool.getIdAmenity()), "4"));

        interpret("carpa en Mar del Plata el finde que viene, con pileta, hasta 30 mil, bien puntuado")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.q").value("Mar del Plata"))
                .andExpect(jsonPath("$.from").value("2026-01-17"))
                .andExpect(jsonPath("$.to").value("2026-01-18"))
                .andExpect(jsonPath("$.type").value("TENT"))
                .andExpect(jsonPath("$.maxPrice").value(30000))
                .andExpect(jsonPath("$.amenityIds", contains(pool.getIdAmenity().intValue())))
                .andExpect(jsonPath("$.minRating").value(4.0));
    }

    @Test
    @DisplayName("a la IA van la frase, la fecha de hoy y el catálogo de servicios")
    void sendsTodayAndCatalog() throws Exception {
        ai.willInterpret(search(null, null, null, null, null, List.of(), null));

        interpret("  algo tranquilo  ").andExpect(status().isOk());

        assertThat(ai.searchRequests).hasSize(1);
        FakeAiAssistant.SearchRequest request = ai.searchRequests.getFirst();
        assertThat(request.text()).isEqualTo("algo tranquilo");
        assertThat(request.today()).isEqualTo(TODAY);
        assertThat(request.amenities()).contains(new AmenityOption(pool.getIdAmenity(), "Pileta"));
    }

    @Test
    @DisplayName("una frase repetida el mismo día no vuelve a la IA, aunque cambien mayúsculas y espacios")
    void repeatedPhrase_isCached() throws Exception {
        ai.willInterpret(search("Pinamar", null, null, null, null, List.of(), null));

        interpret("sombrilla en Pinamar repetida").andExpect(status().isOk());
        interpret("Sombrilla  en PINAMAR repetida ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.q").value("Pinamar"));

        assertThat(ai.searchRequests).hasSize(1);
    }

    @Test
    @DisplayName("fechas pasadas se descartan, y el resto vuelve igual")
    void pastDates_discarded() throws Exception {
        ai.willInterpret(search("Necochea", "2026-01-03", "2026-01-04", "UMBRELLA", null, List.of(), null));

        interpret("sombrilla en Necochea el finde pasado")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value(nullValue()))
                .andExpect(jsonPath("$.to").value(nullValue()))
                .andExpect(jsonPath("$.q").value("Necochea"))
                .andExpect(jsonPath("$.type").value("UMBRELLA"));
    }

    @Test
    @DisplayName("hoy todavía vale como primer día")
    void today_isKept() throws Exception {
        ai.willInterpret(search(null, "2026-01-10", "2026-01-10", null, null, List.of(), null));

        interpret("hoy mismo")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-01-10"))
                .andExpect(jsonPath("$.to").value("2026-01-10"));
    }

    @Test
    @DisplayName("fechas que no existen, una sola fecha o la salida antes de la llegada se descartan las dos")
    void invalidDates_discarded() throws Exception {
        ai.willInterpret(search(null, "2026-02-30", "2026-03-01", null, null, List.of(), null));
        interpret("el 30 de febrero").andExpect(jsonPath("$.from").value(nullValue()))
                .andExpect(jsonPath("$.to").value(nullValue()));

        ai.willInterpret(search(null, "2026-01-20", null, null, null, List.of(), null));
        interpret("desde el 20").andExpect(jsonPath("$.from").value(nullValue()))
                .andExpect(jsonPath("$.to").value(nullValue()));

        ai.willInterpret(search(null, "2026-01-20", "2026-01-15", null, null, List.of(), null));
        interpret("del 20 al 15").andExpect(jsonPath("$.from").value(nullValue()))
                .andExpect(jsonPath("$.to").value(nullValue()));
    }

    @Test
    @DisplayName("servicios que no están en el catálogo se descartan; los que están, quedan")
    void unknownAmenities_discarded() throws Exception {
        ai.willInterpret(search(null, null, null, null, null,
                List.of(999_999L, pool.getIdAmenity(), pool.getIdAmenity()), null));

        interpret("con pileta y helipuerto")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amenityIds", contains(pool.getIdAmenity().intValue())));
    }

    @Test
    @DisplayName("un tipo que no existe, un precio que no es positivo y un puntaje fuera de 1 a 5 se descartan")
    void invalidValues_discarded() throws Exception {
        ai.willInterpret(search("   ", null, null, "CABANA", "-500", null, "7"));

        interpret("una cabaña gratis de 7 estrellas")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.q").value(nullValue()))
                .andExpect(jsonPath("$.type").value(nullValue()))
                .andExpect(jsonPath("$.maxPrice").value(nullValue()))
                .andExpect(jsonPath("$.amenityIds", empty()))
                .andExpect(jsonPath("$.minRating").value(nullValue()));
    }

    @Test
    @DisplayName("si la IA no responde (sin clave, apagada o con el cupo agotado), 503 con un mensaje claro")
    void aiUnavailable_503() throws Exception {
        interpret("carpa en Villa Gesell sin IA")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value(
                        "La búsqueda con una frase no está disponible ahora. Usá los filtros de abajo."));
    }

    @Test
    @DisplayName("una respuesta fallida no queda en memoria: la próxima vez se vuelve a preguntar")
    void failure_isNotCached() throws Exception {
        interpret("carpa en Miramar reintento").andExpect(status().isServiceUnavailable());
        ai.willInterpret(search("Miramar", null, null, null, null, List.of(), null));

        interpret("carpa en Miramar reintento")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.q").value("Miramar"));
        assertThat(ai.searchRequests).hasSize(2);
    }

    @Test
    @DisplayName("sin frase, en blanco o con más de 200 caracteres: 400, y no se llama a la IA")
    void invalidText_400() throws Exception {
        interpret("   ").andExpect(status().isBadRequest());
        interpret("a".repeat(201)).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/resorts/search/interpret").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest());

        assertThat(ai.searchRequests).isEmpty();
    }

    /** Sábado 10 de enero de 2026, 10 de la mañana en Buenos Aires. */
    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-01-10T13:00:00Z"), TimeConfig.RESORT_ZONE);
        }
    }
}
