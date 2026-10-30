import { Feature } from '../../core/models/prototype';
export const feature: Feature = {
  key: 'roles',
  title: 'Roles',
  singular: 'rol',
  fields: [
    {
      key: 'nombre',
      label: 'Nombre',
      type: 'text',
      required: true,
      max: 50,
    },
  ],
  columns: ['nombre'],
  admin: false,
};
