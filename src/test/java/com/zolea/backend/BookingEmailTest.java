package com.zolea.backend;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.zolea.backend.mail.EmailMessage;
import com.zolea.backend.models.Booking;
import com.zolea.backend.models.Client;
import com.zolea.backend.models.Guest;
import com.zolea.backend.models.RentalUnit;
import com.zolea.backend.models.Resort;
import com.zolea.backend.models.Status;
import com.zolea.backend.models.UnitType;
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
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Los emails de la reserva (GH-98): cuándo se piden y qué dicen.
 *
 * <p>Acá cada prueba corre en una transacción que se revierte, así que los emails que salen después
 * del commit no salen solos: se mira que la operación pida el email que corresponde (el aviso) y el
 * contenido se arma llamando al envío directo. Que salgan de verdad después del commit, una sola vez
 * y sin romper nada si el servidor de correo está caído, lo prueba {@link BookingEmailAfterCommitTest}.
 */
@RecordApplicationEvents
@DisplayName("Emails de la reserva — cuándo salen y qué dicen")
class BookingEmailTest extends IntegrationTest {

    @Autowired private BookingService bookingService;
    @Autowired private BookingEmailService emailService;
    @Autowired private FakeMailer mailer;
    @Autowired private ApplicationEvents events;

    private Client client;
    private Resort resort;
    private RentalUnit unit;

    @BeforeEach
    void setUp() {
        mailer.reset();
        client = aClient();
        resort = aResort();
        resort.setName("Playa Serena");
        resort.setLocation("Av. Costanera 123, Mar del Plata");
        resort.setContactPhone("+54 9 223 555-0100");
        resort.setContactEmail("hola@playaserena.test");
        resortRepository.save(resort);
        unit = aUnitIn(resort, new BigDecimal("12000.00"));
        unit.setType(UnitType.TENT);
        unit.setIdentifier("C-07");
        rentalUnitRepository.save(unit);
    }

    private Booking aBookingOf(Status status, int startsInDays, int lastsDays) {
        Booking booking = aBooking(client, unit, today().plusDays(startsInDays),
                today().plusDays(startsInDays + lastsDays - 1), status, now().minusDays(1));
        booking.setTotalPrice(new BigDecimal("12000.00").multiply(BigDecimal.valueOf(lastsDays)));
        return bookingRepository.save(booking);
    }

    private List<BookingEmailEvent> requested() {
        return events.stream(BookingEmailEvent.class).toList();
    }

    /** Manda el email como lo haría el aviso, y devuelve el único que salió. */
    private EmailMessage send(Booking booking, Kind kind) {
        syncWithDatabase();
        emailService.send(new BookingEmailEvent(booking.getId(), kind));
        assertThat(mailer.sent).hasSize(1);
        return mailer.sent.getFirst();
    }

    // ---------------------------------------------------------------------
    // Confirmación
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("confirmar el pago pide un solo email de confirmación, aunque se confirme dos veces")
    void confirm_requestsOneConfirmation() {
        Booking booking = aBookingOf(Status.PENDING, 10, 3);
        aGuest(booking, "Ana Pérez", "30111222");
        syncWithDatabase();

        bookingService.confirmBookingPayment(booking.getId());
        bookingService.confirmBookingPayment(booking.getId());

        assertThat(requested()).containsExactly(new BookingEmailEvent(booking.getId(), Kind.CONFIRMED));
    }

    @Test
    @DisplayName("la confirmación lleva los datos, un QR por persona, el enlace, cómo llegar y la política")
    void confirmation_hasEverything() {
        Booking booking = aBookingOf(Status.CONFIRMED, 10, 3);
        Guest ana = aGuest(booking, "Ana Pérez", "30111222");
        Guest beto = aGuest(booking, "Beto Gómez", "30333444");

        EmailMessage email = send(booking, Kind.CONFIRMED);

        assertThat(email.to()).isEqualTo(client.getEmail());
        assertThat(email.subject()).isEqualTo("Tu reserva en Playa Serena está confirmada");
        assertThat(email.html())
                .contains("Este es un email automático: no lo respondas.")
                .contains("Playa Serena")
                .contains("Carpa C-07")
                .contains("3 días")
                .contains("$ 36.000")
                .contains("#" + String.format("%04d", booking.getId()))
                .contains("cid:qr-1").contains("cid:qr-2")
                .contains("Ana Pérez").contains("Beto Gómez")
                .contains("/booking-link/" + booking.getPublicCode())
                .contains("https://www.google.com/maps/search/?api=1&amp;query=Playa%20Serena%2C%20Av.%20Costanera%20123%2C%20Mar%20del%20Plata")
                .contains("/cancellation-policy");
        assertThat(email.images()).hasSize(2);
        assertThat(email.images()).extracting(EmailMessage.InlineImage::contentType).containsOnly("image/png");
        // La versión en texto dice lo mismo, con el enlace a la vista.
        assertThat(email.text())
                .contains("Este es un email automático: no lo respondas.")
                .contains("Total pagado: $ 36.000")
                .contains("http://localhost:4200/booking-link/" + booking.getPublicCode())
                .contains("Ana Pérez").contains("Beto Gómez");
        assertThat(ana.getQrToken()).isNotEqualTo(beto.getQrToken());
    }

