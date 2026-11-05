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
}
