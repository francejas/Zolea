import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { environment } from '../../../../environments/environment';
import { Review } from '../../../core/api/review.models';
import { ResortReviews } from './resort-reviews';

const URL = `${environment.apiUrl}/api/resorts/4/reviews`;

const review = (overrides: Partial<Review> = {}): Review => ({
  author: 'Santiago R.',
  rating: 5,
  comment: 'La carpa estaba lista al llegar.',
  createdAt: '2026-01-12T18:30:00',
  ...overrides,
});

// Las fechas del año en curso se muestran sin el año: el reloj queda fijo para que las pruebas
// no cambien de resultado cuando cambia el año.
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] });
  vi.setSystemTime(new Date(2026, 10, 26, 12));
});

afterEach(() => {
  vi.useRealTimers();
});

describe('ResortReviews', () => {
  let fixture: ComponentFixture<ResortReviews>;
  let http: HttpTestingController;
  let page: HTMLElement;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      imports: [ResortReviews],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ResortReviews);
    fixture.componentRef.setInput('resortId', 4);
    page = fixture.nativeElement;
    await fixture.whenStable();
  });

  afterEach(() => http.verify());

  async function respond(reviews: Review[]): Promise<void> {
    http.expectOne(URL).flush(reviews);
    await fixture.whenStable();
  }

  it('lista las reseñas en el orden en que llegan, con las estrellas, el autor y la fecha', async () => {
    await respond([
      review(),
      review({ author: 'Lucía M.', rating: 3, comment: null, createdAt: '2026-01-02T10:00:00' }),
    ]);

    const items = Array.from(page.querySelectorAll('.reviews__item')).map((item) =>
      Array.from(item.children)
        .map((part) => part.textContent!.replace(/\s+/g, ' ').trim())
        .join(' | '),
    );
    expect(items).toEqual([
      '5 de 5 estrellas | La carpa estaba lista al llegar. | Santiago R. · lun 12 ene',
      '3 de 5 estrellas | Lucía M. · vie 2 ene',
    ]);
  });

  it('una reseña que su autor editó lo dice', async () => {
    await respond([review({ updatedAt: '2026-01-14T09:15:00' })]);

    expect(page.querySelector('.reviews__byline')!.textContent!.replace(/\s+/g, ' ').trim()).toBe(
      'Santiago R. · lun 12 ene · editada',
    );
  });

  it('sin reseñas, lo dice', async () => {
    await respond([]);

    expect(page.textContent).toContain('Todavía nadie calificó este balneario.');
  });

  describe('ordenar y filtrar (#74)', () => {
    // Del 1 al 8 de marzo, una por día, con estos puntajes: la del 8 es la más nueva.
    const RATINGS = [5, 3, 4, 5, 1, 4, 5, 2];
    const many = () =>
      RATINGS.map((rating, i) =>
        review({
          author: `Cliente ${i + 1}`,
          rating,
          comment: `Reseña ${i + 1}`,
          createdAt: `2026-03-0${i + 1}T10:00:00`,
        }),
      );

    const comments = () =>
      Array.from(page.querySelectorAll('.reviews__comment')).map((c) => c.textContent!.trim());
    const status = () =>
      page.querySelector('.reviews__status')!.textContent!.replace(/\s+/g, ' ').trim();
    const bar = (stars: number) =>
      page.querySelector<HTMLButtonElement>(`.reviews__bar[data-stars="${stars}"]`)!;
    const all = () => page.querySelector<HTMLButtonElement>('.reviews__all')!;

    async function sortBy(value: string): Promise<void> {
      const select = page.querySelector<HTMLSelectElement>('#reviews-sort')!;
      select.value = value;
      select.dispatchEvent(new Event('change'));
      await fixture.whenStable();
    }

    async function click(target: HTMLElement): Promise<void> {
      target.click();
      await fixture.whenStable();
    }

    function button(label: string): HTMLButtonElement | undefined {
      return Array.from(page.querySelectorAll<HTMLButtonElement>('button')).find((b) =>
        b.textContent!.includes(label),
      );
    }

    it('por defecto, las más recientes primero, aunque la API las mande en otro orden', async () => {
      await respond(many());
      // La API las manda del 1 al 8: se ven del 8 para atrás, de a 5.
      expect(comments()).toEqual(['Reseña 8', 'Reseña 7', 'Reseña 6', 'Reseña 5', 'Reseña 4']);
      expect(page.querySelector<HTMLSelectElement>('#reviews-sort')!.value).toBe('recent');
    });

    it('más viejas primero', async () => {
      await respond(many());
      await sortBy('oldest');

      expect(comments()).toEqual(['Reseña 1', 'Reseña 2', 'Reseña 3', 'Reseña 4', 'Reseña 5']);
    });

    it('mayor puntaje primero; a igual puntaje, la más reciente', async () => {
      await respond(many());
      await sortBy('highest');

      expect(comments()).toEqual(['Reseña 7', 'Reseña 4', 'Reseña 1', 'Reseña 6', 'Reseña 3']);
    });

    it('menor puntaje primero; a igual puntaje, la más reciente', async () => {
      await respond(many());
      await sortBy('lowest');

      expect(comments()).toEqual(['Reseña 5', 'Reseña 8', 'Reseña 2', 'Reseña 6', 'Reseña 3']);
    });

    it('el resumen dice cuántas hay de cada estrella, y «Todas» está elegida', async () => {
      await respond(many());

      const counts = [5, 4, 3, 2, 1].map((stars) =>
        bar(stars).textContent!.replace(/\s+/g, ' ').trim(),
      );
      expect(counts).toEqual([
        '5 estrellas 3',
        '4 estrellas 2',
        '3 estrellas 1',
        '2 estrellas 1',
        '1 estrella 1',
      ]);
      expect(all().textContent).toContain('8');
      expect(all().getAttribute('aria-pressed')).toBe('true');
      expect(status()).toBe('8 reseñas');
    });

    it('una barra filtra por esas estrellas y lo anuncia', async () => {
      await respond(many());
      await click(bar(4));

      expect(comments()).toEqual(['Reseña 6', 'Reseña 3']);
      expect(bar(4).getAttribute('aria-pressed')).toBe('true');
      expect(all().getAttribute('aria-pressed')).toBe('false');
      expect(status()).toBe('2 reseñas de 4 estrellas');
    });

    it('la misma barra otra vez vuelve a todas', async () => {
      await respond(many());
      await click(bar(4));
      await click(bar(4));

      expect(bar(4).getAttribute('aria-pressed')).toBe('false');
      expect(status()).toBe('8 reseñas');
    });

    it('el filtro y el orden se combinan', async () => {
      await respond(many());
      await click(bar(5));
      await sortBy('oldest');

      expect(comments()).toEqual(['Reseña 1', 'Reseña 4', 'Reseña 7']);
      expect(status()).toBe('3 reseñas de 5 estrellas');
    });

    it('un filtro sin reseñas tiene su vacío, y «Ver todas» vuelve con el foco en «Todas»', async () => {
      await respond(many().filter((r) => r.rating !== 2));
      await click(bar(2));

      expect(page.querySelectorAll('.reviews__item').length).toBe(0);
      expect(page.textContent).toContain('No hay reseñas de 2 estrellas');
      expect(status()).toBe('0 reseñas de 2 estrellas');

      await click(button('Ver todas')!);
      expect(page.querySelectorAll('.reviews__item').length).toBe(5);
      expect(document.activeElement).toBe(all());
    });

    it('«Ver más» suma las que faltan y el foco va a la primera nueva', async () => {
      await respond(many());

      expect(page.querySelectorAll('.reviews__item').length).toBe(5);
      await click(button('Ver más')!);

      expect(page.querySelectorAll('.reviews__item').length).toBe(8);
      expect(button('Ver más')).toBeUndefined();
      expect(document.activeElement).toBe(page.querySelectorAll('.reviews__item')[5]);
    });

    it('al cambiar el filtro, vuelve a mostrar de a 5', async () => {
      await respond(many());
      await click(button('Ver más')!);
      await click(bar(5));
      await click(all());

      expect(page.querySelectorAll('.reviews__item').length).toBe(5);
    });

    it('con una sola reseña de una estrella lo dice en singular', async () => {
      await respond(many());
      await click(bar(1));

      expect(status()).toBe('1 reseña de 1 estrella');
    });
  });

  it('si falla, deja reintentar', async () => {
    http.expectOne(URL).flush({ error: 'x' }, { status: 500, statusText: 'Error' });
    await fixture.whenStable();

    expect(page.textContent).toContain('No pudimos traer las reseñas.');

    page.querySelector<HTMLButtonElement>('z-alert button')!.click();
    await fixture.whenStable();
    await fixture.whenStable();
    await respond([review()]);

    expect(page.querySelectorAll('.reviews__item').length).toBe(1);
  });
});
