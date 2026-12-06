package com.zolea.backend.services;

import com.zolea.backend.mail.EmailMessage;
import com.zolea.backend.mail.EmailMessage.InlineImage;
import com.zolea.backend.mail.QrImages;
import com.zolea.backend.models.Booking;
import com.zolea.backend.models.CanceledBy;
import com.zolea.backend.models.Guest;
import com.zolea.backend.models.RentalUnit;
import com.zolea.backend.models.Resort;
import com.zolea.backend.models.UnitType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * El contenido de los emails de la reserva (GH-98): el asunto, el HTML y su versión en texto.
 *
 * <p>Todos comparten el mismo formato: arriba, que es un email automático; al pie, a quién escribir
 * por la reserva (el contacto público del balneario, si lo cargó) y por un problema con Zolea (el
 * email de soporte del {@code .env}). El HTML es simple, de una columna y con los estilos en línea,
 * que es lo único que respetan todos los programas de correo; los colores son los valores de
 * {@code tokens.css}. Las mezclas con transparencia de los tokens (las líneas) van ya resueltas
 * sobre espuma, porque varios programas no entienden {@code rgb(... / alfa)}.
 */
@Component
public class BookingEmailContent {

    // --- Colores de tokens.css ---
    private static final String CREAM = "#FAF3E3";
    private static final String FOAM = "#FFFCF6";
    private static final String INK = "#482A1D";
    private static final String INK_SOFT = "#6B5244";
    private static final String CORAL = "#E1755A";
    private static final String CORAL_TEXT = "#AA442B";
    private static final String SAND_SOFT = "#F0E0C4";
    /** --color-line (tinta al 16 %) sobre espuma. */
    private static final String LINE = "#E2DAD3";
    /** --color-line-strong (tinta al 35 %) sobre espuma. */
    private static final String LINE_STRONG = "#BFB3AA";

    private static final String FONT_DISPLAY = "'Young Serif', Georgia, 'Times New Roman', serif";
    private static final String FONT_BODY = "'Hanken Grotesk', Arial, Helvetica, sans-serif";
    private static final String FONT_MONO = "'JetBrains Mono', 'Courier New', monospace";

    /** El QR se dibuja al doble del tamaño en que se muestra, para que se vea nítido. */
    private static final int QR_SHOWN = 200;
    private static final int QR_PIXELS = QR_SHOWN * 2;

    private static final String[] WEEKDAYS =
            {"lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo"};
    private static final String[] MONTHS = {"enero", "febrero", "marzo", "abril", "mayo", "junio",
            "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre"};

    private final String frontendUrl;
    private final String supportEmail;
    private final Clock clock;

    public BookingEmailContent(@Value("${FRONTEND_URL:http://localhost:4200}") String frontendUrl,
                               @Value("${zolea.mail.support:soporte@zolea.com}") String supportEmail,
                               Clock clock) {
        this.frontendUrl = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
        this.supportEmail = supportEmail;
        this.clock = clock;
    }

    /** El email de ese tipo para esa reserva, dirigido a {@code to}. */
    public EmailMessage build(BookingEmailEvent.Kind kind, Booking booking, String to) {
        return switch (kind) {
            case CONFIRMED -> confirmed(booking, to);
            case CANCELED -> canceled(booking, to);
            case REMINDER -> reminder(booking, to);
            case EXPIRED -> expired(booking, to);
        };
    }

    // ---------------------------------------------------------------------
    // Los cuatro emails
    // ---------------------------------------------------------------------

