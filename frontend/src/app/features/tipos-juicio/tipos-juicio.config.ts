import { Feature } from '../../core/models/prototype';
export const feature: Feature = {
  key: 'tipos-juicio',
  title: 'Tipos de juicio',
  singular: 'tipo de juicio',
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
