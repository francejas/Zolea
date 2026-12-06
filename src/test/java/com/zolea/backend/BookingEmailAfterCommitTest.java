package com.zolea.backend;

import com.zolea.backend.models.Booking;
import com.zolea.backend.models.Client;
import com.zolea.backend.models.Status;
import com.zolea.backend.repositories.PaymentRepository;
import com.zolea.backend.services.BookingCheckoutService;
import com.zolea.backend.services.BookingService;
import com.zolea.backend.support.FakeMailer;
import com.zolea.backend.support.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Los emails de la reserva salen de verdad después del commit (GH-98): una sola vez, en otro hilo, y
 * sin tocar la reserva si el servidor de correo está caído.
 *
 * <p>No corre dentro de la transacción de {@link IntegrationTest}, que se revierte y nunca llega a
 * confirmar: sin confirmación no sale nada. Por eso lo que arma queda en la base y se borra al
 * terminar, como en {@link ReviewSummaryAfterCommitTest}. Usa la misma pasarela de mentira que
 * {@link PaymentNotificationTest}, con las mismas anotaciones, así comparte su contexto de Spring.
 */
@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(PaymentNotificationTest.FakePaymentGateway.class)
@DisplayName("Emails de la reserva — salen después de confirmar, una sola vez")
class BookingEmailAfterCommitTest extends IntegrationTest {

    /** Lo que se espera, como máximo, a que el otro hilo mande el email. */
    private static final long WAIT_MS = 5_000;

    @Autowired private BookingService bookingService;
    @Autowired private BookingCheckoutService checkoutService;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private PaymentNotificationTest.FakePaymentGateway gateway;
    @Autowired private FakeMailer mailer;

    private Client client;
    private Booking booking;

    @BeforeEach
    void setUp() {
        mailer.reset();
        gateway.forgetEverything();
        client = aClient();
        booking = aBooking(client, aUnit(new BigDecimal("10000.00")),
                today().plusDays(10), today().plusDays(12), Status.PENDING, now());
        aGuest(booking, "Ana Pérez", "30111222");
    }

    @AfterEach
    void cleanUp() {
        paymentRepository.deleteAll();
        guestRepository.deleteAll();
        bookingRepository.deleteAll();
        rentalUnitRepository.deleteAll();
        clientRepository.deleteAll();
        resortRepository.deleteAll();
        mailer.reset();
    }

    private Status status() {
        return bookingRepository.findById(booking.getId()).orElseThrow().getStatus();
    }

    /** Espera a que se cumpla, o a que pase el plazo. */
    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long until = System.currentTimeMillis() + WAIT_MS;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < until) {
            Thread.sleep(50);
        }
    }

    /** Un rato más, para ver que no llega un segundo email tarde. */
    private static void settle() throws InterruptedException {
        Thread.sleep(500);
    }

    @Test
    @DisplayName("al confirmar, la confirmación llega al email de la cuenta del cliente")
    void confirm_sendsTheConfirmation() throws InterruptedException {
        bookingService.confirmBookingPayment(booking.getId());

        waitUntil(() -> !mailer.sent.isEmpty());
        assertThat(mailer.sent).hasSize(1);
        assertThat(mailer.sent.getFirst().to()).isEqualTo(client.getEmail());
        assertThat(mailer.sent.getFirst().images()).hasSize(1);
    }

    @Test
    @DisplayName("el aviso de MercadoPago y después el retorno del navegador mandan un solo email")
    void notificationThenReturn_sendOneEmail() throws InterruptedException {
        gateway.registerPayment("PAGO-EMAIL-1", "approved", booking.getId());

        checkoutService.confirmFromNotification("PAGO-EMAIL-1");
        checkoutService.confirmIfPaid(booking.getId(), "PAGO-EMAIL-1");

        waitUntil(() -> !mailer.sent.isEmpty());
        settle();
        assertThat(status()).isEqualTo(Status.CONFIRMED);
        assertThat(mailer.sent).hasSize(1);
    }

    @Test
    @DisplayName("el aviso de MercadoPago y el retorno del navegador a la vez mandan un solo email")
    void notificationAndReturnAtOnce_sendOneEmail() throws Exception {
        gateway.registerPayment("PAGO-EMAIL-2", "approved", booking.getId());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            pool.submit(() -> {
                start.await();
                return checkoutService.confirmFromNotification("PAGO-EMAIL-2");
            });
            pool.submit(() -> {
                start.await();
                return checkoutService.confirmIfPaid(booking.getId(), "PAGO-EMAIL-2");
            });
            // Uno de los dos puede chocar con el registro único del pago y revertirse: es lo esperado.
            start.countDown();
        } finally {
            pool.shutdown();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }

        waitUntil(() -> !mailer.sent.isEmpty());
        settle();
        assertThat(status()).isEqualTo(Status.CONFIRMED);
        assertThat(mailer.sent).hasSize(1);
    }

    @Test
    @DisplayName("con el servidor de correo caído, la reserva queda confirmada igual")
    void mailServerDown_bookingStaysConfirmed() throws InterruptedException {
        mailer.goDown();

        bookingService.confirmBookingPayment(booking.getId());

        settle();
        assertThat(status()).isEqualTo(Status.CONFIRMED);
        assertThat(mailer.sent).isEmpty();
    }

    @Test
    @DisplayName("al cancelar el cliente, el email de cancelación sale después de guardar")
    void clientCancels_sendsTheCancellation() throws InterruptedException {
        bookingService.cancelBookingAsClient(booking.getId(), client.getEmail());

        waitUntil(() -> !mailer.sent.isEmpty());
        assertThat(mailer.sent).hasSize(1);
        assertThat(mailer.sent.getFirst().subject()).startsWith("Se canceló tu reserva");
    }
}