    @Test
    @DisplayName("cada QR del email tiene el mismo contenido que el de la app: el qrToken de esa persona")
    void confirmationQrs_encodeTheQrToken() throws Exception {
        Booking booking = aBookingOf(Status.CONFIRMED, 10, 3);
        Guest ana = aGuest(booking, "Ana Pérez", "30111222");
        Guest beto = aGuest(booking, "Beto Gómez", "30333444");

        EmailMessage email = send(booking, Kind.CONFIRMED);

        assertThat(email.images()).extracting(image -> decode(image.bytes()))
                .containsExactly(ana.getQrToken(), beto.getQrToken());
    }

    @Test
    @DisplayName("el pie lleva el contacto del balneario y el de soporte; sin contacto cargado, esa línea no está")
    void footer_showsResortContactOnlyWhenLoaded() {
        Booking booking = aBookingOf(Status.CONFIRMED, 10, 3);
        aGuest(booking, "Ana Pérez", "30111222");

        EmailMessage withContact = send(booking, Kind.CONFIRMED);
        assertThat(withContact.html())
                .contains("Por tu reserva (cambios, cancelaciones, cómo llegar)")
                .contains("+54 9 223 555-0100")
                .contains("hola@playaserena.test")
                .contains("Por un problema con Zolea")
                .contains("soporte@zolea.com");

        mailer.reset();
        resort.setContactPhone(null);
        resort.setContactEmail(null);
        resortRepository.save(resort);
        EmailMessage without = send(booking, Kind.CONFIRMED);
        assertThat(without.html()).doesNotContain("Por tu reserva (cambios");
        assertThat(without.text()).doesNotContain("Por tu reserva (cambios");
        // Nunca en su lugar el teléfono o el email de la cuenta del administrador.
        assertThat(without.html()).doesNotContain(resort.getAdminEmail());
        assertThat(without.html()).contains("Por un problema con Zolea");
    }

    @Test
    @DisplayName("una reserva de mostrador no tiene cuenta: no se manda nada")
    void walkIn_sendsNothing() {
        Booking booking = aBookingOf(Status.CONFIRMED, 10, 3);
        booking.setWalkInName("Carla Ruiz");
        booking.setWalkInDni("28999000");
        bookingRepository.save(booking);
        syncWithDatabase();

        emailService.send(new BookingEmailEvent(booking.getId(), Kind.CONFIRMED));

        assertThat(mailer.sent).isEmpty();
    }

    // ---------------------------------------------------------------------
    // Cancelación
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("el cliente cancela con dos o más días: pide el email de cancelación, con el 100 %")
    void clientCancels_fullRefund() {
        Booking booking = aBookingOf(Status.CONFIRMED, 10, 3);
        syncWithDatabase();

        bookingService.cancelBookingAsClient(booking.getId(), client.getEmail());

        assertThat(requested()).containsExactly(new BookingEmailEvent(booking.getId(), Kind.CANCELED));
        EmailMessage email = send(booking, Kind.CANCELED);
        assertThat(email.subject()).isEqualTo("Se canceló tu reserva en Playa Serena");
        assertThat(email.html())
                .contains("Cancelaste tu reserva en Playa Serena")
                .contains("Te devolvemos $ 36.000 (100 % de lo que pagaste). El reintegro llega por MercadoPago.")
                .contains("/resorts/" + resort.getIdResort());
    }

    @Test
    @DisplayName("si cancela el balneario, el email lo dice y muestra el 100 %")
    void resortCancels_saysSoWithFullRefund() {
        Booking booking = aBookingOf(Status.CONFIRMED, 1, 2);
        syncWithDatabase();

        bookingService.cancelBookingAsAdmin(booking.getId(), resort.getIdResort());

        assertThat(requested()).containsExactly(new BookingEmailEvent(booking.getId(), Kind.CANCELED));
        EmailMessage email = send(booking, Kind.CANCELED);
        assertThat(email.html())
                .contains("Playa Serena canceló tu reserva")
                .contains("El balneario")
                .contains("Te devolvemos $ 24.000 (100 % de lo que pagaste)");
        assertThat(email.text()).contains("Canceló: El balneario");
    }

    @Test
    @DisplayName("el cliente cancela el día anterior: el email dice el 50 %")
    void clientCancelsTheDayBefore_halfRefund() {
        Booking booking = aBookingOf(Status.CONFIRMED, 1, 2);
        syncWithDatabase();

        bookingService.cancelBookingAsClient(booking.getId(), client.getEmail());

        assertThat(send(booking, Kind.CANCELED).html())
                .contains("Te devolvemos $ 12.000 (50 % de lo que pagaste)");
    }

    // ---------------------------------------------------------------------
    // Vencida
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("la limpieza cancela una pendiente sin pagar: pide el email de vencida y no el de cancelación")
    void expired_requestsExpiredOnly() {
        Booking booking = aBooking(client, unit, today().plusDays(10), today().plusDays(12),
                Status.PENDING, now().minusHours(3));
        syncWithDatabase();

        bookingService.cancelExpiredBookings();

        assertThat(requested()).containsExactly(new BookingEmailEvent(booking.getId(), Kind.EXPIRED));
        EmailMessage email = send(booking, Kind.EXPIRED);
        assertThat(email.subject()).isEqualTo("Tu reserva en Playa Serena venció");
        assertThat(email.html())
                .contains("Tu reserva venció porque no se completó el pago")
                .contains("/resorts/" + resort.getIdResort());
    }

    /** Lee el QR de la imagen, como lo haría la cámara de la entrada. */
    private static String decode(byte[] png) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            int[] pixels = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
            RGBLuminanceSource source = new RGBLuminanceSource(image.getWidth(), image.getHeight(), pixels);
            return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
        } catch (Exception e) {
            throw new AssertionError("No se pudo leer el QR", e);
        }
    }
}
