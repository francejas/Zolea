package com.zolea.backend.services;

import com.zolea.backend.mail.EmailMessage;
import com.zolea.backend.mail.Mailer;
import com.zolea.backend.models.Booking;
import com.zolea.backend.repositories.BookingRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;

/**
 * Los emails de la reserva (GH-98): confirmación, cancelación, recordatorio y vencida.
 *
 * <p>Salen <b>después</b> de que la operación quedó guardada, en otro hilo, como el resumen de las
 * reseñas: la respuesta no espera al servidor de correo, una operación que se revierte no manda
 * nada, y si el envío falla la reserva queda como estaba y el error va al log. No se reintenta.
 *
 * <p>El contenido lo arma {@link BookingEmailContent}; acá se lee la reserva, se elige a quién va y
 * se manda. La lectura va en su propia transacción y el envío afuera, así la conexión a la base no
 * queda tomada mientras se habla con el servidor de correo.
 */
@Slf4j
@Service
public class BookingEmailService {

    private final BookingRepository bookingRepository;
    private final BookingEmailContent content;
    private final Mailer mailer;
    private final TransactionTemplate readOnly;

    public BookingEmailService(BookingRepository bookingRepository, BookingEmailContent content,
                               Mailer mailer, PlatformTransactionManager transactionManager) {
        this.bookingRepository = bookingRepository;
        this.content = content;
        this.mailer = mailer;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBookingEmail(BookingEmailEvent event) {
        send(event);
    }

    /**
     * Arma y manda el email de la reserva. Nunca tira una excepción: corre aparte y no tiene a quién
     * avisarle, así que lo que falle queda en el log.
     */
    public void send(BookingEmailEvent event) {
        try {
            Optional<EmailMessage> message = readOnly.execute(status -> build(event));
            if (message == null || message.isEmpty()) {
                return;
            }
            mailer.send(message.get());
            log.info("Email {} de la reserva {} enviado", event.kind(), event.bookingId());
        } catch (RuntimeException e) {
            log.warn("No se pudo mandar el email {} de la reserva {}", event.kind(), event.bookingId(), e);
        }
    }

    private Optional<EmailMessage> build(BookingEmailEvent event) {
        Booking booking = bookingRepository.findById(event.bookingId()).orElse(null);
        if (booking == null) {
            log.warn("No se mandó el email {}: la reserva {} no existe", event.kind(), event.bookingId());
            return Optional.empty();
        }
        Optional<String> to = recipientOf(booking);
        if (to.isEmpty()) {
            log.info("No se mandó el email {} de la reserva {}: no tiene a quién mandárselo",
                    event.kind(), event.bookingId());
            return Optional.empty();
        }
        return Optional.of(content.build(event.kind(), booking, to.get()));
    }

    /**
     * A quién va el email: a la cuenta del cliente. Una reserva de mostrador sin cuenta (su
     * {@code client} es nulo o la cuenta comodín del mostrador) recibe el email solo si se cargó el
     * suyo (GH-99); una que ya se sumó a una cuenta, como cualquier otra, va a la cuenta.
     * El email de reserva vencida no aplica al mostrador: nace confirmada.
     */
    static Optional<String> recipientOf(Booking booking) {
        if (booking.isWalkIn()) {
            return Optional.ofNullable(booking.getWalkInEmail()).filter(email -> !email.isBlank());
        }
        if (booking.getClient() == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(booking.getClient().getEmail()).filter(email -> !email.isBlank());
    }
}
