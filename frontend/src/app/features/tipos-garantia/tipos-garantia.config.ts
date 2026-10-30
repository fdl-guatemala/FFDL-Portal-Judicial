import { Feature } from '../../core/models/prototype';
export const feature: Feature = {
  key: 'tipos-garantia',
  title: 'Tipos de garantía',
  singular: 'tipo de garantía',
  fields: [
    {
      key: 'nombre',
      label: 'Nombre',
      type: 'text',
      required: true,
      max: 80,
    },
  ],
  columns: ['nombre'],
  admin: false,
};
