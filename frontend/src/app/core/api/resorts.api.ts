import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { environment } from '../../../environments/environment';
import { Observable } from 'rxjs';
import {
  Resort,
  ResortActionResponse,
  ResortFilters,
  ResortPhoto,
  ResortRegistrationRequest,
  ResortRequest,
  ResortSummary,
  SearchInterpretation,
} from './resort.models';

@Injectable({
  providedIn: 'root',
})
export class ResortsApi {
  private http = inject(HttpClient);
  private apiUrl = `${environment.apiUrl}/api/resorts`;

  /**
   * Los balnearios activos. Sin filtros, todos; con alguno, solo los que tienen al menos una unidad
   * que los cumple (y libre, si vinieron fechas). Los filtros vacíos no viajan.
   */
  list(filters: ResortFilters = {}): Observable<Resort[]> {
    return this.http.get<Resort[]>(this.apiUrl, { params: toParams(filters) });
  }

  /**
   * Los filtros de una frase como «carpa en Mar del Plata el finde que viene, con pileta», con la IA
   * (GH-69). No busca: devuelve los filtros para ponerlos y buscar con `list`. Responde 503 si la IA
   * no está disponible (sin clave, apagada o sin cuota).
   */
  interpretSearch(text: string): Observable<SearchInterpretation> {
    return this.http.post<SearchInterpretation>(`${this.apiUrl}/search/interpret`, { text });
  }

  get(id: string): Observable<Resort> {
    return this.http.get<Resort>(`${this.apiUrl}/${id}`);
  }

  /**
   * El balneario del administrador de la sesión, con todas sus unidades, también las bloqueadas.
   * Responde 404 si el administrador no tiene balneario asignado.
   */
  mine(): Observable<Resort> {
    return this.http.get<Resort>(`${this.apiUrl}/my`);
  }

  /** Guarda los datos y los servicios del balneario del administrador de la sesión. */
  updateMine(request: ResortRequest): Observable<ResortActionResponse> {
    return this.http.put<ResortActionResponse>(`${this.apiUrl}/my`, request);
  }

  /** Todos los balnearios, también los inactivos, con su administrador. Solo la cuenta de Zolea. */
  all(): Observable<ResortSummary[]> {
    return this.http.get<ResortSummary[]>(`${this.apiUrl}/all`);
  }

  /** Da de alta un balneario junto con su administrador. Solo la cuenta de Zolea. */
  register(request: ResortRegistrationRequest): Observable<ResortActionResponse> {
    return this.http.post<ResortActionResponse>(this.apiUrl, request);
  }

  /**
   * La baja del balneario: deja de aparecer en la Portada y no toma reservas nuevas; las que ya
   * tiene siguen valiendo. Su administrador o la cuenta de Zolea.
   */
  deactivate(id: number): Observable<ResortActionResponse> {
    return this.http.put<ResortActionResponse>(`${this.apiUrl}/${id}/inactive`, {});
  }

  /** Lo vuelve a publicar en la Portada. */
  activate(id: number): Observable<ResortActionResponse> {
    return this.http.put<ResortActionResponse>(`${this.apiUrl}/${id}/active`, {});
  }

  /**
   * Suma fotos al final del balneario del administrador: jpg, png o webp, de hasta 5 MB, hasta 10
   * en total. Si una no sirve no se guarda ninguna (400, con cuál y por qué). Devuelve todas.
   */
  uploadPhotos(files: File[]): Observable<ResortPhoto[]> {
    const body = new FormData();
    files.forEach((file) => body.append('files', file, file.name));
    return this.http.post<ResortPhoto[]>(`${this.apiUrl}/my/photos`, body);
  }

  /** El orden nuevo: todas las fotos, cada una una vez. La primera es la portada. */
  orderPhotos(photoIds: number[]): Observable<ResortPhoto[]> {
    return this.http.put<ResortPhoto[]>(`${this.apiUrl}/my/photos/order`, { photoIds });
  }

  /** Borra una foto del balneario del administrador. 404 si ya no está. */
  deletePhoto(photoId: number): Observable<void> {
    return this.http.delete<void>(`${this.apiUrl}/my/photos/${photoId}`);
  }

  /** Los `idRentalUnit` reservados en esas fechas, contando los dos extremos. */
  occupiedUnits(id: number | string, from: string, to: string): Observable<number[]> {
    return this.http.get<number[]>(`${this.apiUrl}/${id}/occupied-units`, {
      params: { from, to },
    });
  }
}

function toParams(filters: ResortFilters): HttpParams {
  let params = new HttpParams();
  if (filters.from && filters.to) {
    params = params.set('from', filters.from).set('to', filters.to);
  }
  if (filters.type) params = params.set('type', filters.type);
  if (filters.maxPrice != null) params = params.set('maxPrice', filters.maxPrice);
  if (filters.amenityIds?.length) params = params.set('amenityIds', filters.amenityIds.join(','));
  if (filters.minRating != null) params = params.set('minRating', filters.minRating);
  if (filters.stars != null) params = params.set('stars', filters.stars);
  if (filters.sort) params = params.set('sort', filters.sort);
  return params;
}
