package com.zolea.backend.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * El envío por SMTP (GH-98), con lo que diga el {@code .env}: {@code MAIL_HOST}, {@code MAIL_PORT},
 * {@code MAIL_USERNAME}, {@code MAIL_PASSWORD} y {@code MAIL_FROM}.
 *
 * <p>No usa la configuración automática de Spring ({@code spring.mail.*}) a propósito: esa arma el
 * envío apenas la propiedad existe, aunque esté vacía, y acá un {@code MAIL_HOST} vacío quiere decir
 * «no mandes nada». Sin servidor, cada email se anota en el log y la aplicación sigue.
 *
 * <p>En los perfiles {@code dev} y {@code demo} el servidor por defecto es el Mailpit de Docker
 * Compose, que recibe todo y no lo reenvía: los datos de demostración tienen emails reales.
 */
@Slf4j
@Component
public class SmtpMailer implements Mailer {

    /** El nombre que ve el cliente como remitente. */
    static final String SENDER_NAME = "Zolea";

    private final JavaMailSenderImpl sender;
    private final String from;

    public SmtpMailer(@Value("${zolea.mail.host:}") String host,
                      @Value("${zolea.mail.port:587}") int port,
                      @Value("${zolea.mail.username:}") String username,
                      @Value("${zolea.mail.password:}") String password,
                      @Value("${zolea.mail.from:no-responder@zolea.com}") String from) {
        this.from = from;
        if (!StringUtils.hasText(host)) {
            this.sender = null;
            log.info("Emails apagados: no hay servidor SMTP configurado (MAIL_HOST).");
            return;
        }
        JavaMailSenderImpl impl = new JavaMailSenderImpl();
        impl.setHost(host.strip());
        impl.setPort(port);
        impl.setDefaultEncoding(StandardCharsets.UTF_8.name());
        Properties props = impl.getJavaMailProperties();
        // Que un servidor lento no deje colgado el hilo del envío.
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");
        props.put("mail.smtp.writetimeout", "10000");
        if (StringUtils.hasText(username)) {
            impl.setUsername(username.strip());
            impl.setPassword(password);
            props.put("mail.smtp.auth", "true");
            // Con usuario, el servidor es uno de verdad: la contraseña no viaja en claro.
            props.put("mail.smtp.starttls.enable", "true");
        }
        this.sender = impl;
        log.info("Emails por SMTP en {}:{}", host.strip(), port);
    }

    @Override
    public void send(EmailMessage message) {
        if (sender == null) {
            log.info("No se mandó el email «{}»: no hay servidor SMTP configurado.", message.subject());
            return;
        }
        try {
            MimeMessage mime = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
            helper.setFrom(new InternetAddress(from, SENDER_NAME, StandardCharsets.UTF_8.name()));
            helper.setTo(message.to());
            helper.setSubject(message.subject());
            helper.setText(message.text(), message.html());
            for (EmailMessage.InlineImage image : message.images()) {
                helper.addInline(image.contentId(), new ByteArrayResource(image.bytes()), image.contentType());
            }
            sender.send(mime);
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new MailSendException("No se pudo armar el email «" + message.subject() + "»", e);
        }
    }
}
