import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { environment } from '../../../environments/environment';
import { PublicBooking } from '../../core/api/booking.models';
import { BookingLink } from './booking-link';

const API = `${environment.apiUrl}/api/bookings/link`;

function booking(overrides: Partial<PublicBooking> = {}): PublicBooking {
  return {
    id: 47,
    status: 'CONFIRMED',
    startDate: '2026-12-20',
    endDate: '2026-12-22',
    days: 3,
    totalPrice: 36000,
    rentalUnitIdentifier: 'C-07',
    rentalUnitType: 'TENT',
    resortId: 1,
    resortName: 'Zolea Club de Playa',
    resortLocation: 'Av. Patricio Peralta Ramos 4800, Mar del Plata',
    resortContactPhone: '+54 9 223 555-0100',
    resortContactEmail: null,
    guests: [
      { fullName: 'Ana Pérez', qrToken: 'qr-ana', isEntryValidated: false, lastEntryAt: null },
      { fullName: 'Beto Gómez', qrToken: 'qr-beto', isEntryValidated: false, lastEntryAt: null },
    ],
    counterBooking: false,
    claimable: false,
    claimEmail: null,
    claimName: null,
    ...overrides,
  };
}

/** Los espacios de «$ 36.000» son no separables: se comparan como espacios comunes. */
const text = (el: Element | null | undefined) =>
  (el?.textContent ?? '').replace(/ /g, ' ').replace(/\s+/g, ' ').trim();

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] });
  vi.setSystemTime(new Date(2026, 11, 6, 12));
});

afterEach(() => {
  vi.useRealTimers();
});

describe('BookingLink', () => {
  let fixture: ComponentFixture<BookingLink>;
  let http: HttpTestingController;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [BookingLink],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function open(
    response: PublicBooking | { status: number },
    code = 'codigo-largo',
  ): Promise<void> {
    fixture = TestBed.createComponent(BookingLink);
    fixture.componentRef.setInput('code', code);
    page = fixture.nativeElement;
    fixture.detectChanges();
    const req = http.expectOne(`${API}/${code}`);
    if ('id' in response) {
      req.flush(response);
    } else {
      req.flush(
        { error: 'Reserva no encontrada' },
        { status: response.status, statusText: 'Error' },
      );
    }
    await fixture.whenStable();
    fixture.detectChanges();
  }

  it('muestra la reserva y una entrada con QR por persona, todas seguidas', async () => {
    await open(booking());

    expect(text(page.querySelector('h1'))).toBe('Zolea Club de Playa');
    expect(text(page.querySelector('.z-eyebrow'))).toContain('#0047');
    expect(text(page.querySelector('.z-facts'))).toContain('Carpa C-07');
    expect(text(page.querySelector('.z-facts'))).toContain('3 días');
    expect(text(page.querySelector('.z-total'))).toContain('$ 36.000');
    const tickets = page.querySelectorAll('app-guest-qr');
    expect(tickets).toHaveLength(2);
    expect(text(tickets[0])).toContain('Ana Pérez');
    expect(text(tickets[1])).toContain('Beto Gómez');
  });

  it('el contacto del balneario muestra solo lo que cargó', async () => {
    await open(booking());

    const contact = page.querySelector('.link__contact')!;
    expect(contact.querySelector('a[href="tel:+5492235550100"]')).not.toBeNull();
    expect(contact.querySelector('a[href^="mailto:"]')).toBeNull();
  });

  it('sin contacto cargado, esa parte no aparece', async () => {
    await open(booking({ resortContactPhone: null, resortContactEmail: null }));

    expect(page.querySelector('.link__contact')).toBeNull();
  });

  it('cancelar o calificar llevan a la reserva dentro de la cuenta', async () => {
    await open(booking());

    const link = page.querySelector<HTMLAnchorElement>('.link__account a')!;
    expect(text(link)).toBe('Ir a mi reserva');
    expect(link.getAttribute('href')).toBe('/bookings/47');
    expect(text(page.querySelector('.link__account'))).toContain('Para cancelarla o calificarla');
  });

  describe('una reserva de mostrador', () => {
    const counter = (overrides: Partial<PublicBooking> = {}) =>
      booking({
        counterBooking: true,
        claimable: true,
        claimEmail: 'marta@correo.com',
        claimName: 'Marta Gómez',
        ...overrides,
      });

    it('muestra los dos botones, la aclaración y ni cancelar ni calificar', async () => {
      await open(counter());

      const account = page.querySelector('.link__account')!;
      const links = Array.from(account.querySelectorAll<HTMLAnchorElement>('a'));
      expect(links.map((a) => text(a))).toEqual(['Creá tu cuenta', 'Ya tengo cuenta']);
      expect(links[0].getAttribute('href')).toBe('/register?booking=codigo-largo');
      expect(links[1].getAttribute('href')).toBe('/booking-link/codigo-largo/claim');
      expect(text(account)).toContain('Para cancelar o cambiar algo, hablá con el balneario');
      expect(text(page)).not.toContain('Ir a mi reserva');
      expect(page.querySelectorAll('app-guest-qr')).toHaveLength(2);
    });

    it('ya sumada a una cuenta, no ofrece sumarla de nuevo', async () => {
      await open(counter({ claimable: false, claimEmail: null, claimName: null }));

      const account = page.querySelector('.link__account')!;
      expect(account.querySelectorAll('a')).toHaveLength(0);
      expect(text(account)).toContain('ya está guardada en una cuenta');
      expect(text(account)).toContain('Para cancelar o cambiar algo');
    });

    it('cancelada, no ofrece sumarla', async () => {
      await open(counter({ status: 'CANCELED', claimable: false, guests: [] }));

      expect(page.querySelectorAll('.link__account a')).toHaveLength(0);
    });
  });

  it('una pendiente avisa que falta pagar y no muestra entradas', async () => {
    await open(booking({ status: 'PENDING', guests: [] }));

    expect(text(page.querySelector('z-alert'))).toContain('Falta pagar');
    expect(page.querySelector('app-guest-qr')).toBeNull();
  });

  it('una cancelada lo dice, sin entradas ni botón a la cuenta', async () => {
    await open(booking({ status: 'CANCELED', guests: [] }));

    expect(text(page)).toContain('Esta reserva está cancelada');
    expect(page.querySelector('app-guest-qr')).toBeNull();
    expect(page.querySelector('.link__account')).toBeNull();
  });

  it('un código que no existe muestra la página 404', async () => {
    await open({ status: 404 });

    expect(page.querySelector('app-error-page')).not.toBeNull();
    expect(text(page)).toContain('404');
  });

  it('si falla, deja reintentar', async () => {
    await open({ status: 500 });

    expect(page.querySelector('z-problem')).not.toBeNull();
  });
});
