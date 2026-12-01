import {
  afterNextRender,
  Component,
  computed,
  ElementRef,
  inject,
  Injector,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { LucideStar } from '@lucide/angular';
import { catchError, map, of, switchMap, tap } from 'rxjs';
import { Review } from '../../../core/api/review.models';
import { ReviewsApi } from '../../../core/api/reviews.api';
import { shortDate } from '../../../shared/utils/format';
import { ZAlert } from '../../../shared/z-alert/z-alert';
import { ZRating } from '../../../shared/z-rating/z-rating';
import { ZSkeleton } from '../../../shared/z-skeleton/z-skeleton';

type State = 'loading' | 'ready' | 'error';

/** Los órdenes de «Ordenar por» (#74). */
type ReviewSort = 'recent' | 'oldest' | 'highest' | 'lowest';

const SORTS: readonly { value: ReviewSort; label: string }[] = [
  { value: 'recent', label: 'Más recientes' },
  { value: 'oldest', label: 'Más viejas' },
  { value: 'highest', label: 'Mayor puntaje' },
  { value: 'lowest', label: 'Menor puntaje' },
];

/** Cuántas se ven de entrada, y cuántas suma «Ver más». */
const PAGE = 5;

const STARS = [5, 4, 3, 2, 1] as const;

/** La más nueva primero. `createdAt` viene sin zona, `AAAA-MM-DDThh:mm:ss`: se compara como texto. */
const newestFirst = (a: Review, b: Review) => b.createdAt.localeCompare(a.createdAt);

const COMPARE: Record<ReviewSort, (a: Review, b: Review) => number> = {
  recent: newestFirst,
  oldest: (a, b) => -newestFirst(a, b),
  // A igual puntaje, la más reciente.
  highest: (a, b) => b.rating - a.rating || newestFirst(a, b),
  lowest: (a, b) => a.rating - b.rating || newestFirst(a, b),
};

export const starsLabel = (stars: number) => (stars === 1 ? '1 estrella' : `${stars} estrellas`);
const reviewsLabel = (count: number) => (count === 1 ? '1 reseña' : `${count} reseñas`);

/**
 * Lo que opinaron del balneario, con quién lo escribió y cuándo. Se pide aparte de la Ficha: si
 * falla, la Ficha se sigue usando para reservar.
 *
 * Arriba, un resumen con una barra por cantidad de estrellas que también filtra, y «Ordenar por»
 * (#74). La API las manda todas juntas, así que se ordenan y filtran acá, y se ven de a cinco con
 * «Ver más». Lo que queda a la vista se anuncia: «2 reseñas de 4 estrellas».
 */
@Component({
  selector: 'app-resort-reviews',
  imports: [LucideStar, ZAlert, ZRating, ZSkeleton],
  templateUrl: './resort-reviews.html',
  styleUrl: './resort-reviews.scss',
})
export class ResortReviews {
  private readonly reviewsApi = inject(ReviewsApi);
  private readonly injector = inject(Injector);

  readonly resortId = input.required<number>();

  protected readonly state = signal<State>('loading');
  protected readonly reviews = signal<Review[]>([]);
  private readonly attempt = signal(0);

  protected readonly sorts = SORTS;
  protected readonly starsLabel = starsLabel;

  /** Las estrellas elegidas; null es «Todas». */
  protected readonly stars = signal<number | null>(null);
  protected readonly sort = signal<ReviewSort>('recent');
  /** Cuántas se ven: vuelve a cinco cuando cambia el filtro o el orden. */
  protected readonly shown = signal(PAGE);

  private readonly allButton = viewChild<ElementRef<HTMLButtonElement>>('allButton');
  private readonly list = viewChild<ElementRef<HTMLElement>>('list');

  /** Una barra por cantidad de estrellas, de 5 a 1, con cuántas hay y qué parte del total son. */
  protected readonly summary = computed(() => {
    const reviews = this.reviews();
    const total = reviews.length;
    return STARS.map((stars) => {
      const count = reviews.filter((review) => review.rating === stars).length;
      return { stars, count, percent: total ? Math.round((count / total) * 100) : 0 };
    });
  });

  /** Las que pasan el filtro, en el orden elegido. */
  protected readonly matching = computed(() => {
    const stars = this.stars();
    const reviews =
      stars === null ? this.reviews() : this.reviews().filter((review) => review.rating === stars);
    return [...reviews].sort(COMPARE[this.sort()]);
  });

  protected readonly visible = computed(() => this.matching().slice(0, this.shown()));
  protected readonly remaining = computed(() => this.matching().length - this.visible().length);

  /** Lo que anuncia el lector de pantalla: «8 reseñas», o «2 reseñas de 4 estrellas». */
  protected readonly status = computed(() => {
    const count = reviewsLabel(this.matching().length);
    const stars = this.stars();
    return stars === null ? count : `${count} de ${starsLabel(stars)}`;
  });

  constructor() {
    toObservable(computed(() => ({ id: this.resortId(), attempt: this.attempt() })))
      .pipe(
        tap(() => this.state.set('loading')),
        switchMap(({ id }) =>
          this.reviewsApi.listByResort(id).pipe(
            map((reviews) => ({ reviews, ok: true })),
            catchError(() => of({ reviews: [], ok: false })),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ reviews, ok }) => {
        this.reviews.set(reviews);
        this.state.set(ok ? 'ready' : 'error');
      });
  }

  protected retry(): void {
    this.attempt.update((attempt) => attempt + 1);
  }

  /** Una barra elige sus estrellas; la que ya estaba elegida vuelve a «Todas». */
  protected filterBy(stars: number | null): void {
    this.stars.set(this.stars() === stars ? null : stars);
    this.shown.set(PAGE);
  }

  /** «Ver todas», desde el vacío: el botón desaparece y el foco va a «Todas». */
  protected showAll(): void {
    this.stars.set(null);
    this.shown.set(PAGE);
    afterNextRender(() => this.allButton()?.nativeElement.focus(), { injector: this.injector });
  }

  protected onSort(event: Event): void {
    this.sort.set((event.target as HTMLSelectElement).value as ReviewSort);
    this.shown.set(PAGE);
  }

  /** Suma cinco más; el foco va a la primera nueva, así se sigue leyendo desde ahí. */
  protected showMore(): void {
    const first = this.shown();
    this.shown.update((shown) => shown + PAGE);
    afterNextRender(
      () =>
        this.list()?.nativeElement.querySelectorAll<HTMLElement>('.reviews__item')[first]?.focus(),
      { injector: this.injector },
    );
  }

  protected author(review: Review): string {
    return review.author ?? 'Un cliente';
  }

  protected date(review: Review): string {
    return shortDate(review.createdAt.slice(0, 10));
  }
}
