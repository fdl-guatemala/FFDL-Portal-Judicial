export type Value = string | number | boolean | null;
export interface Row {
  id: number;
  [key: string]: Value;
}
export type Entity =
  | 'casos'
  | 'demandados'
  | 'actuaciones'
  | 'documentos'
  | 'usuarios'
  | 'roles'
  | 'sucursales'
  | 'grupos'
  | 'estados'
  | 'oficiales'
  | 'tipos-juicio'
  | 'tipos-garantia'
  | 'juzgados'
  | 'categorias-documentos';
export interface Field {
  key: string;
  label: string;
  type?: 'text' | 'email' | 'password' | 'number' | 'date' | 'checkbox' | 'textarea' | 'select';
  required?: boolean;
  max?: number;
  min?: number;
  step?: number;
  relation?: Entity;
  readonly?: boolean;
}
export interface Feature {
  key: Entity;
  title: string;
  singular: string;
  fields: Field[];
  columns: string[];
  admin?: boolean;
}
export interface Option {
  value: number;
  label: string;
}
export interface AuditEntry {
  id: number;
  usuarioId: number;
  accion: string;
  tabla: string;
  registroId: number;
  valorAnterior: Row | null;
  valorNuevo: Row | null;
  fecha: string;
}
export interface Profile {
  id: number;
  nombre: string;
  rol: string;
  sucursalId: number | null;
}
