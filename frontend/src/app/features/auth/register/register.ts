import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  input,
  signal,
  untracked,
  viewChildren,
} from '@angular/core';
import {
  form,
  FormField,
  readonly,
  ReadonlyFieldTree,
  required,
  submit,
} from '@angular/forms/signals';
import { Router, RouterLink } from '@angular/router';
import { LucideEye, LucideEyeOff } from '@lucide/angular';
import { firstValueFrom } from 'rxjs';
import { PublicBooking } from '../../../core/api/booking.models';
import { BookingsApi } from '../../../core/api/bookings.api';
import { ClientRequest } from '../../../core/api/client.models';
import {
  DEFAULT_PHONE_COUNTRY,
  joinPhone,
  PHONE_COUNTRIES,
  phoneCountry,
} from '../../../shared/utils/phone';
import { ClientsApi } from '../../../core/api/clients.api';
import { toFieldErrors, toUserMessage } from '../../../core/errors/error-message';
import { SessionService } from '../../../core/session/session.service';
import { ZAlert } from '../../../shared/z-alert/z-alert';
import { ZBtn } from '../../../shared/z-btn/z-btn';
import { ZField } from '../../../shared/z-field/z-field';
import { keepDigits, personalDataRules } from '../client-rules';
import { backParamsOf, homeFor, resolveBackTo } from '../login/login';

/** El formulario: el pedido (`ClientRequest`) más el país del teléfono, que viaja pegado al número. */
type RegisterModel = ClientRequest & { phoneCountry: string };

/**
 * Crear cuenta (9.2). El alta de un cliente: `ClientsApi.register()` y, si se crea, entra
 * directo con `SessionService.login()` y va al `volver` que trajo de Ingresar (lo que eligió en la
 * Ficha antes de que le pidieran cuenta) o, si no hay, a su Inicio.
 *
 * El backend contesta los errores de dos formas. Los datos inválidos (400 con `campos`) se pegan
 * en cada campo con `toFieldErrors`. Un email, teléfono o DNI repetido llega como mensaje general
 * y va en el aviso de arriba, con `toUserMessage`.
 */
@Component({
  selector: 'app-register',
  imports: [FormField, RouterLink, LucideEye, LucideEyeOff, ZAlert, ZBtn, ZField],
  templateUrl: './register.html',
  styleUrl: './register.scss',
})
export class Register {
  private readonly clientsApi = inject(ClientsApi);
  private readonly bookingsApi = inject(BookingsApi);
  private readonly session = inject(SessionService);
  private readonly router = inject(Router);

  /** Los controles en el orden en que se ven: el foco va al primero con error. */
  private readonly controls = viewChildren<ElementRef<HTMLInputElement>>('control');

  /** `?volver=`, que trae de Ingresar: adonde ir después de crear la cuenta. */
  readonly volver = input<string | string[]>();
  protected readonly backParams = computed(() => backParamsOf(this.router, this.volver()));

  /**
   * `?booking=`, que trae «Creá tu cuenta» de una reserva de mostrador (GH-99): el código de su
   * enlace. Con él el email de la reserva va precargado y sin poder cambiarse, y al terminar el
   * registro la reserva queda en la cuenta nueva.
   */
  readonly booking = input<string>();
  /** La reserva que se va a sumar, o `null` mientras carga o si el enlace ya no sirve para eso. */
  protected readonly claimed = signal<PublicBooking | null>(null);
  protected readonly claimState = signal<'none' | 'loading' | 'ready' | 'unavailable'>('none');

  protected readonly countries = PHONE_COUNTRIES;

  // Los campos se llaman igual que en el pedido al backend (`ClientRequest`), así `toFieldErrors`
  // pega cada error en su campo. `phone` son solo los números; el código sale de `phoneCountry`.
  protected readonly registerForm = form(
    signal<RegisterModel>({
      firstName: '',
      lastName: '',
      email: '',
      phone: '',
      phoneCountry: DEFAULT_PHONE_COUNTRY,
      dni: '',
      password: '',
    }),
    (path) => {
      personalDataRules(path);
      required(path.password, { message: 'Elegí una contraseña.' });
      // Con una reserva de mostrador el email es el de la reserva: no se cambia.
      readonly(path.email, () => this.claimState() === 'ready');
    },
  );

