package com.zolea.backend.mail;

/**
 * El envío de emails, visto desde la aplicación. Como {@link com.zolea.backend.payments.PaymentGateway},
 * el nombre no menciona cómo sale: el proveedor concreto vive en {@link SmtpMailer}.
 */
public interface Mailer {

    /**
     * Manda el email. Sin servidor configurado no hace nada y lo anota en el log.
     *
     * @throws RuntimeException si el servidor de correo no lo acepta (caído, credenciales malas).
     *         Quien llama lo anota y sigue: un email que no sale no deshace nada.
     */
    void send(EmailMessage message);
}
