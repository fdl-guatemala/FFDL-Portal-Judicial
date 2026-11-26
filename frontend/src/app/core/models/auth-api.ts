export interface LoginRequest {
  correo: string;
  contrasena: string;
  mantenerSesion?: boolean;
}

export interface UsuarioAutenticadoDto {
  id: number;
  nombre: string;
  correo: string;
  rolId: number;
  rol: string;
  sucursalId: number | null;
}

export interface LoginResponse {
  expiresAt: string;
  persistente: boolean;
  usuario: UsuarioAutenticadoDto;
  vistaPrevia?: VistaPrevia;
  historicalExcel?: boolean;
}

export interface VistaPrevia {
  disponible: boolean;
  activa: boolean;
  rolId: number | null;
  rol: string | null;
  sucursalId: number | null;
  revision: string;
}

export interface RolVistaPrevia {
  id: number;
  nombre: string;
}
