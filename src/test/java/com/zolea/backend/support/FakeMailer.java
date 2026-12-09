package com.zolea.backend.support;

import com.zolea.backend.mail.EmailMessage;
import com.zolea.backend.mail.Mailer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * El envío de emails de mentira (GH-98): guarda cada email para revisarlo, sin red. Se le puede
 * pedir que falle, como un servidor de correo caído.
 *
 * <p>La importa {@link IntegrationTest}, así que está en todas las pruebas de integración. Es la
 * misma instancia para todas las que comparten el contexto: las que la usan llaman a
 * {@link #reset()} antes de empezar.
 */
public class FakeMailer implements Mailer {

    /** Los emails que salieron, en orden. */
    public final List<EmailMessage> sent = new CopyOnWriteArrayList<>();

    private volatile boolean down;

    /** Sin emails anotados y con el servidor andando. */
    public void reset() {
        sent.clear();
        down = false;
    }

    /** Desde ahora, cada envío falla como con el servidor de correo caído. */
    public void goDown() {
        down = true;
    }

    @Override
    public void send(EmailMessage message) {
        if (down) {
            throw new IllegalStateException("El servidor de correo de mentira está caído");
        }
        sent.add(message);
    }

    @TestConfiguration
    public static class Config {
        @Bean
        @Primary
        FakeMailer fakeMailer() {
            return new FakeMailer();
        }
    }
}
