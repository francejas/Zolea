import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { environment } from '../../../environments/environment';
import { aBooking } from '../bookings/booking.fixtures';
import { BookingClaim } from './booking-claim';

const CLAIM = `${environment.apiUrl}/api/bookings/link/codigo-largo/claim`;

@Component({ template: '' })
class Destination {}

describe('BookingClaim', () => {
  let fixture: ComponentFixture<BookingClaim>;
  let http: HttpTestingController;
  let router: Router;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [BookingClaim],
      providers: [
        provideRouter([{ path: 'bookings/:id', component: Destination }]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    fixture = TestBed.createComponent(BookingClaim);
    fixture.componentRef.setInput('code', 'codigo-largo');
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  const page = () => fixture.nativeElement as HTMLElement;

  it('suma la reserva con el código del enlace y lleva a la reserva dentro de la cuenta', async () => {
    const req = http.expectOne(CLAIM);
    expect(req.request.method).toBe('POST');
    req.flush(aBooking({ id: 47, idClient: 7 }));
    await fixture.whenStable();

    expect(router.url).toBe('/bookings/47');
  });

  it('con otro email muestra el aviso del backend y ofrece ingresar con otro email', async () => {
    http
      .expectOne(CLAIM)
      .flush(
        { error: 'Esta reserva se hizo con otro email. Iniciá sesión con ese email para sumarla.' },
        { status: 400, statusText: 'Bad Request' },
      );
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page().textContent).toContain(
      'Esta reserva se hizo con otro email. Iniciá sesión con ese email para sumarla.',
    );
    const buttons = Array.from(page().querySelectorAll('button, a')).map((b) =>
      b.textContent!.trim(),
    );
    expect(buttons).toContain('Ingresar con otro email');
    expect(buttons).toContain('Ver la reserva');
  });

  it('un código que no existe muestra la página 404', async () => {
    http
      .expectOne(CLAIM)
      .flush({ error: 'Reserva no encontrada' }, { status: 404, statusText: 'x' });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page().querySelector('app-error-page')).not.toBeNull();
  });
});
