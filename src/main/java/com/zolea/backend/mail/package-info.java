/**
 * Los emails de Zolea (GH-98).
 *
 * <p>Está armado como el cobro y la IA: {@link com.zolea.backend.mail.Mailer} declara lo que la
 * aplicación necesita —mandar un email— y {@link com.zolea.backend.mail.SmtpMailer} es el único
 * archivo que sabe que sale por SMTP. Las pruebas lo reemplazan por uno de mentira que guarda los
 * emails para revisarlos.
 *
 * <p>Sin servidor configurado no se manda nada y la aplicación anda igual: queda anotado en el log.
 */
package com.zolea.backend.mail;