    private EmailMessage confirmed(Booking booking, String to) {
        Resort resort = resort(booking);
        Email email = new Email("Tu reserva en " + resort.getName() + " está confirmada");
        email.preheader("Tus entradas con QR para " + resort.getName() + ", " + dateRange(booking) + ".");
        email.head("Reserva " + number(booking), "Confirmada", "#DCEBD8", "#245536",
                "Tu reserva en " + resort.getName() + " está confirmada");
        boolean counter = booking.madeAtCounter();
        email.paragraph(counter
                ? "Se cobró en el mostrador. En la entrada mostrá el QR de cada persona: sirve todos los días de la estadía."
                : "Ya está paga. En la entrada mostrá el QR de cada persona: sirve todos los días de la estadía.");
        email.facts(List.of(
                new String[]{"Balneario", resort.getName()},
                new String[]{"Unidad", unitLabel(booking)},
                new String[]{"Fechas", dateRange(booking)},
                new String[]{"Cantidad de días", days(booking)},
                new String[]{counter ? "Total" : "Total pagado", money(booking.getTotalPrice())},
                new String[]{"Número de reserva", number(booking)}));
        email.button("Ver la reserva y las entradas", bookingLink(booking));

        List<Guest> guests = booking.getGuests() == null ? List.of() : booking.getGuests();
        if (!guests.isEmpty()) {
            email.section("Entradas", guests.size() == 1
                    ? "Una entrada. Si no tenés el email a mano en la puerta, abrí el enlace de la reserva."
                    : guests.size() + " entradas, una por persona. Cada una entra con su QR.");
            int index = 1;
            for (Guest guest : guests) {
                email.ticket("qr-" + index, guest.getFullName(), QrImages.png(guest.getQrToken(), QR_PIXELS));
                index++;
            }
        }

        email.section("Cómo llegar", null);
        email.paragraph(resort.getLocation());
        email.link("Abrir en Google Maps", mapsUrl(resort));

        if (counter) {
            // La reserva de mostrador se cobró ahí: los cambios y los reintegros los arregla el balneario.
            email.section("Si tenés que cancelar o cambiar algo", null);
            email.paragraph("Para cancelar o cambiar algo, hablá con el balneario. Sus datos están al final de este email.");
            if (booking.isWalkIn()) {
                email.section("Guardala en tu cuenta",
                        "Con una cuenta de Zolea tenés esta reserva en Mis reservas y podés calificar tu estadía.");
                email.button("Creá tu cuenta", registerLink(booking));
                email.link("Ya tengo cuenta", claimLink(booking));
            }
            return email.build(to, booking);
        }
        email.section("Si tenés que cancelar", null);
        email.paragraph("Cancelando hasta dos días antes de la entrada te devolvemos el 100 %; el día anterior, "
                + "el 50 %; desde el día de entrada ya no se puede cancelar. Se cancela desde Mis reservas.");
        email.link("Leé la política de cancelación completa", frontendUrl + "/cancellation-policy");
        return email.build(to, booking);
    }

    private EmailMessage canceled(Booking booking, String to) {
        Resort resort = resort(booking);
        boolean byResort = booking.getCanceledBy() == CanceledBy.ADMIN;
        String title = byResort
                ? resort.getName() + " canceló tu reserva"
                : "Cancelaste tu reserva en " + resort.getName();
        Email email = new Email("Se canceló tu reserva en " + resort.getName());
        // Lo de mostrador se pagó ahí: el reintegro no pasa por MercadoPago, lo arregla el balneario.
        String refund = booking.madeAtCounter()
                ? "Pagaste en el mostrador: el reintegro lo arreglás con el balneario."
                : refundLine(booking);
        email.preheader(byResort ? "La canceló el balneario. " + refund : refund);
        email.head("Reserva " + number(booking), "Cancelada", "#E9E1D3", INK_SOFT, title);
        email.facts(List.of(
                new String[]{"Unidad", unitLabel(booking)},
                new String[]{"Fechas", dateRange(booking)},
                new String[]{"Canceló", byResort ? "El balneario" : "Vos"}));
        email.callout(refund);
        email.paragraph("La " + unitLabel(booking) + " quedó libre para esos días. Si querés, podés volver a reservar.");
        email.button("Volver a reservar en " + resort.getName(), resortLink(resort));
        return email.build(to, booking);
    }

    private EmailMessage reminder(Booking booking, String to) {
        Resort resort = resort(booking);
        Email email = new Email("Mañana vas a " + resort.getName());
        email.preheader("Tu reserva empieza mañana: " + unitLabel(booking) + ". Tené a mano las entradas.");
        email.head("Reserva " + number(booking), "Mañana", "#C2E5F1", INK,
                "Mañana empieza tu reserva en " + resort.getName());
        email.facts(List.of(
                new String[]{"Unidad", unitLabel(booking)},
                new String[]{"Fechas", dateRange(booking)}));
        email.paragraph("En la entrada mostrá el QR de cada persona. Están en el enlace de la reserva, sin iniciar sesión.");
        email.button("Ver las entradas", bookingLink(booking));
        return email.build(to, booking);
    }

