import { Feature } from '../../core/models/prototype';
export const feature: Feature = {
  key: 'grupos',
  title: 'Grupos',
  singular: 'grupo',
  fields: [
    {
      key: 'codigo',
      label: 'Código',
      type: 'text',
      required: true,
      max: 30,
    },
    {
      key: 'nombre',
      label: 'Nombre',
      type: 'text',
      max: 150,
    },
    {
      key: 'version',
      label: 'Versión',
      type: 'text',
      readonly: true,
    },
  ],
  columns: ['codigo', 'nombre'],
  admin: false,
};
