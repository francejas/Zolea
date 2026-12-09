package com.zolea.backend.services;

// Import corregido a la carpeta correcta
import com.zolea.backend.dtos.booking.BookingRequest;
import com.zolea.backend.dtos.booking.BookingResponse;
import com.zolea.backend.dtos.booking.CancellationResponse;
import com.zolea.backend.dtos.booking.PaymentSummaryResponse;
import com.zolea.backend.dtos.booking.PublicBookingResponse;
import com.zolea.backend.dtos.guest.GuestSummaryResponse;
import com.zolea.backend.exceptions.booking.BookingNotFoundException;
import com.zolea.backend.exceptions.booking.BookingStateException;
import com.zolea.backend.exceptions.booking.UnitNotAvailableException;
import com.zolea.backend.exceptions.client.ClientNotFoundException;
import com.zolea.backend.exceptions.rentalunit.RentalUnitNotFoundException;
import com.zolea.backend.models.*;
import com.zolea.backend.repositories.BookingRepository;
import com.zolea.backend.repositories.ClientRepository;
import com.zolea.backend.repositories.GuestRepository;
import com.zolea.backend.repositories.PaymentRepository;
import com.zolea.backend.repositories.RentalUnitRepository;
import com.zolea.backend.repositories.ReviewRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.springframework.util.StringUtils.hasText;

