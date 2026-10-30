import { Feature } from '../../core/models/prototype';
export const feature: Feature = {
  key: 'sucursales',
  title: 'Sucursales',
  singular: 'sucursal',
  fields: [
    {
      key: 'codigo',
      label: 'Código',
      type: 'text',
      required: true,
      max: 10,
    },
    {
      key: 'nombre',
      label: 'Nombre',
      type: 'text',
      required: true,
      max: 100,
    },
  ],
  columns: ['codigo', 'nombre'],
  admin: false,
};
