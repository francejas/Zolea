package com.zolea.backend;

import com.zolea.backend.mail.EmailMessage;
import com.zolea.backend.models.Booking;
import com.zolea.backend.models.CanceledBy;
import com.zolea.backend.models.Client;
import com.zolea.backend.models.RentalUnit;
import com.zolea.backend.models.Resort;
import com.zolea.backend.models.Status;
import com.zolea.backend.security.JwtUtil;
import com.zolea.backend.security.UserPrincipal;
import com.zolea.backend.services.BookingEmailEvent;
import com.zolea.backend.services.BookingEmailEvent.Kind;
import com.zolea.backend.services.BookingEmailService;
import com.zolea.backend.support.FakeMailer;
import com.zolea.backend.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * La reserva de mostrador con email (GH-99): el email opcional, la confirmación, sumar la reserva a
 * una cuenta desde su enlace y el reenvío y el cambio de email del balneario.
 */
@AutoConfigureMockMvc
@RecordApplicationEvents
@DisplayName("Reserva de mostrador con email — confirmación, sumarla a una cuenta y emails del panel")
class CounterBookingEmailTest extends IntegrationTest {

    private static final String OTRO_EMAIL =
            "Esta reserva se hizo con otro email. Iniciá sesión con ese email para sumarla.";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private BookingEmailService emailService;
    @Autowired private FakeMailer mailer;
    @Autowired private ApplicationEvents events;

    private Resort resort;
    private RentalUnit unit;
    private Client admin;
    private Client marta;

    @BeforeEach
    void setUp() {
        mailer.reset();
        resort = aResort();
        resort.setName("Playa Serena");
        resort.setLocation("Av. Costanera 123, Mar del Plata");
        resort.setContactPhone("+54 9 223 555-0100");
        resortRepository.save(resort);
        unit = aUnitIn(resort, new BigDecimal("12000.00"));
        admin = anAdminOf(resort);
        marta = aClient();
        marta.setEmail("marta@correo.com");
        clientRepository.save(marta);
    }

    private String bearer(Client client) {
        return "Bearer " + jwtUtil.generateToken(UserPrincipal.de(client));
    }

    /** Una reserva de mostrador confirmada, con el email dado (o sin él si es null). */
    private Booking aCounterBooking(String email) {
        Booking booking = aBooking(null, unit, today().plusDays(5), today().plusDays(7), Status.CONFIRMED,
                now().minusHours(1));
        booking.setTotalPrice(new BigDecimal("36000.00"));
        booking.setWalkInName("Marta Gómez");
        booking.setWalkInDni("31222333");
        booking.setWalkInEmail(email);
        aGuest(booking, "Marta Gómez", "31222333");
        return bookingRepository.save(booking);
    }

    private org.springframework.test.web.servlet.ResultActions claim(Booking booking, Client who) throws Exception {
        syncWithDatabase();
        return mockMvc.perform(post("/api/bookings/link/" + booking.getPublicCode() + "/claim")
                .header("Authorization", bearer(who)));
    }

    private Booking reload(Booking booking) {
        syncWithDatabase();
        entityManager.clear();
        return bookingRepository.findById(booking.getId()).orElseThrow();
    }

    private EmailMessage send(Booking booking, Kind kind) {
        syncWithDatabase();
        emailService.send(new BookingEmailEvent(booking.getId(), kind));
        assertThat(mailer.sent).hasSize(1);
        return mailer.sent.getFirst();
    }

    // ---------------------------------------------------------------------
    // El email en la reserva de mostrador
    // ---------------------------------------------------------------------

    private String walkInBody(String emailField) {
        return """
                {"startDate":"%s","endDate":"%s","rentalUnitId":%d,"walkInName":"Marta Gómez",
                 "walkInDni":"31222333","guests":[]%s}"""
                .formatted(today().plusDays(5), today().plusDays(6), unit.getIdRentalUnit(), emailField);
    }

