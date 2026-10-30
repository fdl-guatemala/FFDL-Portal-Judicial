import { Feature } from '../../core/models/prototype';
export const feature: Feature = {
  key: 'estados',
  title: 'Estados',
  singular: 'estado',
  fields: [
    {
      key: 'nombre',
      label: 'Nombre',
      type: 'text',
      required: true,
      max: 60,
    },
    {
      key: 'esFinal',
      label: 'Es final',
      type: 'checkbox',
    },
  ],
  columns: ['nombre', 'esFinal'],
  admin: false,
};