    private EmailMessage expired(Booking booking, String to) {
        Resort resort = resort(booking);
        Email email = new Email("Tu reserva en " + resort.getName() + " venció");
        email.preheader("Venció porque no se completó el pago.");
        email.head("Reserva " + number(booking), "Vencida", "#E9E1D3", INK_SOFT,
                "Tu reserva venció porque no se completó el pago");
        email.facts(List.of(
                new String[]{"Balneario", resort.getName()},
                new String[]{"Unidad", unitLabel(booking)},
                new String[]{"Fechas", dateRange(booking)}));
        email.paragraph("Había una hora para pagarla y no se cobró nada. La unidad volvió a quedar libre: "
                + "si todavía querés ir, reservá de nuevo.");
        email.button("Volver a reservar en " + resort.getName(), resortLink(resort));
        return email.build(to, booking);
    }

    // ---------------------------------------------------------------------
    // Lo que comparten
    // ---------------------------------------------------------------------

    /** El reintegro calculado, o que no había nada que devolver. */
    static String refundLine(Booking booking) {
        BigDecimal refund = booking.getRefundAmount();
        if (refund == null) {
            return "No estaba pagada, así que no hay nada que devolver.";
        }
        return "Te devolvemos " + money(refund) + " (" + percent(refund, booking.getTotalPrice())
                + " % de lo que pagaste). El reintegro llega por MercadoPago.";
    }

    private static String percent(BigDecimal part, BigDecimal total) {
        if (total == null || total.signum() == 0) {
            return "100";
        }
        return part.multiply(BigDecimal.valueOf(100)).divide(total, 0, RoundingMode.HALF_UP).toPlainString();
    }

    /** El enlace propio de la reserva: la página pública con los QR. */
    public String bookingLink(Booking booking) {
        return frontendUrl + "/booking-link/" + booking.getPublicCode();
    }

    /** «Creá tu cuenta» (GH-99): el registro con el email de la reserva y su código. */
    private String registerLink(Booking booking) {
        return frontendUrl + "/register?booking=" + booking.getPublicCode();
    }

    /** «Ya tengo cuenta» (GH-99): inicia sesión y suma la reserva a la cuenta. */
    private String claimLink(Booking booking) {
        return bookingLink(booking) + "/claim";
    }

    private String resortLink(Resort resort) {
        return frontendUrl + "/resorts/" + resort.getIdResort();
    }