    @Test
    @DisplayName("el mostrador guarda el email, y al confirmar pide el email de confirmación")
    void walkIn_withEmail_requestsTheConfirmation() throws Exception {
        syncWithDatabase();

        String json = mockMvc.perform(post("/api/bookings/walkin")
                        .header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content(walkInBody(",\"walkInEmail\":\"marta@correo.com\"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.booking.walkInEmail").value("marta@correo.com"))
                .andReturn().getResponse().getContentAsString();

        long id = ((Number) com.jayway.jsonpath.JsonPath.read(json, "$.booking.id")).longValue();
        assertThat(events.stream(BookingEmailEvent.class).toList())
                .containsExactly(new BookingEmailEvent(id, Kind.CONFIRMED));
    }

    @Test
    @DisplayName("sin email la reserva se guarda como hoy, sin guardar ni mandar nada")
    void walkIn_withoutEmail_isAsBefore() throws Exception {
        syncWithDatabase();

        mockMvc.perform(post("/api/bookings/walkin")
                        .header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content(walkInBody("")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.booking.walkInEmail").doesNotExist());
        Booking saved = bookingRepository.findAll().getFirst();
        assertThat(saved.getWalkInEmail()).isNull();

        // El aviso se pide igual (como siempre), pero sin a quién mandárselo no sale nada.
        emailService.send(new BookingEmailEvent(saved.getId(), Kind.CONFIRMED));
        assertThat(mailer.sent).isEmpty();
    }

    @Test
    @DisplayName("un email vacío cuenta como no cargado, y uno mal escrito se rechaza con 400")
    void walkIn_blankOrInvalidEmail() throws Exception {
        syncWithDatabase();

        mockMvc.perform(post("/api/bookings/walkin")
                        .header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content(walkInBody(",\"walkInEmail\":\"\"")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.booking.walkInEmail").doesNotExist());

        mockMvc.perform(post("/api/bookings/walkin")
                        .header("Authorization", bearer(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content(walkInBody(",\"walkInEmail\":\"marta-sin-arroba\"")))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("la reserva web no acepta el email de mostrador")
    void webBooking_rejectsWalkInEmail() throws Exception {
        syncWithDatabase();

        mockMvc.perform(post("/api/bookings").header("Authorization", bearer(marta))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"startDate":"%s","endDate":"%s","clientId":%d,"rentalUnitId":%d,
                                 "walkInEmail":"otro@correo.com"}"""
                                .formatted(today().plusDays(5), today().plusDays(6), marta.getIdClient(),
                                        unit.getIdRentalUnit())))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------------
    // Los emails
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("la confirmación va al email de la reserva, con el total, los QR, el enlace y los dos botones")
    void confirmation_goesToTheCounterEmail() {
        Booking booking = aCounterBooking("marta@correo.com");

        EmailMessage email = send(booking, Kind.CONFIRMED);

        assertThat(email.to()).isEqualTo("marta@correo.com");
        assertThat(email.images()).hasSize(1);
        assertThat(email.html())
                .contains("Total").doesNotContain("Total pagado").doesNotContain("MercadoPago")
                .contains("Se cobró en el mostrador")
                .contains("/booking-link/" + booking.getPublicCode())
                .contains("Creá tu cuenta").contains("/register?booking=" + booking.getPublicCode())
                .contains("Ya tengo cuenta").contains("/booking-link/" + booking.getPublicCode() + "/claim")
                .contains("Para cancelar o cambiar algo, hablá con el balneario")
                .contains("+54 9 223 555-0100");
        assertThat(email.text()).contains("Creá tu cuenta").contains("Ya tengo cuenta");
    }

    @Test
    @DisplayName("sin email cargado no sale nada")
    void noEmail_sendsNothing() {
        Booking booking = aCounterBooking(null);

        syncWithDatabase();
        emailService.send(new BookingEmailEvent(booking.getId(), Kind.CONFIRMED));

        assertThat(mailer.sent).isEmpty();
    }

    @Test
    @DisplayName("el recordatorio y la cancelación del balneario también le llegan, y la de mostrador habla del balneario y no de MercadoPago")
    void reminderAndCancellation_reachIt() {
        Booking booking = aCounterBooking("marta@correo.com");
        send(booking, Kind.REMINDER);
        assertThat(mailer.sent.getFirst().to()).isEqualTo("marta@correo.com");

        mailer.reset();
        booking.setStatus(Status.CANCELED);
        booking.setCanceledBy(CanceledBy.ADMIN);
        booking.setRefundAmount(new BigDecimal("36000.00"));
        bookingRepository.save(booking);
        EmailMessage canceled = send(booking, Kind.CANCELED);
        assertThat(canceled.to()).isEqualTo("marta@correo.com");
        assertThat(canceled.html()).contains("el reintegro lo arreglás con el balneario")
                .doesNotContain("MercadoPago");
    }

    @Test
    @DisplayName("al sumarse a una cuenta, la confirmación ya no ofrece los botones y los emails van a la cuenta")
    void afterClaim_emailsGoToTheAccount() throws Exception {
        Booking booking = aCounterBooking("marta@correo.com");
        claim(booking, marta).andExpect(status().isOk());
        mailer.reset();

        EmailMessage email = send(booking, Kind.REMINDER);

        assertThat(email.to()).isEqualTo("marta@correo.com");
        EmailMessage confirmation = sendAgain(booking);
        assertThat(confirmation.html()).doesNotContain("Creá tu cuenta");
    }

    private EmailMessage sendAgain(Booking booking) {
        mailer.reset();
        return send(booking, Kind.CONFIRMED);
    }

    // ---------------------------------------------------------------------
    // La página del enlace
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("el enlace de una reserva de mostrador dice que lo es y trae el email y el nombre para el registro")
    void link_ofACounterBooking() throws Exception {
        Booking booking = aCounterBooking("marta@correo.com");
        syncWithDatabase();

        mockMvc.perform(get("/api/bookings/link/" + booking.getPublicCode()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counterBooking").value(true))
                .andExpect(jsonPath("$.claimable").value(true))
                .andExpect(jsonPath("$.claimEmail").value("marta@correo.com"))
                .andExpect(jsonPath("$.claimName").value("Marta Gómez"))
                .andExpect(jsonPath("$.guests.length()").value(1))
                .andExpect(content().string(not(containsString("31222333"))));
    }

    @Test
    @DisplayName("una reserva común no se puede sumar y no filtra ningún email")
    void link_ofARegularBooking_isNotClaimable() throws Exception {
        Booking booking = aBooking(marta, unit, today().plusDays(5), today().plusDays(7), Status.CONFIRMED, now());
        syncWithDatabase();

        mockMvc.perform(get("/api/bookings/link/" + booking.getPublicCode()))
                .andExpect(jsonPath("$.counterBooking").value(false))
                .andExpect(jsonPath("$.claimable").value(false))
                .andExpect(jsonPath("$.claimEmail").doesNotExist());
    }

    @Test
    @DisplayName("una reserva cancelada o ya sumada deja de ser sumable y no muestra el email")
    void link_cancelledOrClaimed_isNotClaimable() throws Exception {
        Booking cancelled = aCounterBooking("marta@correo.com");
        cancelled.setStatus(Status.CANCELED);
        bookingRepository.save(cancelled);
        syncWithDatabase();
        mockMvc.perform(get("/api/bookings/link/" + cancelled.getPublicCode()))
                .andExpect(jsonPath("$.claimable").value(false))
                .andExpect(jsonPath("$.claimEmail").doesNotExist());

        Booking claimed = aCounterBooking("marta@correo.com");
        claim(claimed, marta).andExpect(status().isOk());
        mockMvc.perform(get("/api/bookings/link/" + claimed.getPublicCode()))
                .andExpect(jsonPath("$.counterBooking").value(true))
                .andExpect(jsonPath("$.claimable").value(false))
                .andExpect(jsonPath("$.claimEmail").doesNotExist());
    }

    // ---------------------------------------------------------------------
    // Sumarla a una cuenta (sesión iniciada)
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("con el mismo email la reserva queda en la cuenta, aparece en Mis reservas y deja de figurar sin cuenta")
    void claim_sameEmail() throws Exception {
        Booking booking = aCounterBooking("marta@correo.com");
        String qr = booking.getGuests().getFirst().getQrToken();

        claim(booking, marta).andExpect(status().isOk())
                .andExpect(jsonPath("$.idClient").value(marta.getIdClient()))
                .andExpect(jsonPath("$.claimedAt").exists());

        Booking saved = reload(booking);
        assertThat(saved.getClient().getIdClient()).isEqualTo(marta.getIdClient());
        assertThat(saved.isWalkIn()).isFalse();
        assertThat(saved.getGuests().getFirst().getQrToken()).isEqualTo(qr);
        mockMvc.perform(get("/api/bookings/client/" + marta.getIdClient()).header("Authorization", bearer(marta)))
                .andExpect(jsonPath("$[0].id").value(booking.getId()));
        mockMvc.perform(get("/api/clients").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].walkIn").value(false))
                .andExpect(jsonPath("$[0].idClient").value(marta.getIdClient()));
        // El enlace sigue sirviendo, con los mismos QR.
        mockMvc.perform(get("/api/bookings/link/" + booking.getPublicCode()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guests[0].qrToken").value(qr));
    }

    @Test
    @DisplayName("la comparación ignora mayúsculas y espacios")
    void claim_ignoresCaseAndSpaces() throws Exception {
        Booking booking = aCounterBooking("  Marta@Correo.COM ");

        claim(booking, marta).andExpect(status().isOk());

        assertThat(reload(booking).getClient().getIdClient()).isEqualTo(marta.getIdClient());
    }

    @Test
    @DisplayName("con otro email no la suma y avisa con el texto del issue")
    void claim_otherEmail() throws Exception {
        Booking booking = aCounterBooking("marta@correo.com");
        Client otra = aClient();

        claim(booking, otra).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OTRO_EMAIL));

        Booking saved = reload(booking);
        assertThat(saved.isWalkIn()).isTrue();
        assertThat(saved.getClaimedAt()).isNull();
    }

    @Test
    @DisplayName("repetirla con la misma cuenta no hace nada y no es error")
    void claim_twiceWithTheSameAccount() throws Exception {
        Booking booking = aCounterBooking("marta@correo.com");
        claim(booking, marta).andExpect(status().isOk());
        var claimedAt = reload(booking).getClaimedAt();

        claim(booking, marta).andExpect(status().isOk());

        assertThat(reload(booking).getClaimedAt()).isEqualTo(claimedAt);
    }

    @Test
    @DisplayName("una vez sumada, otra cuenta no la puede sumar")
    void claim_alreadyInAnotherAccount() throws Exception {
        Booking booking = aCounterBooking("marta@correo.com");
        claim(booking, marta).andExpect(status().isOk());
        Client otra = aClient();

        claim(booking, otra).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Esta reserva ya está en otra cuenta."));

        assertThat(reload(booking).getClient().getIdClient()).isEqualTo(marta.getIdClient());
    }

    @Test
    @DisplayName("una reserva cancelada no se puede sumar")
    void claim_cancelled() throws Exception {
        Booking booking = aCounterBooking("marta@correo.com");
        booking.setStatus(Status.CANCELED);
        bookingRepository.save(booking);

        claim(booking, marta).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("cancelada")));

        assertThat(reload(booking).isClaimed()).isFalse();
    }

    @Test
    @DisplayName("sin email cargado no hay con qué sumarla")
    void claim_withoutEmailOnTheBooking() throws Exception {
        Booking booking = aCounterBooking(null);

        claim(booking, marta).andExpect(status().isBadRequest());

        assertThat(reload(booking).isClaimed()).isFalse();
    }

    @Test
    @DisplayName("no se suma sola por coincidir el email: coincidir el email sin el enlace no hace nada")
    void claim_neverHappensByEmailAlone() {
        Booking booking = aCounterBooking("marta@correo.com");
        syncWithDatabase();

        // Una cuenta con ese email ya existe (marta) y no se llevó la reserva.
        assertThat(reload(booking).isClaimed()).isFalse();
        assertThat(bookingRepository.findByClientId(marta.getIdClient())).isEmpty();
    }

    @Test
    @DisplayName("sin sesión pide iniciar sesión (401), un administrador no puede (403) y un código inventado da 404")
    void claim_authAndUnknownCode() throws Exception {
        Booking booking = aCounterBooking("marta@correo.com");
        syncWithDatabase();

        mockMvc.perform(post("/api/bookings/link/" + booking.getPublicCode() + "/claim"))
                .andExpect(status().isUnauthorized());
        claim(booking, admin).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/bookings/link/codigo-que-no-existe/claim").header("Authorization", bearer(marta)))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------------
    // Sumarla al registrarse
    // ---------------------------------------------------------------------

    private MockHttpServletRequestBuilder register(String email, String code, String phone) {
        return post("/api/clients").contentType(MediaType.APPLICATION_JSON).content("""
                {"firstName":"Marta","lastName":"Gómez","email":"%s","password":"clave123","phone":"%s",
                 "dni":"3%s","bookingCode":%s}""".formatted(email, phone, phone,
                code == null ? "null" : "\"" + code + "\""));
    }

    @Test
    @DisplayName("registrarse con el código y el email de la reserva deja la reserva en la cuenta nueva")
    void register_withTheCodeAndTheSameEmail() throws Exception {
        Booking booking = aCounterBooking("nueva@correo.com");
        syncWithDatabase();

        mockMvc.perform(register("nueva@correo.com", booking.getPublicCode(), "1155550001"))
                .andExpect(status().isCreated());

        Booking saved = reload(booking);
        assertThat(saved.getClient().getEmail()).isEqualTo("nueva@correo.com");
        assertThat(saved.isClaimed()).isTrue();
        assertThat(saved.isWalkIn()).isFalse();
    }

    @Test
    @DisplayName("registrarse con el código pero con otro email se rechaza entero: no queda cuenta ni suma")
    void register_withTheCodeAndAnotherEmail() throws Exception {
        Booking booking = aCounterBooking("nueva@correo.com");
        syncWithDatabase();

        mockMvc.perform(register("intrusa@correo.com", booking.getPublicCode(), "1155550002"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OTRO_EMAIL));

        assertThat(clientRepository.findByEmail("intrusa@correo.com")).isEmpty();
        assertThat(reload(booking).isClaimed()).isFalse();
    }

    @Test
    @DisplayName("registrarse con el mismo email pero sin el código no suma nada")
    void register_withoutTheCode_doesNotClaim() throws Exception {
        Booking booking = aCounterBooking("nueva@correo.com");
        syncWithDatabase();

        mockMvc.perform(register("nueva@correo.com", null, "1155550003")).andExpect(status().isCreated());

        assertThat(reload(booking).isClaimed()).isFalse();
        assertThat(reload(booking).isWalkIn()).isTrue();
    }

    @Test
    @DisplayName("registrarse con el código de una reserva cancelada, de otra cuenta o inventado se rechaza")
    void register_withACodeThatDoesNotServe() throws Exception {
        Booking cancelled = aCounterBooking("nueva@correo.com");
        cancelled.setStatus(Status.CANCELED);
        bookingRepository.save(cancelled);
        Booking claimed = aCounterBooking("marta@correo.com");
        claim(claimed, marta).andExpect(status().isOk());
        syncWithDatabase();

        mockMvc.perform(register("nueva@correo.com", cancelled.getPublicCode(), "1155550004"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(register("nueva@correo.com", claimed.getPublicCode(), "1155550004"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(register("nueva@correo.com", "codigo-inventado", "1155550004"))
                .andExpect(status().isBadRequest());

        assertThat(clientRepository.findByEmail("nueva@correo.com")).isEmpty();
    }

    // ---------------------------------------------------------------------
    // Reenviar y cambiar el email desde el panel
    // ---------------------------------------------------------------------

    @Test
    @DisplayName("reenviar pide otra vez la confirmación")
    void resend() throws Exception {
        Booking booking = aCounterBooking("marta@correo.com");
        syncWithDatabase();

        mockMvc.perform(post("/api/bookings/" + booking.getId() + "/resend-email")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isNoContent());

        assertThat(events.stream(BookingEmailEvent.class).toList())
                .containsExactly(new BookingEmailEvent(booking.getId(), Kind.CONFIRMED));
    }

    @Test
    @DisplayName("reenviar sin email cargado, ya sumada o cancelada da 400")
    void resend_whenItDoesNotApply() throws Exception {
        Booking withoutEmail = aCounterBooking(null);
        Booking claimed = aCounterBooking("marta@correo.com");
        claim(claimed, marta).andExpect(status().isOk());
        Booking cancelled = aCounterBooking("marta@correo.com");
        cancelled.setStatus(Status.CANCELED);
        bookingRepository.save(cancelled);
        syncWithDatabase();

        for (Booking booking : List.of(withoutEmail, claimed, cancelled)) {
            mockMvc.perform(post("/api/bookings/" + booking.getId() + "/resend-email")
                            .header("Authorization", bearer(admin)))
                    .andExpect(status().isBadRequest());
        }
        assertThat(events.stream(BookingEmailEvent.class).toList()).isEmpty();
    }

    private MockHttpServletRequestBuilder changeEmail(Booking booking, Client who, String email) {
        return patch("/api/bookings/" + booking.getId() + "/email").header("Authorization", bearer(who))
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\"}");
    }

    @Test
    @DisplayName("cambiar el email lo guarda, renueva el código (el enlace viejo deja de servir) y reenvía la confirmación")
    void changeEmail() throws Exception {
        Booking booking = aCounterBooking("equivocado@correo.com");
        String oldCode = booking.getPublicCode();
        syncWithDatabase();

        mockMvc.perform(changeEmail(booking, admin, "marta@correo.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.walkInEmail").value("marta@correo.com"));

        Booking saved = reload(booking);
        assertThat(saved.getWalkInEmail()).isEqualTo("marta@correo.com");
        assertThat(saved.getPublicCode()).isNotEqualTo(oldCode);
        assertThat(events.stream(BookingEmailEvent.class).toList())
                .containsExactly(new BookingEmailEvent(booking.getId(), Kind.CONFIRMED));
        mockMvc.perform(get("/api/bookings/link/" + oldCode)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/bookings/link/" + saved.getPublicCode())).andExpect(status().isOk());
        // La confirmación sale a la dirección nueva y con el enlace nuevo.
        EmailMessage email = send(saved, Kind.CONFIRMED);
        assertThat(email.to()).isEqualTo("marta@correo.com");
        assertThat(email.html()).contains(saved.getPublicCode()).doesNotContain(oldCode);
    }

    @Test
    @DisplayName("el código viejo tampoco sirve para sumar la reserva")
    void changeEmail_oldCodeCannotClaim() throws Exception {
        Booking booking = aCounterBooking("equivocado@correo.com");
        String oldCode = booking.getPublicCode();
        syncWithDatabase();
        mockMvc.perform(changeEmail(booking, admin, "marta@correo.com")).andExpect(status().isOk());

        mockMvc.perform(post("/api/bookings/link/" + oldCode + "/claim").header("Authorization", bearer(marta)))
                .andExpect(status().isNotFound());
        mockMvc.perform(register("marta2@correo.com", oldCode, "1155550005"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("cambiar el email de una reserva ya sumada a una cuenta, o con un email mal escrito, da 400")
    void changeEmail_whenItDoesNotApply() throws Exception {
        Booking booking = aCounterBooking("marta@correo.com");
        syncWithDatabase();
        mockMvc.perform(changeEmail(booking, admin, "sin-arroba")).andExpect(status().isBadRequest());
        claim(booking, marta).andExpect(status().isOk());

        mockMvc.perform(changeEmail(booking, admin, "otro@correo.com")).andExpect(status().isBadRequest());

        assertThat(reload(booking).getWalkInEmail()).isEqualTo("marta@correo.com");
    }

    @Test
    @DisplayName("las reservas de otro balneario dan 404 al reenviar y al cambiar el email, y nada cambia")
    void panel_otherResort_is404() throws Exception {
        Booking booking = aCounterBooking("marta@correo.com");
        String code = booking.getPublicCode();
        Client otherAdmin = anAdminOf(aResort());
        syncWithDatabase();

        mockMvc.perform(post("/api/bookings/" + booking.getId() + "/resend-email")
                        .header("Authorization", bearer(otherAdmin)))
                .andExpect(status().isNotFound());
        mockMvc.perform(changeEmail(booking, otherAdmin, "otro@correo.com")).andExpect(status().isNotFound());

        Booking saved = reload(booking);
        assertThat(saved.getWalkInEmail()).isEqualTo("marta@correo.com");
        assertThat(saved.getPublicCode()).isEqualTo(code);
        assertThat(events.stream(BookingEmailEvent.class).toList()).isEmpty();
    }

    @Test
    @DisplayName("un cliente no puede reenviar ni cambiar el email (403)")
    void panel_aClient_is403() throws Exception {
        Booking booking = aCounterBooking("marta@correo.com");
        syncWithDatabase();

        mockMvc.perform(post("/api/bookings/" + booking.getId() + "/resend-email")
                        .header("Authorization", bearer(marta)))
                .andExpect(status().isForbidden());
        mockMvc.perform(changeEmail(booking, marta, "otro@correo.com")).andExpect(status().isForbidden());
    }
}
