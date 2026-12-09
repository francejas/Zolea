/** Los balnearios, como los devuelve `/api/resorts`. Escritos a mano contra `/v3/api-docs`. */

export type UnitType = 'TENT' | 'UMBRELLA';

export interface Amenity {
  idAmenity: number;
  name: string;
}

/** El pedido de `POST /api/amenities` y de `PUT /api/amenities/{id}`: solo el nombre. */
export interface AmenityRequest {
  name: string;
}

export interface RentalUnit {
  idRentalUnit: number;
  type: UnitType;
  identifier: string;
  dailyPrice: number;
  isBlocked: boolean;
  resortId: number;
  /** Dada de baja: definitivo. Sigue en la lista del administrador para conservar el historial. */
  retired: boolean;
  /**
   * Reservas pendientes o confirmadas que todavía no terminaron. Solo las trae el listado del
   * administrador (y lo que devuelven precio, bloqueo y baja); para un cliente vienen en `null`.
   */
  upcomingBookings?: number | null;
  /** `YYYY-MM-DD`: el primer día desde hoy en que está reservada. `null` si no tiene reservas por delante. */
  nextBookingDate?: string | null;
  /**
   * La casilla en el plano del balneario: columna y fila, desde 0, con el mar arriba. Las dos en
   * `null` si la unidad no está ubicada. Si ninguna unidad del balneario tiene casilla, el plano se
   * arma solo, por tipo y por la letra del identificador.
   */
  posX?: number | null;
  posY?: number | null;
}

/** Una unidad y su casilla, para `PUT /api/resorts/my/plan`. Sin casilla, sale del plano. */
export interface UnitPosition {
  idRentalUnit: number;
  posX: number | null;
  posY: number | null;
}

/** El pedido de `POST /api/rental-units`. `resortId` es el `idManagedResort` de la sesión. */
export interface RentalUnitRequest {
  type: UnitType;
  identifier: string;
  dailyPrice: number;
  isBlocked: boolean;
  resortId: number;
}

/** Una foto subida desde Mi balneario: `url` es pública y se pone tal cual en un `<img>`. */
export interface ResortPhoto {
  idPhoto: number;
  url: string;
}

export interface Resort {
  idResort: number;
  name: string;
  location: string;
  /** La portada: la primera de `photos` o, sin fotos subidas, la dirección que tenía cargada. */
  coverPhotoUrl: string | null;
  /** Las fotos subidas, en el orden elegido. Vacía si no tiene. */
  photos: ResortPhoto[];
  description: string | null;
  active: boolean;
  amenities: Amenity[];
  rentalUnits: RentalUnit[];
  /** Cuántas unidades cumplen la búsqueda: solo viene cuando se buscó con fechas; si no, null. */
  availableUnits?: number | null;
  /** El promedio de las reseñas, con un decimal; null si todavía no tiene ninguna. */
  averageRating?: number | null;
  /** Cuántas reseñas tiene. */
  reviewCount?: number;
  /**
   * «Lo que dicen los clientes»: un resumen automático de las reseñas, de dos o tres frases (GH-69).
   * Se genera al crear o editar una reseña; null si todavía no hay.
   */
  reviewSummary?: string | null;
  /** El teléfono o WhatsApp de contacto, público (GH-98); null si no lo cargó. */
  contactPhone?: string | null;
  /** El email de contacto, público (GH-98); null si no lo cargó. */
  contactEmail?: string | null;
}

/**
 * El pedido de `PUT /api/resorts/my`. Va siempre completo: una descripción vacía es la que el
 * administrador borró. La foto no viaja: las fotos se suben aparte, y sin el campo el backend deja
 * la dirección que tenía (GH-67). El email del administrador tampoco: no se cambia por esta vía.
 */
export interface ResortRequest {
  name: string;
  location: string;
  description: string;
  /** Los servicios que ofrece. Una lista vacía los saca todos. */
  amenityIds: number[];
  /** El contacto público (GH-98): vacío, se borra. */
  contactPhone: string;
  contactEmail: string;
}

/** El administrador de un balneario en la lista de la cuenta de Zolea. */
export interface ResortSummaryAdmin {
  firstName: string;
  lastName: string;
  email: string;
}

/** Una fila de `GET /api/resorts/all` (#71): activos e inactivos, para la cuenta de Zolea. */
export interface ResortSummary {
  idResort: number;
  name: string;
  location: string;
  active: boolean;
  /** Las unidades, sin las dadas de baja. */
  unitCount: number;
  /** `null` si todavía no tiene administrador. */
  admin: ResortSummaryAdmin | null;
}

/** La cuenta del administrador que se crea con el balneario. La contraseña es provisoria. */
export interface AdminAccountRequest {
  firstName: string;
  lastName: string;
  email: string;
  /** Con el código de país, como lo arma `joinPhone`. */
  phone: string;
  dni: string;
  password: string;
}

/**
 * El pedido de `POST /api/resorts` (#71): el balneario y su administrador. Los errores de un campo
 * del administrador llegan en `campos` como `admin.email`.
 */
export interface ResortRegistrationRequest {
  name: string;
  location: string;
  admin: AdminAccountRequest;
}

/** Lo que responden editar, activar y desactivar: un mensaje y el balneario como quedó. */
export interface ResortActionResponse {
  message: string;
  resort: Resort;
}

/**
 * Los filtros opcionales de `GET /api/resorts`. Las fechas van las dos o ninguna, `YYYY-MM-DD`;
 * `maxPrice` incluye ese valor y `amenityIds` pide que estén todos.
 */
export interface ResortFilters {
  from?: string | null;
  to?: string | null;
  type?: UnitType | null;
  maxPrice?: number | null;
  amenityIds?: number[];
  /** El promedio mínimo de las reseñas, de 1 a 5 (#73). */
  minRating?: number | null;
  /** Las estrellas exactas, de 1 a 5: un promedio de 4,0 a 4,9 cuenta como 4 (#73). */
  stars?: number | null;
  /** `rating`: por promedio, de mayor a menor. Sin mandar, el orden de siempre (#73). */
  sort?: ResortSort | null;
}

/** El orden de la Portada: el único que se pide es por puntaje. */
export type ResortSort = 'rating';

/**
 * Lo que responde `POST /api/resorts/search/interpret` (GH-69): los filtros que salieron de una
 * frase, ya revisados por el backend. Las fechas vienen las dos o ninguna, desde hoy; los servicios,
 * solo los del catálogo. `q` es el balneario o la ciudad.
 */
export interface SearchInterpretation {
  q: string | null;
  from: string | null;
  to: string | null;
  type: UnitType | null;
  maxPrice: number | null;
  amenityIds: number[];
  /** El promedio mínimo de las reseñas, de 1 a 5. */
  minRating: number | null;
}
