import { Feature } from '../../core/models/prototype';
export const feature: Feature = {
  key: 'actuaciones',
  title: 'Actuaciones',
  singular: 'actuación',
  fields: [
    {
      key: 'casoId',
      label: 'Expediente',
      type: 'select',
      relation: 'casos',
      required: true,
    },
    {
      key: 'demandadoId',
      label: 'Demandado (vacío = general)',
      type: 'select',
      relation: 'demandados',
      required: false,
    },
    {
      key: 'fecha',
      label: 'Fecha',
      type: 'date',
      required: true,
    },
    {
      key: 'descripcion',
      label: 'Descripción',
      type: 'textarea',
      required: true,
    },
    {
      key: 'usuarioId',
      label: 'Usuario que registra',
      type: 'text',
      readonly: true,
    },
  ],
  columns: ['fecha', 'casoId', 'demandadoId', 'descripcion'],
  admin: false,
};
