import { Entity, Profile } from '../models/prototype';

const editors = ['Asistente', 'Asesor legal'];
const branchReaders = [...editors, 'Gerente de sucursal'];
export const catalogues = [
  'roles',
  'sucursales',
  'estados',
  'oficiales',
  'tipos-juicio',
  'tipos-garantia',
  'juzgados',
  'categorias-documentos',
];
const records = ['casos', 'demandados', 'grupos', 'actuaciones', 'documentos'];

export function globalScope(user: Profile): boolean {
  return ['Admin', 'Gerencia general', 'Auditoria', 'Jefe de operaciones'].includes(user.rol);
}

export function readRecords(user: Profile): boolean {
  return globalScope(user) || (branchReaders.includes(user.rol) && user.sucursalId !== null);
}

export function writeEntity(
  user: Profile,
  entity: Entity | 'auditoria',
  creating = false,
): boolean {
  if (entity === 'auditoria' || entity === 'estados') return false;
  if (entity === 'juzgados') return ['Admin', ...editors].includes(user.rol);
  if (entity === 'categorias-documentos') return ['Admin', ...editors].includes(user.rol);
  if (user.rol === 'Admin') return true;
  if (
    ['oficiales', 'tipos-juicio', 'tipos-garantia'].includes(entity) &&
    editors.includes(user.rol)
  )
    return true;
  return (
    records.includes(entity) &&
    editors.includes(user.rol) &&
    user.sucursalId !== null &&
    !(entity === 'grupos' && creating)
  );
}

// Only existing local routes; no outlets, encoded separators or matrix parameters.
export function permittedDestination(value: string | null, user: Profile): boolean {
  if (value === '/sucursales/correlativos') return user.rol === 'Admin';
  if (!value || /[\\\u0000-\u0020]/.test(value)) return false;
  const path = value.split(/[?#]/, 1)[0];
  if (path === '/reportes') return readRecords(user);
  if (path === '/auditoria/exportaciones') return user.rol === 'Admin';
  if (/^\/casos\/registrados\/[1-9]\d*\/editar$/.test(path)) return writeEntity(user, 'casos');
  if (/^\/casos\/registrados\/[1-9]\d*\/demandados\/[1-9]\d*\/editar$/.test(path))
    return writeEntity(user, 'demandados');
  if (/^\/casos\/registrados\/[1-9]\d*$/.test(path)) return readRecords(user);
  const match = /^\/([a-z-]+)(?:\/(nuevo|[1-9]\d*)(?:\/(editar))?)?$/.exec(path);
  if (!match || (match[2] === 'nuevo' && match[3])) return false;
  const [, entity, id, edit] = match;
  if (entity === 'acceso-denegado') return !id;
  if (['dashboard', 'panel-control'].includes(entity)) return !id && readRecords(user);
  if (![...records, ...catalogues, 'usuarios', 'auditoria'].includes(entity)) return false;
  if (['usuarios', 'auditoria'].includes(entity) && user.rol !== 'Admin') return false;
  if (records.includes(entity) && !readRecords(user)) return false;
  return id === 'nuevo' || edit ? writeEntity(user, entity as Entity, id === 'nuevo') : true;
}