  constructor() {
    effect(() => {
      const code = this.booking();
      untracked(() => this.loadBooking(code));
    });
  }

  /** Trae la reserva del enlace y precarga el email y el nombre del titular (editable). */
  private loadBooking(code: string | undefined): void {
    this.claimed.set(null);
    if (!code) {
      this.claimState.set('none');
      return;
    }
    this.claimState.set('loading');
    this.bookingsApi.byLink(code).subscribe({
      next: (booking) => {
        if (!booking.claimable || !booking.claimEmail) {
          this.claimState.set('unavailable');
          return;
        }
        const [firstName, ...rest] = (booking.claimName ?? '').trim().split(/\s+/);
        this.registerForm.email().value.set(booking.claimEmail);
        if (!this.registerForm.firstName().value()) {
          this.registerForm.firstName().value.set(firstName ?? '');
          this.registerForm.lastName().value.set(rest.join(' '));
        }
        this.claimed.set(booking);
        this.claimState.set('ready');
      },
      error: () => this.claimState.set('unavailable'),
    });
  }

  /** El error general de arriba: un duplicado, sin conexión, etc. */
  protected readonly formError = signal('');
  protected readonly showPassword = signal(false);

  /** El campo mostró su error: se marca también para el lector de pantalla. */
  protected hasError(field: ReadonlyFieldTree<unknown>): boolean {
    const state = field();
    return state.touched() && state.errors().length > 0;
  }

  /** El país elegido para el teléfono: da el ejemplo del campo. */
  protected readonly country = computed(() =>
    phoneCountry(this.registerForm.phoneCountry().value()),
  );

  protected setCountry(event: Event): void {
    this.registerForm.phoneCountry().value.set((event.target as HTMLSelectElement).value);
  }

  /** Teléfono y DNI son solo números (`keepDigits`). */
  protected onlyDigits(event: Event, field: 'phone' | 'dni'): void {
    this.registerForm[field]().value.set(keepDigits(event));
  }

  protected onSubmit(event: Event): void {
    event.preventDefault();
    void this.register();
  }

  private async register(): Promise<void> {
    // Mientras el pedido está en curso no se manda otro: el botón también queda deshabilitado.
    if (this.registerForm().submitting()) return;
    this.formError.set('');

    await submit(this.registerForm, async () => {
      const { phoneCountry: country, ...value } = this.registerForm().value();
      const request: ClientRequest = { ...value, phone: joinPhone(country, value.phone) };
      // Con la reserva de mostrador a la vista, el código viaja y el backend la suma a la cuenta nueva.
      const toClaim = this.claimState() === 'ready' ? this.claimed() : null;
      if (toClaim) request.bookingCode = this.booking();

      try {
        await firstValueFrom(this.clientsApi.register(request));
      } catch (error) {
        const err = error as HttpErrorResponse;
        const fieldErrors = toFieldErrors(this.registerForm, err);
        if (fieldErrors.length > 0) return fieldErrors;

        this.formError.set(toUserMessage(err));
        return;
      }

      try {
        await firstValueFrom(this.session.login(request.email, request.password));
      } catch {
        // La cuenta ya existe: reintentar el alta daría «ya registrado». Se manda a Ingresar.
        this.formError.set('Creamos tu cuenta, pero no pudimos ingresar. Probá desde Ingresar.');
        return;
      }

      // Adonde venía o al Inicio, como al ingresar. El botón sigue en «cargando» hasta llegar.
      if (toClaim) {
        await this.router.navigate(['/bookings', toClaim.id]);
        return;
      }
      const backTo = resolveBackTo(this.router, this.volver());
      await this.router.navigateByUrl(backTo ?? homeFor('USER'));
      return;
    });

    this.focusFirstInvalid();
  }

  /** Al enviar con errores, el foco va al primer campo con error (sistema de diseño, «Campo»). */
  private focusFirstInvalid(): void {
    const fields = this.registerForm;
    const ordered = [
      fields.firstName,
      fields.lastName,
      fields.email,
      fields.phone,
      fields.dni,
      fields.password,
    ];
    const index = ordered.findIndex((field) => this.hasError(field));
    if (index >= 0) this.controls()[index]?.nativeElement.focus();
  }
}
