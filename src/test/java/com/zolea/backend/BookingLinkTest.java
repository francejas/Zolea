package com.zolea.backend;

import com.zolea.backend.dtos.booking.BookingRequest;
import com.zolea.backend.dtos.booking.BookingResponse;
import com.zolea.backend.dtos.booking.GuestRequest;
import com.zolea.backend.models.Booking;
import com.zolea.backend.models.Client;
import com.zolea.backend.models.Guest;
import com.zolea.backend.models.RentalUnit;
import com.zolea.backend.models.Status;
import com.zolea.backend.services.BookingService;
import com.zolea.backend.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * El enlace de cada reserva (GH-98): una página pública con la reserva y los QR, sin iniciar sesión,
 * protegida por un código largo y al azar.
 */
@AutoConfigureMockMvc
@DisplayName("Enlace de la reserva — la reserva y los QR sin iniciar sesión")
class BookingLinkTest extends IntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private BookingService bookingService;

    private Booking aConfirmedBooking() {
        Booking booking = aBooking(aClient(), aUnit(new BigDecimal("10000.00")),
                today().plusDays(5), today().plusDays(7), Status.CONFIRMED, now().minusDays(1));
        booking.setTotalPrice(new BigDecimal("30000.00"));
        return bookingRepository.save(booking);
    }

    @Test
    @DisplayName("cada reserva nace con un código largo y al azar, distinto de los QR y de las otras reservas")
    void newBooking_getsALongRandomCode() {
        Client client = aClient();
        RentalUnit unit = aUnit(5_000.0);
        BookingResponse first = bookingService.createBooking(new BookingRequest(today().plusDays(3),
                today().plusDays(4), client.getIdClient(), unit.getIdRentalUnit(),
                List.of(new GuestRequest("Beto Gómez", "30333444")), null, null));
        BookingResponse second = bookingService.createBooking(new BookingRequest(today().plusDays(10),
                today().plusDays(11), client.getIdClient(), unit.getIdRentalUnit(), List.of(), null, null));
        syncWithDatabase();

        Booking booking = bookingRepository.findById(first.id()).orElseThrow();
        String code = booking.getPublicCode();
        assertThat(code).hasSizeGreaterThanOrEqualTo(43).matches("[A-Za-z0-9_-]+");
        assertThat(booking.getGuests()).extracting(Guest::getQrToken).doesNotContain(code);
        assertThat(bookingRepository.findById(second.id()).orElseThrow().getPublicCode()).isNotEqualTo(code);
    }

    @Test
    @DisplayName("abre sin iniciar sesión y muestra la reserva y el QR de cada persona, sin DNI")
    void link_opensWithoutSession() throws Exception {
        Booking booking = aConfirmedBooking();
        Guest ana = aGuest(booking, "Ana Pérez", "30111222");
        aGuest(booking, "Beto Gómez", "30333444");
        syncWithDatabase();

        mockMvc.perform(get("/api/bookings/link/" + booking.getPublicCode()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(booking.getId()))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.days").value(3))
                .andExpect(jsonPath("$.totalPrice").value(30000.00))
                .andExpect(jsonPath("$.guests.length()").value(2))
                .andExpect(jsonPath("$.guests[0].fullName").value("Ana Pérez"))
                .andExpect(jsonPath("$.guests[0].qrToken").value(ana.getQrToken()))
                .andExpect(content().string(not(containsString("30111222"))))
                .andExpect(content().string(not(containsString("dni"))));
    }

    @Test
    @DisplayName("una reserva pendiente se ve, pero sin QR: todavía no se pagó")
    void pendingBooking_hasNoQrs() throws Exception {
        Booking booking = aBooking(aClient(), aUnit(10_000.0), today().plusDays(5), today().plusDays(7),
                Status.PENDING, now());
        aGuest(booking, "Ana Pérez", "30111222");
        syncWithDatabase();

        mockMvc.perform(get("/api/bookings/link/" + booking.getPublicCode()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.guests.length()").value(0));
    }

    @Test
    @DisplayName("un código inventado da 404, como cualquier reserva que no existe, sin repetir el código")
    void inventedCode_is404() throws Exception {
        aConfirmedBooking();
        syncWithDatabase();

        mockMvc.perform(get("/api/bookings/link/codigo-inventado-que-no-existe"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Reserva no encontrada"))
                .andExpect(content().string(not(containsString("codigo-inventado"))));
    }

    @Test
    @DisplayName("el enlace no sirve para el resto de las reservas: el detalle sigue pidiendo sesión")
    void otherBookingEndpoints_stillNeedASession() throws Exception {
        Booking booking = aConfirmedBooking();
        syncWithDatabase();

        mockMvc.perform(get("/api/bookings/" + booking.getId()))
                .andExpect(status().isUnauthorized());
    }
}
