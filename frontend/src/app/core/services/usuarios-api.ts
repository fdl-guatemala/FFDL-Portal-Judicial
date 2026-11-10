import { HttpClient, HttpParams } from '@angular/common/http';
import { Service, inject } from '@angular/core';
import { API_BASE_URL, apiUrl } from '../http/api-config';

export interface UsuarioDto {
  readonly id: number;
  nombre: string;
  correo: string;
  rolId: number;
  sucursalId: number | null;
  activo: boolean;
  readonly creadoEn: string | null;
  readonly version: number;
}

export interface UsuarioPayload {
  nombre: string;
  correo: string;
  contrasena?: string;
  rolId: number;
  sucursalId: number | null;
  activo: boolean;
  version?: number;
}

export interface RolDto {
  readonly id: number;
  nombre: string;
}

@Service()
export class UsuariosApi {
  private readonly http = inject(HttpClient);
  private readonly base = inject(API_BASE_URL);

  listar() {
    return this.http.get<UsuarioDto[]>(apiUrl(this.base, 'usuarios'));
  }

  obtener(id: number) {
    return this.http.get<UsuarioDto>(apiUrl(this.base, `usuarios/${id}`));
  }

  crear(payload: UsuarioPayload) {
    return this.http.post<UsuarioDto>(apiUrl(this.base, 'usuarios'), payload);
  }

  actualizar(id: number, payload: UsuarioPayload) {
    return this.http.put<UsuarioDto>(apiUrl(this.base, `usuarios/${id}`), payload);
  }

  eliminar(id: number, version: number) {
    const params = new HttpParams().set('version', version);
    return this.http.delete<void>(apiUrl(this.base, `usuarios/${id}`), { params });
  }

  roles() {
    return this.http.get<RolDto[]>(apiUrl(this.base, 'roles'));
  }
}
