import { Feature } from '../../core/models/prototype';
export const feature: Feature = {
  key: 'usuarios',
  title: 'Usuarios',
  singular: 'usuario',
  fields: [
    {
      key: 'nombre',
      label: 'Nombre',
      type: 'text',
      required: true,
      max: 100,
    },
    {
      key: 'correo',
      label: 'Correo',
      type: 'email',
      required: true,
      max: 150,
    },
    {
      key: 'contrasena',
      label: 'Contraseña (se descarta al simular)',
      type: 'password',
      required: true,
      max: 72,
    },
    {
      key: 'rolId',
      label: 'Rol',
      type: 'select',
      relation: 'roles',
      required: true,
    },
    {
      key: 'sucursalId',
      label: 'Sucursal',
      type: 'select',
      relation: 'sucursales',
      required: false,
    },
    {
      key: 'activo',
      label: 'Activo',
      type: 'checkbox',
    },
    {
      key: 'creadoEn',
      label: 'Creado en',
      type: 'text',
      readonly: true,
    },
  ],
  columns: ['nombre', 'correo', 'rolId', 'sucursalId', 'activo'],
  admin: true,
};
