import { Feature } from '../../core/models/prototype';
export const feature: Feature = {
  key: 'oficiales',
  title: 'Oficiales',
  singular: 'oficial',
  fields: [
    {
      key: 'nombre',
      label: 'Nombre',
      type: 'text',
      required: true,
      max: 100,
    },
  ],
  columns: ['nombre'],
  admin: false,
};