@Slf4j
/**
 * <p><b>Transacciones:</b> la clase entera es de solo lectura y cada método que escribe lo declara.
 * Antes no había ninguna transacción declarada acá: el mapeo a DTO recorría colecciones LAZY fuera
 * de toda transacción y funcionaba únicamente porque {@code spring.jpa.open-in-view} dejaba la
 * sesión de base abierta durante toda la petición. Es decir, la transacción existía pero no la
 * había decidido nadie, y su límite lo ponía un filtro web.
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BookingService {

    private final BookingRepository bookingRepository;
    private final ClientRepository clientRepository;
    private final RentalUnitRepository rentalUnitRepository;
    private final GuestRepository guestRepository;
    private final ReviewRepository reviewRepository;
    private final PaymentRepository paymentRepository;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    /** La hora de Buenos Aires del día anterior al inicio a la que sale el recordatorio (GH-98). */
    static final LocalTime REMINDER_TIME = LocalTime.of(18, 0);

    /** Ahora en la zona del balneario. Ver {@link com.zolea.backend.config.TimeConfig}. */
    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** Hoy en la zona del balneario. */
    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /**
     * Crea una reserva en estado {@link Status#PENDING}, con su huésped titular.
     *
     * <p>Es el caso de uso central del sistema, y el orden de sus pasos <b>no es intercambiable</b>:
     *
     * <ol>
     *   <li><b>Validar el rango.</b> Va primero porque con el fin anterior al inicio la consulta de
     *       disponibilidad no encuentra choques, así que la reserva pasaba y salía con precio
     *       negativo. Tampoco puede empezar en un día que ya pasó (RF13).</li>
     *   <li><b>Tomar el candado sobre la unidad.</b> Antes de consultar la disponibilidad, para que
     *       «consultar y después escribir» quede entero adentro del candado. Con el orden invertido,
     *       dos peticiones simultáneas leen «libre» las dos.</li>
     *   <li><b>Revalidar que el balneario tome reservas y que la unidad esté en servicio:</b> ni el
     *       balneario desactivado (RF30), ni la unidad dada de baja (RF32) ni la bloqueada. El
     *       frontend las esconde, pero eso no es una regla: entrando por Swagger se reservaban
     *       igual.</li>
     *   <li><b>Consultar la disponibilidad y guardar</b>, ya con el candado puesto.</li>
     * </ol>
     *
     * <p>El titular puede venir de dos lados, y por eso {@code clientId} es opcional: una reserva
     * normal la hace un cliente con cuenta, y una de mostrador la carga un administrador para alguien
     * que no la tiene, con el nombre y el DNI en {@code walkInName} / {@code walkInDni}. Que haya uno
     * de los dos lo garantiza {@code @HolderRequired} sobre el pedido.
     *
     * <p>El precio lo calcula la entidad, con el mismo criterio de fechas —fin inclusivo— que usa la
     * consulta de disponibilidad. Si los dos dejaran de coincidir, una reserva cobraría una cantidad
     * de días y bloquearía otra.
     *
     * @param request datos de la reserva, ya validados en su forma por Bean Validation.
     * @return la reserva creada, con su identificador y su precio.
     * @throws com.zolea.backend.exceptions.booking.InvalidBookingRangeException si el fin es anterior al inicio o el inicio ya pasó.
     * @throws com.zolea.backend.exceptions.rentalunit.RentalUnitNotFoundException si la unidad no existe.
     * @throws com.zolea.backend.exceptions.booking.UnitNotAvailableException si el balneario está desactivado, o la unidad dada de baja, bloqueada u ocupada.
     * @throws com.zolea.backend.exceptions.client.ClientNotFoundException si se indicó un cliente que no existe.
     */
    @Transactional
    public BookingResponse createBooking(BookingRequest request) {

        // 1. El rango tiene que tener sentido antes que nada: con el fin anterior al inicio, la
        //    consulta de disponibilidad no encuentra choques y la reserva salía con precio negativo.
        //    Y no se reserva para un día que ya pasó: «hoy» es el de Buenos Aires, por el reloj.
        Booking booking = new Booking();
        booking.setStartDate(request.startDate());
        booking.setEndDate(request.endDate());
        booking.validateDateRange(today());

        // 2. Tomar el candado sobre la unidad ANTES de mirar la disponibilidad. Las dos cosas
        //    —consultar si está libre y guardar la reserva— tienen que pasar con el candado puesto:
        //    si no, dos peticiones simultáneas leen "libre" las dos y la unidad queda reservada dos
        //    veces. Ver el Javadoc de findByIdForUpdate.
        RentalUnit rentalUnit = rentalUnitRepository.findByIdForUpdate(request.rentalUnitId())
                .orElseThrow(() -> RentalUnitNotFoundException.withId(request.rentalUnitId()));

        // Un balneario desactivado no toma reservas nuevas, ni de clientes ni de mostrador. Las que ya
        // tenía siguen su curso: se pagan, se cancelan y se validan en la entrada como siempre.
        if (rentalUnit.getResort() != null && !rentalUnit.getResort().isActive()) {
            throw new UnitNotAvailableException("Este balneario no está tomando reservas.");
        }

        // Una unidad dada de baja ya no existe para reservar, aunque su fila quede.
        if (rentalUnit.isRetired()) {
            throw new UnitNotAvailableException(
                    "La unidad " + rentalUnit.getIdentifier() + " fue dada de baja.");
        }

        // Una unidad bloqueada no se reserva. El frontend ya la esconde, pero eso no es una regla:
        // entrando por Swagger, o desde cualquier otro cliente, la unidad se reservaba igual.
        if (Boolean.TRUE.equals(rentalUnit.getIsBlocked())) {
            throw new UnitNotAvailableException(
                    "La unidad " + rentalUnit.getIdentifier() + " está fuera de servicio.");
        }

        // 3. Validar disponibilidad en la BD (Consulta personalizada)
        if (!bookingRepository.isUnitAvailable(request.rentalUnitId(), request.startDate(), request.endDate())) {
            throw new UnitNotAvailableException("La unidad seleccionada ya está ocupada en ese rango de fechas.");
        }

        Client client = null;
        if (request.clientId() != null && request.clientId() > 0) {
            client = clientRepository.findById(request.clientId())
                    .orElseThrow(() -> new ClientNotFoundException(
                            "Cliente no encontrado con el ID: " + request.clientId()));
        }

        booking.setClient(client);
        booking.setRentalUnit(rentalUnit);

        booking.setStatus(Status.PENDING); // Siempre PENDING — el controller walk-in llama confirmBookingPayment

        booking.setCreatedAt(now());

        // --- ASIGNAR LOS DATOS DE MOSTRADOR ---
        booking.setWalkInName(request.walkInName());
        booking.setWalkInDni(request.walkInDni());
        // El email de mostrador (GH-99): opcional; un texto vacío es como no haberlo cargado.
        booking.setWalkInEmail(hasText(request.walkInEmail()) ? request.walkInEmail().strip() : null);
        // --------------------------------------

        booking.calculateTotalPrice(rentalUnit.getDailyPrice());

        Booking savedBooking = bookingRepository.save(booking);

        // CREACIÓN DE GUESTS — siempre por Booking.agregarHuesped, que es el punto único.
        //
        // El save explícito se mantiene aunque la relación tenga cascade: es lo que hace que el
        // huésped tenga su id asignado ya mismo, y el id viaja en la respuesta.
        //
        // El titular siempre obtiene su propio QR. En una reserva de mostrador el titular es la
        // persona que atendió el administrador, no el cliente semilla con el que entra la petición:
        // antes el QR salía impreso con el nombre del cliente de mostrador.
        String[] titular = savedBooking.holderDetails();
        if (titular != null) {
            guestRepository.save(savedBooking.addGuest(titular[0], titular[1]));
        }

        if (request.guests() != null && !request.guests().isEmpty()) {
            for (var guestReq : request.guests()) {
                if (guestReq.fullName() == null || guestReq.fullName().isBlank()) continue;
                guestRepository.save(savedBooking.addGuest(guestReq.fullName(), guestReq.dni()));
            }
        }

        // El mismo BookingResponse de 15 campos estaba armado a mano acá y en mapToBookingResponse.
        // Agregar un campo obligaba a tocar los dos, y olvidarse de uno compilaba igual. Ahora hay
        // un solo lugar: la reserva ya tiene sus huéspedes en memoria porque agregarHuesped mantiene
        // la colección.
        return mapToBookingResponse(savedBooking);
    }




    // 2. Obtener todas las reservas del sistema (Admin)
    /** Todas las reservas del sistema. Solo la usa un ADMIN sin balneario asignado. */
    public List<BookingResponse> getAllBookings() {
        return mapAll(bookingRepository.findAll());
    }

    /** Las reservas del balneario que administra un ADMIN. */
    public List<BookingResponse> getBookingsByResortId(Long idResort) {
        return mapAll(bookingRepository.findByResortId(idResort));
    }

    // 3. Obtener reservas por ID de Cliente (Cliente)
    public List<BookingResponse> getBookingsByClientId(Long clientId) {
        return mapAll(bookingRepository.findByClientId(clientId));
    }

    /**
     * Un listado de reservas, con cuáles ya se calificaron y los pagos de cada una averiguados en una
     * consulta para todo el listado, y no una por reserva.
     */
    private List<BookingResponse> mapAll(List<Booking> bookings) {
        if (bookings.isEmpty()) {
            return List.of();
        }
        List<Long> ids = bookings.stream().map(Booking::getId).toList();
        Set<Long> reviewed = new HashSet<>(reviewRepository.findReviewedBookingIds(ids));
        Map<Long, List<PaymentSummaryResponse>> payments = paymentsOf(ids);
        return bookings.stream()
                .map(booking -> mapToBookingResponse(booking, reviewed.contains(booking.getId()),
                        payments.getOrDefault(booking.getId(), List.of())))
                .toList();
    }

    /**
     * Los cobros registrados de esas reservas, agrupados por reserva y el más nuevo primero. Una
     * reserva sin cobros no queda en el mapa.
     */
    private Map<Long, List<PaymentSummaryResponse>> paymentsOf(List<Long> bookingIds) {
        return paymentRepository.findByBookingIdsNewestFirst(bookingIds).stream()
                .collect(Collectors.groupingBy(
                        p -> p.getBooking().getId(),
                        Collectors.mapping(p -> new PaymentSummaryResponse(
                                p.getGatewayPaymentId(), p.getAmount(), p.getStatus(), p.getPaidAt()),
                                Collectors.toList())));
    }

    // Obtener el detalle completo de una reserva específica por su ID
    @Transactional(readOnly = true)
    public BookingResponse getBookingById(Long id) {
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> BookingNotFoundException.withId(id));

        // Acá había un bloque que creaba un huésped si la reserva no tenía ninguno. Una consulta
        // que escribe en la base es una sorpresa para quien la lee y para quien la llama, y además
        // dependía de una colección que podía venir en null, así que devolvía HTTP 500. El huésped
        // del titular se crea al reservar y, si faltara, al confirmar el pago: los dos son los
        // momentos en los que la reserva efectivamente cambia.
        return mapToBookingResponse(booking);
    }

    private BookingResponse mapToBookingResponse(Booking booking) {
        return mapToBookingResponse(booking, reviewRepository.existsByBooking_Id(booking.getId()),
                paymentsOf(List.of(booking.getId())).getOrDefault(booking.getId(), List.of()));
    }

    private BookingResponse mapToBookingResponse(Booking booking, boolean reviewed,
                                                 List<PaymentSummaryResponse> payments) {
        LocalDate today = today();
        List<GuestSummaryResponse> guestResponses = booking.getGuests() != null ?
                booking.getGuests().stream()
                .map(g -> new GuestSummaryResponse(g.getIdGuest(), g.getFullName(), g.getDni(),
                        g.enteredOn(today), g.getLastEntryAt(), g.getQrToken()))
                .toList() : new ArrayList<>();

        var unit = booking.getRentalUnit();
        var resort = unit.getResort();

        return new BookingResponse(
                booking.getId(),
                booking.getStartDate(),
                booking.getEndDate(),
                booking.getTotalPrice(),
                booking.getStatus(),
                booking.getCreatedAt(),
                booking.getClient() != null ? booking.getClient().getIdClient() : null,
                unit.getIdRentalUnit(),
                unit.getIdentifier(),
                unit.getType(),
                guestResponses,
                booking.getWalkInName(),
                booking.getWalkInDni(),
                resort != null ? resort.getIdResort() : null,
                resort != null ? resort.getName() : null,
                resort != null ? resort.getLocation() : null,
                resort != null ? resort.getCoverPhotoUrl() : null,
                booking.getCanceledAt(),
                booking.getCanceledBy(),
                booking.getRefundAmount(),
                reviewed,
                payments,
                booking.getWalkInEmail(),
                booking.getClaimedAt()
        );
    }

    /**
     * Cancela una reserva del balneario del administrador: el balneario reintegra el 100 %. Hasta la
     * 14.3 un administrador cancelaba cualquier reserva del sistema (RNF03).
     */
    @Transactional
    public BookingResponse cancelBookingAsAdmin(Long bookingId, Long managedResortId) {
        Booking booking = findInResort(bookingId, managedResortId);
        booking.cancel(now(), CanceledBy.ADMIN);
        bookingRepository.save(booking);
        events.publishEvent(new BookingEmailEvent(booking.getId(), BookingEmailEvent.Kind.CANCELED));
        return mapToBookingResponse(booking);
    }

    /** Cancela una reserva del cliente, con la política de reintegro de {@link Booking#refundFor}. */
    @Transactional
    public BookingResponse cancelBookingAsClient(Long bookingId, String clientEmail) {
        Booking booking = findOfClient(bookingId, clientEmail);
        booking.cancel(now(), CanceledBy.CLIENT);
        bookingRepository.save(booking);
        events.publishEvent(new BookingEmailEvent(booking.getId(), BookingEmailEvent.Kind.CANCELED));
        return mapToBookingResponse(booking);
    }

    /** Lo que pasaría si el administrador cancela hoy, sin cancelar. */
    @Transactional(readOnly = true)
    public CancellationResponse getCancellationTermsAsAdmin(Long bookingId, Long managedResortId) {
        return CancellationResponse.of(findInResort(bookingId, managedResortId).refundFor(today(), true));
    }

    /** Lo que pasaría si el cliente cancela hoy, sin cancelar. */
    @Transactional(readOnly = true)
    public CancellationResponse getCancellationTermsAsClient(Long bookingId, String clientEmail) {
        return CancellationResponse.of(findOfClient(bookingId, clientEmail).refundFor(today(), false));
    }

    /** La reserva, si es de ese balneario. La de otro responde como una que no existe (404). */
    private Booking findInResort(Long bookingId, Long managedResortId) {
        Booking booking = findBooking(bookingId);
        if (!managedResortId.equals(booking.getRentalUnit().getResort().getIdResort())) {
            throw BookingNotFoundException.withId(bookingId);
        }
        return booking;
    }

    /** La reserva, si es de ese cliente. La de otro responde como una que no existe (404). */
    private Booking findOfClient(Long bookingId, String clientEmail) {
        Booking booking = findBooking(bookingId);
        if (booking.getClient() == null || !booking.getClient().getEmail().equals(clientEmail)) {
            throw BookingNotFoundException.withId(bookingId);
        }
        return booking;
    }

    private Booking findBooking(Long bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> BookingNotFoundException.withId(bookingId));
    }

    /**
     * Confirma el pago de una reserva.
     *
     * <p>Es el único método al que llegan los dos caminos de cobro: la vuelta de MercadoPago y el
     * cobro en mostrador. La transacción es explícita porque cambia el estado de la reserva y puede
     * crear un huésped: antes eran dos unidades de trabajo distintas y una podía quedar a medias.
     */
    @Transactional
    public void confirmBookingPayment(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> BookingNotFoundException.withId(bookingId));

        // Idempotente: la URL de retorno del pago la puede volver a abrir el navegador. Antes cada
        // visita creaba un huésped nuevo, con su propio QR.
        if (booking.getStatus() == Status.CONFIRMED) {
            return;
        }

        booking.confirm(); // rechaza revivir una reserva cancelada
        bookingRepository.save(booking);

        if (!booking.hasGuests()) {
            String[] titular = booking.holderDetails();
            if (titular != null) {
                guestRepository.save(booking.addGuest(titular[0], titular[1]));
            }
        }

        // El email de confirmación (GH-98) se pide solo acá, donde la reserva pasa de verdad de
        // pendiente a confirmada, y sale después del commit. Por eso sale una sola vez aunque lleguen
        // a la vez el aviso de MercadoPago y el retorno del navegador: el segundo que llega ya la
        // encuentra confirmada y vuelve arriba; y si los dos llegan juntos, el registro del pago es
        // único en la base (BookingCheckoutService.record), así que la transacción del segundo se
        // revierte y su aviso no sale.
        events.publishEvent(new BookingEmailEvent(booking.getId(), BookingEmailEvent.Kind.CONFIRMED));
    }

    /**
     * La reserva de un enlace (GH-98): la página pública que muestra la reserva y los QR sin iniciar
     * sesión. Un código que no existe responde como cualquier reserva que no existe, sin decir nada
     * del código.
     */
    public PublicBookingResponse getByPublicCode(String code) {
        Booking booking = bookingRepository.findByPublicCode(code)
                .orElseThrow(() -> new BookingNotFoundException("Reserva no encontrada"));
        return PublicBookingResponse.of(booking, today());
    }

    /**
     * Suma a la cuenta de {@code clientEmail} la reserva de mostrador de un enlace (GH-99).
     *
     * <p>Solo con el código del enlace y con el email de la sesión igual al de la reserva (sin
     * importar mayúsculas ni espacios). Repetir con la misma cuenta no hace nada y no es error. No
     * se suma una cancelada ni una que ya está en otra cuenta. Las entradas (los QR) no cambian.
     *
     * @throws BookingNotFoundException si el código no es de ninguna reserva.
     * @throws com.zolea.backend.exceptions.booking.BookingStateException si no se puede, con el motivo.
     */
    @Transactional
    public BookingResponse claimByPublicCode(String code, String clientEmail) {
        Booking booking = bookingRepository.findByPublicCode(code)
                .orElseThrow(() -> new BookingNotFoundException("Reserva no encontrada"));
        Client account = clientRepository.findByEmail(clientEmail)
                .orElseThrow(() -> new BookingNotFoundException("Reserva no encontrada"));
        if (booking.claimFor(account, now())) {
            bookingRepository.save(booking);
        }
        return mapToBookingResponse(booking);
    }

    /**
     * Vuelve a mandar la confirmación de una reserva de mostrador a su email (GH-99), a pedido del
     * balneario. La reserva tiene que ser del balneario (la de otro responde 404), con email, sin
     * cuenta y sin cancelar.
     */
    @Transactional
    public void resendWalkInEmail(Long bookingId, Long managedResortId) {
        Booking booking = findInResort(bookingId, managedResortId);
        booking.requireEmailEditable();
        if (!hasText(booking.getWalkInEmail())) {
            throw new BookingStateException("Esta reserva no tiene un email cargado.");
        }
        events.publishEvent(new BookingEmailEvent(booking.getId(), BookingEmailEvent.Kind.CONFIRMED));
    }

    /**
     * Corrige el email de una reserva de mostrador y le manda la confirmación a la dirección nueva
     * (GH-99). El enlace de antes deja de servir: se renueva el código.
     */
    @Transactional
    public BookingResponse changeWalkInEmail(Long bookingId, Long managedResortId, String email) {
        Booking booking = findInResort(bookingId, managedResortId);
        booking.changeWalkInEmail(email.strip());
        bookingRepository.save(booking);
        events.publishEvent(new BookingEmailEvent(booking.getId(), BookingEmailEvent.Kind.CONFIRMED));
        return mapToBookingResponse(booking);
    }


    // ==========================================
    // TAREA AUTOMÁTICA DE LIMPIEZA DE RESERVAS
    // ==========================================

    /**
     * Cancela, como del sistema, las reservas que siguen pendientes pasado el plazo de pago
     * ({@link Booking#PAYMENT_WINDOW}, una hora) más el margen ({@link Booking#CLEANUP_GRACE},
     * 15 minutos). Corre cada cinco minutos, así que una reserva sin pagar se cancela entre los 75 y
     * los 80 minutos de creada.
     */
    @Scheduled(cron = "0 */5 * * * *")
    @Transactional
    public void cancelExpiredBookings() {
        // 1. Las pendientes creadas antes de este momento ya pasaron el plazo de pago y el margen.
        LocalDateTime deadline = now().minus(Booking.PAYMENT_WINDOW).minus(Booking.CLEANUP_GRACE);

        // 2. Buscamos las reservas vencidas
        List<Booking> expiredBookings = bookingRepository.findExpiredPendingBookings(deadline);

        // 3. Si encontramos alguna, le cambiamos el estado a CANCELED y la guardamos
        if (!expiredBookings.isEmpty()) {
            for (Booking booking : expiredBookings) {
                // La misma transición que la cancelación manual; queda registrada como del sistema.
                booking.cancel(now(), CanceledBy.SYSTEM);
                // Para estas sale el email de vencida, no el de cancelación (GH-98).
                events.publishEvent(new BookingEmailEvent(booking.getId(), BookingEmailEvent.Kind.EXPIRED));
            }

            // saveAll es mucho más rápido que hacer un save() por cada reserva en un bucle
            bookingRepository.saveAll(expiredBookings);

            log.info("Limpieza automática: {} reservas canceladas por falta de pago.", expiredBookings.size());
        }
    }

    /**
     * El recordatorio del día anterior (GH-98): desde las 18 h de Buenos Aires, a las reservas
     * confirmadas que empiezan mañana. Corre cada cinco minutos y no a las 18 en punto para que, si
     * la aplicación estaba apagada a esa hora, salga igual en cuanto arranque (hasta la medianoche).
     *
     * <p>Cada reserva lo recibe una sola vez: queda anotado en {@code reminderSentAt} dentro de esta
     * transacción, y el email sale después del commit. Una reserva creada después de las 18 h no lo
     * recibe: la confirmación le llegó hace un rato.
     *
     * <p>La hora sale del reloj de la aplicación, nunca de la máquina.
     */
    @Scheduled(cron = "0 */5 * * * *")
    @Transactional
    public void sendReminders() {
        LocalDateTime now = now();
        LocalDateTime cutoff = now.toLocalDate().atTime(REMINDER_TIME);
        if (now.isBefore(cutoff)) {
            return;
        }
        List<Booking> due = bookingRepository.findDueReminders(now.toLocalDate().plusDays(1), cutoff);
        for (Booking booking : due) {
            booking.setReminderSentAt(now);
            events.publishEvent(new BookingEmailEvent(booking.getId(), BookingEmailEvent.Kind.REMINDER));
        }
        if (!due.isEmpty()) {
            bookingRepository.saveAll(due);
            log.info("Recordatorios: {} reservas empiezan mañana.", due.size());
        }
    }



}