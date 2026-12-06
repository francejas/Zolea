package com.zolea.backend;

import com.zolea.backend.mail.EmailMessage;
import com.zolea.backend.models.Booking;
import com.zolea.backend.models.Client;
import com.zolea.backend.models.RentalUnit;
import com.zolea.backend.models.Resort;
import com.zolea.backend.models.Status;
import com.zolea.backend.services.BookingEmailEvent;
import com.zolea.backend.services.BookingEmailEvent.Kind;
import com.zolea.backend.services.BookingEmailService;
import com.zolea.backend.services.BookingService;
import com.zolea.backend.support.FakeMailer;
import com.zolea.backend.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El recordatorio del día anterior (GH-98): sale a las 18 h de Buenos Aires, con el reloj de la
 * aplicación, una sola vez y solo para las reservas confirmadas que se crearon antes de esa hora.
 *
 * <p>Usa el reloj ajustable de {@link GuestStayEntryTest}, con las mismas anotaciones, así comparte
 * su contexto de Spring: cada contexto nuevo abre su propio pool de conexiones y la base tiene un
 * tope. Cada prueba lo pone a las 18 en punto del 10 de enero de 2026.
 */
@AutoConfigureMockMvc
@RecordApplicationEvents
@Import(GuestStayEntryTest.ClockConfig.class)
@DisplayName("Emails de la reserva — el recordatorio del día anterior")
class BookingReminderTest extends IntegrationTest {

    /** Mañana, según el reloj fijo: el 11 de enero de 2026. */
    private static final LocalDate TOMORROW = LocalDate.of(2026, 1, 11);

    @Autowired private BookingService bookingService;
    @Autowired private BookingEmailService emailService;
    @Autowired private FakeMailer mailer;
    @Autowired private ApplicationEvents events;
    @Autowired private GuestStayEntryTest.AdjustableClock clock18;

    private Client client;
    private Resort resort;
    private RentalUnit unit;

    @BeforeEach
    void setUp() {
        clock18.set(Instant.parse("2026-01-10T21:00:00Z"));
        mailer.reset();
        client = aClient();
        resort = aResort();
        unit = aUnitIn(resort, new BigDecimal("10000.00"));
    }

    private Booking startingTomorrow(Status status, LocalDateTime createdAt) {
        return aBooking(client, unit, TOMORROW, TOMORROW.plusDays(2), status, createdAt);
    }

    private long reminders() {
        return events.stream(BookingEmailEvent.class).filter(e -> e.kind() == Kind.REMINDER).count();
    }

    @Test
    @DisplayName("a las 18 h del día anterior sale una sola vez, aunque la tarea corra de nuevo")
    void atSixPm_sendsOnce() {
        Booking booking = startingTomorrow(Status.CONFIRMED, now().minusDays(5));
        syncWithDatabase();

        bookingService.sendReminders();
        bookingService.sendReminders();

        assertThat(events.stream(BookingEmailEvent.class))
                .containsExactly(new BookingEmailEvent(booking.getId(), Kind.REMINDER));
        syncWithDatabase();
        assertThat(bookingRepository.findById(booking.getId()).orElseThrow().getReminderSentAt()).isEqualTo(now());
    }

    @Test
    @DisplayName("no sale para una reserva cancelada ni para una pendiente")
    void notForCanceledOrPending() {
        startingTomorrow(Status.CANCELED, now().minusDays(5));
        aBooking(client, aUnitIn(resort, 10_000.0), TOMORROW, TOMORROW, Status.PENDING, now().minusMinutes(10));
        syncWithDatabase();

        bookingService.sendReminders();

        assertThat(reminders()).isZero();
    }

    @Test
    @DisplayName("no sale para una reserva creada después de las 18 h")
    void notForBookingsCreatedAfterSixPm() {
        startingTomorrow(Status.CONFIRMED, now().plusMinutes(30));
        syncWithDatabase();

        bookingService.sendReminders();

        assertThat(reminders()).isZero();
    }

    @Test
    @DisplayName("no sale para una reserva que no empieza mañana")
    void notForOtherDays() {
        aBooking(client, unit, TOMORROW.plusDays(1), TOMORROW.plusDays(2), Status.CONFIRMED, now().minusDays(5));
        syncWithDatabase();

        bookingService.sendReminders();

        assertThat(reminders()).isZero();
    }

    @Test
    @DisplayName("lleva la unidad, las fechas, el enlace a los QR y el contacto del balneario")
    void reminder_content() {
        resort.setName("Playa Serena");
        resort.setContactPhone("+54 9 223 555-0100");
        resortRepository.save(resort);
        Booking booking = startingTomorrow(Status.CONFIRMED, now().minusDays(5));
        aGuest(booking, "Ana Pérez", "30111222");
        syncWithDatabase();

        emailService.send(new BookingEmailEvent(booking.getId(), Kind.REMINDER));

        assertThat(mailer.sent).hasSize(1);
        EmailMessage email = mailer.sent.getFirst();
        assertThat(email.subject()).isEqualTo("Mañana vas a Playa Serena");
        assertThat(email.html())
                .contains("Sombrilla " + unit.getIdentifier())
                .contains("domingo 11 de enero → martes 13 de enero")
                .contains("/booking-link/" + booking.getPublicCode())
                .contains("+54 9 223 555-0100");
        assertThat(email.text()).contains("/booking-link/" + booking.getPublicCode());
    }
}
