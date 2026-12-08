import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { environment } from '../../../../../environments/environment';
import { PaymentSummary } from '../../../../core/api/booking.models';
import { GuestEntry } from '../../../../core/api/entry.models';

import { aBooking, aGuest } from '../../../bookings/booking.fixtures';

import { money as formatMoney } from '../../../bookings/booking-format';

import { AdminBookingDetail } from './booking-detail';

const money = (amount: number) => formatMoney(amount).replace(/\s+/g, ' ');

const API = `${environment.apiUrl}/api/bookings`;

const payment = (overrides: Partial<PaymentSummary> = {}): PaymentSummary => ({
  gatewayPaymentId: '1234567890',
  amount: 36000,
  status: 'approved',
  paidAt: '2026-01-10T10:15:00',
  ...overrides,
});

describe('Detalle de reserva del administrador', () => {
  let fixture: ComponentFixture<AdminBookingDetail>;
  let http: HttpTestingController;
  let page: HTMLElement;

  const text = (element: Element | null) => element?.textContent?.replace(/\s+/g, ' ').trim() ?? '';

  const section = (id: string) => page.querySelector(`section[aria-labelledby="${id}"]`)!;

  const button = (name: string, scope: ParentNode = page) =>
    [...scope.querySelectorAll('button')].find((b) => text(b) === name)!;

  const dialog = () => page.querySelector('dialog')!;

  /** Responde la reserva y, si no es pendiente, sus ingresos (GH-76). */
  async function respond(booking = aBooking(), entries: GuestEntry[] = []) {
    http.expectOne(`${API}/47`).flush(booking);
    await fixture.whenStable();
    if (booking.status === 'PENDING') return;
    http.expectOne(`${API}/${booking.id}/entries`).flush(entries);
    await fixture.whenStable();
  }

  beforeEach(async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(2026, 0, 16, 12));

    HTMLDialogElement.prototype.showModal ??= function () {
      this.setAttribute('open', '');
    };

    HTMLDialogElement.prototype.close ??= function () {
      this.removeAttribute('open');
    };

    await TestBed.configureTestingModule({
      imports: [AdminBookingDetail],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();

    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AdminBookingDetail);
    fixture.componentRef.setInput('id', '47');
    page = fixture.nativeElement;
    fixture.detectChanges();
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  it('muestra carga, datos de estadía y enlace al listado administrativo', async () => {
    expect(page.querySelector('[aria-busy="true"]')).not.toBeNull();

    await respond();

    expect(text(page.querySelector('h1'))).toBe('Zolea Club de Playa');
    expect(text(section('stay-title'))).toContain('Sombrilla A-03');
    expect(text(section('stay-title'))).toContain('jue 15 ene');
    expect(text(section('stay-title'))).toContain('sáb 17 ene');
    expect(text(section('stay-title'))).toContain(money(36000));
    expect(page.querySelector('a')?.getAttribute('href')).toBe('/admin/bookings');
    expect(button('Pagar ahora')).toBeUndefined();
  });

  it('muestra por separado el ingreso del titular y el de cada acompañante', async () => {
    await respond(
      aBooking({
        guests: [
          aGuest({
            fullName: 'Ana Pérez',
            isEntryValidated: true,
          }),
          aGuest({
            idGuest: 2,
            fullName: 'Luis García',
            isEntryValidated: false,
          }),
        ],
      }),
    );

    const rows = section('guests-title').querySelectorAll('tbody tr');

    expect(text(rows[0].querySelectorAll('td')[0])).toBe('Ana Pérez');
    expect(text(rows[0].querySelectorAll('td')[1])).toBe('Titular');
    expect(text(rows[0])).toContain('Entró hoy');

    expect(text(rows[1].querySelectorAll('td')[0])).toBe('Luis García');
    expect(text(rows[1].querySelectorAll('td')[1])).toBe('Acompañante');
    expect(text(rows[1])).toContain('Todavía no entró');

    expect(text(section('entry-title'))).toContain('1 de 2');
  });

  it('actualizar refleja un ingreso validado desde otra pantalla', async () => {
    await respond(
      aBooking({
        guests: [aGuest({ isEntryValidated: false })],
      }),
    );

    button('Actualizar').click();
    await fixture.whenStable();

    await respond(
      aBooking({
        guests: [aGuest({ isEntryValidated: true })],
      }),
    );

    expect(text(section('guests-title'))).toContain('Entró hoy');
    expect(text(section('entry-title'))).toContain('1 de 1');
  });

  describe('el ingreso de cada persona', () => {
    const rowsOf = () => [...section('guests-title').querySelectorAll('tbody tr')];
    const ingreso = (row: Element) => text(row.querySelectorAll('td')[3]);

    it('entró hoy: dice a qué hora, tal cual la manda el servidor', async () => {
      await respond(
        aBooking({
          guests: [aGuest({ isEntryValidated: true, lastEntryAt: '2026-01-16T10:15:00.123456' })],
        }),
      );

      expect(ingreso(rowsOf()[0])).toBe('Entró hoy a las 10:15');
      expect(rowsOf()[0].querySelector('.z-status--confirmed')).not.toBeNull();
    });

    it('entró otro día: dice cuándo fue la última vez', async () => {
      await respond(
        aBooking({
          guests: [aGuest({ isEntryValidated: false, lastEntryAt: '2026-01-15T10:15:00' })],
        }),
      );

      expect(ingreso(rowsOf()[0])).toBe('Entró por última vez el 15 ene a las 10:15');
      expect(rowsOf()[0].querySelector('.z-status--neutral')).not.toBeNull();
    });

    it('nunca entró: todavía no entró', async () => {
      await respond(aBooking({ guests: [aGuest({ isEntryValidated: false, lastEntryAt: null })] }));

      expect(ingreso(rowsOf()[0])).toBe('Todavía no entró');
      expect(rowsOf()[0].querySelector('.z-status--pending')).not.toBeNull();
    });

    it('en una misma reserva, cada persona con lo suyo y el contador cuenta solo a quien entró hoy', async () => {
      await respond(
        aBooking({
          guests: [
            aGuest({ idGuest: 1, isEntryValidated: true, lastEntryAt: '2026-01-16T10:15:00' }),
            aGuest({ idGuest: 2, isEntryValidated: false, lastEntryAt: '2026-01-15T18:40:00' }),
            aGuest({ idGuest: 3, isEntryValidated: false, lastEntryAt: null }),
          ],
        }),
      );

      expect(rowsOf().map(ingreso)).toEqual([
        'Entró hoy a las 10:15',
        'Entró por última vez el 15 ene a las 18:40',
        'Todavía no entró',
      ]);
      expect(text(section('entry-title'))).toContain('1 de 3');
      expect(text(section('entry-title'))).toContain('Personas que entraron hoy');
    });

    it('en una estadía terminada no hay contador, pero cada persona dice cuándo entró', async () => {
      vi.setSystemTime(new Date(2026, 0, 20, 12));
      await respond(
        aBooking({
          guests: [aGuest({ isEntryValidated: false, lastEntryAt: '2026-01-17T09:05:00' })],
        }),
      );

      expect(page.querySelector('.detail__count')).toBeNull();
      expect(text(section('entry-title'))).not.toContain('0 de 1');
      expect(text(section('entry-title'))).toContain('La estadía ya terminó');
      expect(ingreso(rowsOf()[0])).toBe('Entró por última vez el 17 ene a las 09:05');
    });

    it('en una estadía que no empezó no hay contador', async () => {
      vi.setSystemTime(new Date(2026, 0, 10, 12));
      await respond(aBooking());

      expect(page.querySelector('.detail__count')).toBeNull();
      expect(text(section('entry-title'))).toContain('La estadía todavía no empezó');
      // Ya dice que no empezó: no repite que todavía no entró nadie.
      expect(text(section('entry-title'))).not.toContain('Todavía no entró nadie');
      expect(ingreso(rowsOf()[0])).toBe('Todavía no entró');
    });

    it('una reserva cancelada no tiene contador de ingresos', async () => {
      await respond(aBooking({ status: 'CANCELED' }));

      expect(page.querySelector('.detail__count')).toBeNull();
    });
  });

  it('muestra todos los cobros, sus operaciones, importes, fechas y estados', async () => {
    await respond(
      aBooking({
        payments: [
          payment(),
          payment({
            gatewayPaymentId: '9876543210',
            amount: 1200.5,
            status: 'rejected',
            paidAt: null,
          }),
        ],
      }),
    );

    const rows = section('payments-title').querySelectorAll('tbody tr');

    expect(rows).toHaveLength(2);

    expect(text(rows[0])).toContain('1234567890');
    expect(text(rows[0])).toContain(money(36000));
    expect(text(rows[0])).toContain('10 ene · 10:15');
    expect(text(rows[0])).toContain('Aprobado');

    expect(text(rows[1])).toContain('9876543210');
    expect(text(rows[1])).toContain(money(1200.5));
    expect(text(rows[1])).toContain('Rechazado');
    expect(text(rows[1])).toContain('Sin fecha informada');
  });

  it('una pendiente sin cobros dice que todavía no se pagó', async () => {
    await respond(
      aBooking({
        status: 'PENDING',
        payments: [],
      }),
    );

    expect(text(section('payments-title'))).toContain('Todavía no se pagó');
    expect(section('payments-title').querySelector('table')).toBeNull();
  });

  it('una reserva de mostrador sin pagos de pasarela muestra el cobro presencial', async () => {
    await respond(
      aBooking({
        idClient: null,
        walkInName: 'Ana Pérez',
        payments: [],
      }),
    );

    expect(text(section('stay-title'))).toContain('Ana Pérez');
    expect(text(section('payments-title'))).toContain('Se cobró en el mostrador');
    expect(text(section('payments-title'))).not.toContain('Todavía no se pagó');
  });

  it('no oculta cobros registrados en una reserva de mostrador', async () => {
    await respond(
      aBooking({
        walkInName: 'Ana Pérez',
        payments: [payment()],
      }),
    );

    expect(section('payments-title').querySelectorAll('tbody tr')).toHaveLength(1);
  });

  it('el aviso respeta el reintegro parcial registrado por cancelación del cliente', async () => {
    await respond(
      aBooking({
        status: 'CANCELED',
        canceledBy: 'CLIENT',
        refundAmount: 18000,
        payments: [payment({ amount: 36000 })],
      }),
    );

    const warning = section('payments-title').querySelector('z-alert');

    expect(text(warning)).toContain('Hay que reintegrar a mano ' + money(18000));
    expect(text(warning)).not.toContain(money(36000));
    expect(text(section('entry-title'))).toContain(money(18000));
  });

  it('un reintegro registrado en cero no se reemplaza por los pagos aprobados', async () => {
    await respond(
      aBooking({
        status: 'CANCELED',
        refundAmount: 0,
        payments: [payment({ amount: 36000 })],
      }),
    );

    expect(section('payments-title').querySelector('z-alert')).toBeNull();
    expect(text(section('entry-title'))).toContain(money(0));
  });

  it('una cancelada sin reintegro registrado suma solo los pagos aprobados en el aviso manual', async () => {
    await respond(
      aBooking({
        status: 'CANCELED',
        refundAmount: null,
        payments: [
          payment({ amount: 10.1 }),
          payment({
            gatewayPaymentId: '2',
            amount: 20.2,
            status: 'APPROVED',
          }),
          payment({
            gatewayPaymentId: '3',
            amount: 500,
            status: 'rejected',
          }),
          payment({
            gatewayPaymentId: '4',
            amount: 800,
            status: 'refunded',
          }),
        ],
      }),
    );

    const warning = section('payments-title').querySelector('z-alert');

    expect(text(warning)).toContain('Hay que reintegrar a mano ' + money(30.3));
    expect(button('Cancelar reserva')).toBeUndefined();
  });

  it.each(['CONFIRMED', 'PENDING'] as const)(
    'no pide reintegro manual en una %s',
    async (status) => {
      await respond(
        aBooking({
          status,
          payments: [payment()],
        }),
      );

      expect(section('payments-title').querySelector('z-alert')).toBeNull();
    },
  );

  it('una cancelada sin pagos aprobados ni reintegro registrado no muestra el aviso manual', async () => {
    await respond(
      aBooking({
        status: 'CANCELED',
        refundAmount: null,
        payments: [payment({ status: 'refunded' })],
      }),
    );

    expect(section('payments-title').querySelector('z-alert')).toBeNull();
  });

  it('muestra quién canceló, cuándo y el reintegro simulado, incluido cero', async () => {
    await respond(
      aBooking({
        status: 'CANCELED',
        canceledBy: 'SYSTEM',
        canceledAt: '2026-01-10T10:15:00',
        refundAmount: 0,
      }),
    );

    expect(text(section('entry-title'))).toContain('Cancelada por el sistema');
    expect(text(section('entry-title'))).toContain('sáb 10 ene · 10:15');
    expect(text(section('entry-title'))).toContain(money(0));
  });

  describe('la tarjeta Ingresos (GH-76)', () => {
    const card = () => text(section('entry-title'));
    const entry = (overrides: Partial<GuestEntry>): GuestEntry => ({
      id: 1,
      idGuest: 1,
      fullName: 'Ana Pérez',
      bookingId: 47,
      rentalUnitIdentifier: 'A-03',
      enteredAt: '2026-01-16T10:12:00',
      method: 'QR',
      ...overrides,
    });

    it('lista cada ingreso de cada persona, con la hora y cómo entró', async () => {
      await respond(aBooking(), [
        entry({ id: 3, enteredAt: '2026-01-16T15:40:00', method: 'DNI' }),
        entry({ id: 2, idGuest: 2, fullName: 'Luis García', enteredAt: '2026-01-16T11:00:00' }),
        entry({ id: 1, enteredAt: '2026-01-15T09:05:00', method: 'CODE' }),
      ]);

      const guests = [...section('entry-title').querySelectorAll('.detail__entries > li')].map(
        text,
      );
      expect(guests).toEqual([
        'Ana Pérez Hoy a las 15:40 · DNI 15 ene a las 09:05 · Código',
        'Luis García Hoy a las 11:00 · QR',
      ]);
    });

    it('sin ingresos dice que todavía no entró nadie', async () => {
      await respond(aBooking());

      expect(card()).toContain('Todavía no entró nadie');
    });

    it('en una pendiente dice que se registran al confirmarla, sin pedirlos', async () => {
      await respond(aBooking({ status: 'PENDING' }));

      expect(card()).toContain('Los ingresos se registran cuando la reserva está confirmada.');
    });

    it('si no llegan, deja reintentar', async () => {
      http.expectOne(`${API}/47`).flush(aBooking());
      await fixture.whenStable();
      http.expectOne(`${API}/47/entries`).flush(null, { status: 500, statusText: 'Error' });
      await fixture.whenStable();

      expect(card()).toContain('No pudimos traer los ingresos');
      button('Reintentar', section('entry-title')).click();
      http.expectOne(`${API}/47/entries`).flush([entry({})]);
      await fixture.whenStable();
      expect(card()).toContain('Hoy a las 10:12');
    });
  });

  describe('el email de una reserva de mostrador (GH-99)', () => {
    const counter = (overrides = {}) =>
      aBooking({
        idClient: null,
        walkInName: 'Marta Gómez',
        walkInEmail: 'marta@correo.com',
        ...overrides,
      });

    it('muestra el email y los botones Reenviar y Cambiar email', async () => {
      await respond(counter());

      expect(text(section('email-title'))).toContain('marta@correo.com');
      expect(button('Reenviar email', section('email-title'))).toBeDefined();
      expect(button('Cambiar email', section('email-title'))).toBeDefined();
    });

    it('una reserva común no tiene esta tarjeta', async () => {
      await respond(aBooking());

      expect(page.querySelector('section[aria-labelledby="email-title"]')).toBeNull();
    });

    it('ya sumada a una cuenta lo dice y no deja cambiar el email', async () => {
      await respond(counter({ claimedAt: '2026-01-16T10:00:00', idClient: 9 }));

      expect(text(section('email-title'))).toContain('ya está en una cuenta');
      expect(button('Cambiar email', section('email-title'))).toBeUndefined();
      expect(button('Reenviar email', section('email-title'))).toBeUndefined();
    });

    it('sin email cargado deja cargarlo, pero no reenviar', async () => {
      await respond(counter({ walkInEmail: null }));

      expect(button('Reenviar email', section('email-title'))).toBeUndefined();
      expect(button('Cargar email', section('email-title'))).toBeDefined();
    });

    it('Reenviar email pide el reenvío y lo confirma', async () => {
      await respond(counter());

      button('Reenviar email', section('email-title')).click();
      const req = http.expectOne(`${API}/47/resend-email`);
      expect(req.request.method).toBe('POST');
      req.flush(null, { status: 204, statusText: 'No Content' });
      await fixture.whenStable();
      fixture.detectChanges();

      expect(text(page)).toContain('Mandamos otra vez la confirmación a marta@correo.com.');
    });

    it('Cambiar email manda el email nuevo y muestra el cambio', async () => {
      await respond(counter());

      button('Cambiar email', section('email-title')).click();
      fixture.detectChanges();
      const input = page.querySelector<HTMLInputElement>('#booking-email')!;
      expect(input.value).toBe('marta@correo.com');
      input.value = 'nueva@correo.com';
      input.dispatchEvent(new Event('input'));
      await fixture.whenStable();
      button(
        'Guardar y reenviar',
        page.querySelector('dialog[aria-labelledby="email-dialog-title"]')!,
      ).click();
      await fixture.whenStable();

      const req = http.expectOne(`${API}/47/email`);
      expect(req.request.method).toBe('PATCH');
      expect(req.request.body).toEqual({ email: 'nueva@correo.com' });
      req.flush(counter({ walkInEmail: 'nueva@correo.com' }));
      await fixture.whenStable();
      fixture.detectChanges();

      expect(text(section('email-title'))).toContain('nueva@correo.com');
      expect(text(page)).toContain(
        'Cambiamos el email y mandamos la confirmación a nueva@correo.com.',
      );
    });

    it('un email mal escrito no sale', async () => {
      await respond(counter());

      button('Cambiar email', section('email-title')).click();
      fixture.detectChanges();
      const input = page.querySelector<HTMLInputElement>('#booking-email')!;
      input.value = 'sin-arroba';
      input.dispatchEvent(new Event('input'));
      await fixture.whenStable();
      button(
        'Guardar y reenviar',
        page.querySelector('dialog[aria-labelledby="email-dialog-title"]')!,
      ).click();
      await fixture.whenStable();

      http.expectNone(`${API}/47/email`);
    });
  });

  it('maneja una lista vacía de personas', async () => {
    await respond(aBooking({ guests: [] }));

    expect(text(section('guests-title'))).toContain('No hay personas registradas');
    expect(text(section('entry-title'))).toContain('0 de 0');
  });

  it.each([403, 404, 500])(
    'maneja el error %s sin mostrar información de otra reserva',
    async (status) => {
      http
        .expectOne(`${API}/47`)
        .flush({ error: 'Error del servidor' }, { status, statusText: 'Error' });

      await fixture.whenStable();

      expect(page.querySelector('table')).toBeNull();

      expect(page.querySelector(status === 500 ? 'z-problem' : 'app-error-page')).not.toBeNull();
      // La de otro balneario responde 404, como una que no existe: la página no dice de quién es.
      expect(page.textContent).not.toContain('tu balneario');

      if (status === 500) {
        button('Reintentar').click();
        await fixture.whenStable();
        await respond();

        expect(page.querySelector('h1')).not.toBeNull();
      }
    },
  );

  it('al cambiar el id cancela la consulta anterior y carga la nueva', async () => {
    const previous = http.expectOne(`${API}/47`);

    fixture.componentRef.setInput('id', '48');
    await fixture.whenStable();

    expect(previous.cancelled).toBe(true);

    http.expectOne(`${API}/48`).flush(
      aBooking({
        id: 48,
        resortName: 'Reserva nueva',
      }),
    );

    await fixture.whenStable();
    http.expectOne(`${API}/48/entries`).flush([]);
    await fixture.whenStable();

    expect(text(page.querySelector('h1'))).toBe('Reserva nueva');
  });

  async function ask(allowed = true) {
    await respond(aBooking({ status: 'PENDING' }));

    button('Cancelar reserva').click();

    http.expectOne(`${API}/47/cancellation`).flush({
      canCancel: allowed,
      refundAmount: null,
      refundPercent: 0,
      reason: allowed ? null : 'La estadía ya terminó.',
    });

    await fixture.whenStable();
  }

  it('«Cancelar reserva» en la página va con contorno rojo, y el que confirma va relleno', async () => {
    await ask();

    expect(button('Cancelar reserva').classList).toContain('z-btn--danger-outline');
    expect(button('Confirmar cancelación', dialog()).classList).toContain('z-btn--danger');
  });

  it('volver cierra el diálogo sin enviar PATCH', async () => {
    await ask();

    expect(dialog().hasAttribute('open')).toBe(true);
    http.expectNone(`${API}/47/cancel`);

    button('Volver', dialog()).click();
    await fixture.whenStable();

    expect(dialog().hasAttribute('open')).toBe(false);
    http.expectNone(`${API}/47/cancel`);
  });

  it('confirmar envía un solo PATCH y usa la reserva devuelta por el servidor', async () => {
    await ask();

    button('Confirmar cancelación', dialog()).click();
    button('Confirmar cancelación', dialog()).click();

    const req = http.expectOne(`${API}/47/cancel`);
    expect(req.request.method).toBe('PATCH');

    req.flush(
      aBooking({
        status: 'CANCELED',
        canceledBy: 'ADMIN',
        refundAmount: null,
        payments: [payment()],
      }),
    );

    await fixture.whenStable();

    expect(dialog().hasAttribute('open')).toBe(false);
    expect(text(section('entry-title'))).toContain('el administrador');
    expect(text(section('payments-title'))).toContain('Hay que reintegrar a mano');
    expect(button('Cancelar reserva')).toBeUndefined();
  });

  it('impide confirmar cuando el servidor no permite cancelar', async () => {
    await ask(false);

    expect(button('Confirmar cancelación', dialog()).disabled).toBe(true);

    expect(text(dialog())).toContain('La estadía ya terminó.');

    http.expectNone(`${API}/47/cancel`);
  });

  it('muestra el error de cancelación y conserva los datos', async () => {
    await ask();
    button('Confirmar cancelación', dialog()).click();

    http
      .expectOne(`${API}/47/cancel`)
      .flush({ error: 'No tenés permiso' }, { status: 403, statusText: 'Forbidden' });

    await fixture.whenStable();

    expect(text(dialog())).toContain('No tenés permiso');

    expect(text(page.querySelector('header'))).toContain('Pendiente de pago');

    expect(button('Confirmar cancelación', dialog()).disabled).toBe(false);
  });

  it('permite salir mientras consulta condiciones y no habilita una respuesta vieja', async () => {
    await respond();
    button('Cancelar reserva').click();

    const terms = http.expectOne(`${API}/47/cancellation`);

    await fixture.whenStable();
    button('Volver', dialog()).click();
    await fixture.whenStable();

    expect(terms.cancelled).toBe(true);
    expect(dialog().hasAttribute('open')).toBe(false);
    http.expectNone(`${API}/47/cancel`);
  });

  it('si fallan las condiciones, informa el error y no permite confirmar', async () => {
    await respond();
    button('Cancelar reserva').click();

    http.expectOne(`${API}/47/cancellation`).flush(null, { status: 500, statusText: 'Error' });

    await fixture.whenStable();

    expect(dialog().querySelector('z-alert[variant="danger"]')).not.toBeNull();

    expect(button('Confirmar cancelación', dialog()).disabled).toBe(true);
  });
});