    /** Como {@code mapsUrl} del front: Google Maps busca el nombre y la dirección. */
    static String mapsUrl(Resort resort) {
        String query = resort.getName().strip() + ", " + resort.getLocation().strip();
        return "https://www.google.com/maps/search/?api=1&query="
                + URLEncoder.encode(query, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static Resort resort(Booking booking) {
        return booking.getRentalUnit().getResort();
    }

    /** «#0047», como el front. */
    static String number(Booking booking) {
        return "#" + String.format("%04d", booking.getId());
    }

    /** «Sombrilla A-03». */
    static String unitLabel(Booking booking) {
        RentalUnit unit = booking.getRentalUnit();
        return (unit.getType() == UnitType.TENT ? "Carpa" : "Sombrilla") + " " + unit.getIdentifier();
    }

    private static String days(Booking booking) {
        long days = booking.occupiedDays();
        return days == 1 ? "1 día" : days + " días";
    }

    /** «$ 36.000», o «$ 8.500,50» si tiene centavos: el mismo formato que el front. */
    static String money(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.ROOT);
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        boolean whole = amount.stripTrailingZeros().scale() <= 0;
        DecimalFormat format = new DecimalFormat(whole ? "#,##0" : "#,##0.00", symbols);
        return "$ " + format.format(amount);
    }

    /** «sábado 10 de enero → lunes 12 de enero», con el año solo si no es el actual. */
    String dateRange(Booking booking) {
        if (booking.getStartDate().equals(booking.getEndDate())) {
            return date(booking.getStartDate());
        }
        return date(booking.getStartDate()) + " → " + date(booking.getEndDate());
    }

    private String date(LocalDate date) {
        String text = WEEKDAYS[date.getDayOfWeek().getValue() - 1] + " " + date.getDayOfMonth()
                + " de " + MONTHS[date.getMonthValue() - 1];
        return date.getYear() == LocalDate.now(clock).getYear() ? text : text + " de " + date.getYear();
    }

    private static String esc(String text) {
        return HtmlUtils.htmlEscape(text == null ? "" : text, StandardCharsets.UTF_8.name());
    }

    /**
     * Un email en armado: va sumando cada bloque a la vez en HTML y en texto, así las dos versiones
     * dicen siempre lo mismo.
     */
    private final class Email {
        private final String subject;
        private final StringBuilder html = new StringBuilder();
        private final StringBuilder text = new StringBuilder();
        private final List<InlineImage> images = new ArrayList<>();
        private String preheader = "";

        Email(String subject) {
            this.subject = subject;
        }

        void preheader(String value) {
            preheader = value;
        }

        void head(String eyebrow, String status, String statusBg, String statusInk, String title) {
            html.append("<tr><td style=\"padding:24px 28px 0;\">")
                    .append("<p style=\"margin:0 0 12px;font:500 11px/1.2 ").append(FONT_MONO)
                    .append(";letter-spacing:0.14em;text-transform:uppercase;color:").append(CORAL_TEXT).append(";\">")
                    .append(esc(eyebrow)).append("</p>")
                    .append("<span style=\"display:inline-block;padding:4px 10px;border-radius:999px;background:")
                    .append(statusBg).append(";color:").append(statusInk).append(";font:600 13px/1.3 ").append(FONT_BODY)
                    .append(";\">").append(esc(status)).append("</span>")
                    .append("<h1 style=\"margin:14px 0 0;font:400 28px/1.15 ").append(FONT_DISPLAY)
                    .append(";color:").append(INK).append(";\">").append(esc(title)).append("</h1>")
                    .append("</td></tr>");
            text.append(eyebrow).append(" · ").append(status).append("\n\n")
                    .append(title).append("\n").append("=".repeat(Math.min(title.length(), 60))).append("\n\n");
        }

        void paragraph(String value) {
            html.append("<tr><td style=\"padding:16px 28px 0;font:400 16px/1.55 ").append(FONT_BODY)
                    .append(";color:").append(INK).append(";\">").append(esc(value)).append("</td></tr>");
            text.append(value).append("\n\n");
        }

        void callout(String value) {
            html.append("<tr><td style=\"padding:20px 28px 0;\">")
                    .append("<div style=\"padding:14px 16px;border-radius:4px;background:").append(SAND_SOFT)
                    .append(";font:600 16px/1.5 ").append(FONT_BODY).append(";color:").append(INK).append(";\">")
                    .append(esc(value)).append("</div></td></tr>");
            text.append(value).append("\n\n");
        }

        void facts(List<String[]> rows) {
            html.append("<tr><td style=\"padding:20px 28px 0;\">")
                    .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
                    .append("style=\"border-collapse:collapse;border-top:1px solid ").append(LINE).append(";\">");
            for (String[] row : rows) {
                html.append("<tr>")
                        .append("<td style=\"padding:10px 12px 10px 0;border-bottom:1px solid ").append(LINE)
                        .append(";font:500 11px/1.4 ").append(FONT_MONO)
                        .append(";letter-spacing:0.14em;text-transform:uppercase;color:").append(INK_SOFT)
                        .append(";vertical-align:top;white-space:nowrap;\">").append(esc(row[0])).append("</td>")
                        .append("<td style=\"padding:10px 0;border-bottom:1px solid ").append(LINE)
                        .append(";font:600 15px/1.4 ").append(FONT_BODY).append(";color:").append(INK)
                        .append(";text-align:right;\">").append(esc(row[1])).append("</td>")
                        .append("</tr>");
                text.append(row[0]).append(": ").append(row[1]).append("\n");
            }
            html.append("</table></td></tr>");
            text.append("\n");
        }

        void button(String label, String url) {
            html.append("<tr><td style=\"padding:24px 28px 0;\">")
                    .append("<a href=\"").append(esc(url)).append("\" style=\"display:inline-block;padding:14px 22px;")
                    .append("border-radius:4px;background:").append(INK).append(";color:").append(FOAM)
                    .append(";font:600 16px/1.2 ").append(FONT_BODY).append(";text-decoration:none;\">")
                    .append(esc(label)).append("</a></td></tr>");
            text.append(label).append(": ").append(url).append("\n\n");
        }

        void link(String label, String url) {
            html.append("<tr><td style=\"padding:8px 28px 0;font:600 16px/1.55 ").append(FONT_BODY).append(";\">")
                    .append("<a href=\"").append(esc(url)).append("\" style=\"color:").append(INK)
                    .append(";text-decoration:underline;\">").append(esc(label)).append("</a></td></tr>");
            text.append(label).append(": ").append(url).append("\n\n");
        }

        void section(String title, String hint) {
            html.append("<tr><td style=\"padding:32px 28px 0;\">")
                    .append("<h2 style=\"margin:0;font:400 24px/1.15 ").append(FONT_DISPLAY).append(";color:")
                    .append(INK).append(";\">").append(esc(title)).append("</h2>");
            if (hint != null) {
                html.append("<p style=\"margin:6px 0 0;font:400 14px/1.5 ").append(FONT_BODY).append(";color:")
                        .append(INK_SOFT).append(";\">").append(esc(hint)).append("</p>");
            }
            html.append("</td></tr>");
            // Después de la lista de entradas falta la línea en blanco que separa una sección de otra.
            if (!text.isEmpty() && !text.toString().endsWith("\n\n")) {
                text.append("\n");
            }
            text.append(title.toUpperCase(Locale.ROOT)).append("\n");
            if (hint != null) {
                text.append(hint).append("\n");
            }
            text.append("\n");
        }

        /** La entrada de una persona: el QR incrustado y su nombre, como la entrada de la app. */
        void ticket(String contentId, String fullName, byte[] png) {
            images.add(new InlineImage(contentId, png, "image/png"));
            html.append("<tr><td style=\"padding:16px 28px 0;\">")
                    .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
                    .append("style=\"border:1px solid ").append(LINE_STRONG).append(";border-radius:4px;background:")
                    .append(FOAM).append(";\"><tr><td align=\"center\" style=\"padding:20px 16px 16px;\">")
                    .append("<img src=\"cid:").append(contentId).append("\" width=\"").append(QR_SHOWN)
                    .append("\" height=\"").append(QR_SHOWN).append("\" alt=\"QR de la entrada de ")
                    .append(esc(fullName)).append("\" style=\"display:block;width:").append(QR_SHOWN)
                    .append("px;max-width:100%;height:auto;border:0;\">")
                    .append("</td></tr><tr><td style=\"padding:0 16px;\">")
                    .append("<div style=\"border-top:2px dashed ").append(LINE_STRONG).append(";\"></div>")
                    .append("</td></tr><tr><td align=\"center\" style=\"padding:14px 16px 18px;font:400 24px/1.15 ")
                    .append(FONT_DISPLAY).append(";color:").append(INK).append(";\">").append(esc(fullName))
                    .append("</td></tr></table></td></tr>");
            text.append("- ").append(fullName).append(" (el QR está en el enlace de la reserva)\n");
        }

        EmailMessage build(String to, Booking booking) {
            return new EmailMessage(to, subject, wrapHtml(booking), wrapText(booking), images);
        }

        private String wrapHtml(Booking booking) {
            StringBuilder page = new StringBuilder();
            page.append("<!DOCTYPE html><html lang=\"es\"><head><meta charset=\"utf-8\">")
                    .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
                    .append("<meta name=\"color-scheme\" content=\"light\"><meta name=\"supported-color-schemes\" content=\"light\">")
                    .append("<title>").append(esc(subject)).append("</title></head>")
                    .append("<body style=\"margin:0;padding:0;background:").append(CREAM).append(";\">")
                    // El texto que los programas muestran al lado del asunto, oculto en el cuerpo.
                    .append("<div style=\"display:none;max-height:0;overflow:hidden;opacity:0;\">")
                    .append(esc(preheader)).append("</div>")
                    .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:")
                    .append(CREAM).append(";\"><tr><td align=\"center\" style=\"padding:20px 12px 32px;\">")
                    .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
                    .append("style=\"max-width:600px;\">")
                    .append("<tr><td style=\"padding:0 4px 12px;font:400 13px/1.4 ").append(FONT_BODY)
                    .append(";color:").append(INK_SOFT).append(";\">")
                    .append("Este es un email automático: no lo respondas.</td></tr>")
                    .append("<tr><td style=\"background:").append(FOAM).append(";border:1px solid ").append(LINE_STRONG)
                    .append(";border-radius:4px;overflow:hidden;\">")
                    .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\">")
                    .append(guard())
                    .append("<tr><td style=\"padding:20px 28px 0;font:400 22px/1 ").append(FONT_DISPLAY)
                    .append(";color:").append(INK).append(";\">Zolea</td></tr>")
                    .append(html)
                    .append("<tr><td style=\"padding:28px 0 0;\"></td></tr>")
                    .append("</table></td></tr>")
                    .append(footerHtml(resort(booking)))
                    .append("</table></td></tr></table></body></html>");
            return page.toString();
        }

        /** La guarda de gajos de la marca, coral y crema, en celdas: los degradados no andan en todos lados. */
        private String guard() {
            StringBuilder cells = new StringBuilder("<tr><td style=\"padding:0;\"><table role=\"presentation\" ")
                    .append("width=\"100%\" cellpadding=\"0\" cellspacing=\"0\"><tr>");
            for (int i = 0; i < 12; i++) {
                cells.append("<td width=\"8.33%\" height=\"14\" style=\"height:14px;font-size:0;line-height:0;background:")
                        .append(i % 2 == 0 ? CORAL : CREAM).append(";\">&nbsp;</td>");
            }
            return cells.append("</tr></table></td></tr>").toString();
        }

        private String footerHtml(Resort resort) {
            StringBuilder footer = new StringBuilder("<tr><td style=\"padding:20px 4px 0;font:400 14px/1.55 ")
                    .append(FONT_BODY).append(";color:").append(INK_SOFT).append(";\">");
            List<String> contact = resortContact(resort);
            if (!contact.isEmpty()) {
                footer.append("<p style=\"margin:0 0 12px;\">Por tu reserva (cambios, cancelaciones, cómo llegar): <strong style=\"color:")
                        .append(INK).append(";\">").append(esc(resort.getName())).append("</strong>");
                if (resort.getContactPhone() != null) {
                    footer.append("<br>Teléfono o WhatsApp: ").append(esc(resort.getContactPhone()));
                }
                if (resort.getContactEmail() != null) {
                    footer.append("<br>Email: <a href=\"mailto:").append(esc(resort.getContactEmail()))
                            .append("\" style=\"color:").append(INK).append(";\">")
                            .append(esc(resort.getContactEmail())).append("</a>");
                }
                footer.append("</p>");
            }
            footer.append("<p style=\"margin:0;\">Por un problema con Zolea: <a href=\"mailto:").append(esc(supportEmail))
                    .append("\" style=\"color:").append(INK).append(";\">").append(esc(supportEmail)).append("</a></p>")
                    .append("</td></tr>");
            return footer.toString();
        }

        private String wrapText(Booking booking) {
            Resort resort = resort(booking);
            StringBuilder page = new StringBuilder("Este es un email automático: no lo respondas.\n\n");
            page.append(text).append("--\n");
            List<String> contact = resortContact(resort);
            if (!contact.isEmpty()) {
                page.append("Por tu reserva (cambios, cancelaciones, cómo llegar): ").append(resort.getName()).append("\n");
                contact.forEach(line -> page.append(line).append("\n"));
                page.append("\n");
            }
            page.append("Por un problema con Zolea: ").append(supportEmail).append("\n");
            return page.toString();
        }

        /** Las líneas del contacto público del balneario; vacía si no cargó ninguno. */
        private List<String> resortContact(Resort resort) {
            List<String> lines = new ArrayList<>();
            if (resort.getContactPhone() != null) {
                lines.add("Teléfono o WhatsApp: " + resort.getContactPhone());
            }
            if (resort.getContactEmail() != null) {
                lines.add("Email: " + resort.getContactEmail());
            }
            return lines;
        }
    }
}
