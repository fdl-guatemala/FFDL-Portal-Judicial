# Prototipo judicial FFDL

- Se revisaron DTO, controladores, repositorio de historial, servicios financieros y esquema SQL versionado. No se consultó ni modificó una base de datos activa.
- El Excel original no está en el repositorio. Queda pendiente contrastar `resumen` y `fichaIndividual_example` cuando se facilite su ruta.
- El backend no expone total a cobrar ni implementa su cálculo. Se muestra pendiente; no se suma deuda entre demandados. La fórmula mencionada por el usuario requiere contrastarse con el original y acordar tratamiento de valores ausentes antes de integrarse.
- Última gestión es una proyección de la descripción de la actuación más reciente (fecha e ID), no una propiedad nueva del contrato.
- No existe relación documento–actuación en DTO o SQL: se muestran documentos del caso/demandado sin atribuirlos a actuaciones.
- Todos los datos siguen siendo mocks en memoria. No se añadieron llamadas HTTP, autenticación, almacenamiento ni URLs de descarga. El detalle documental permite consultar metadatos; descarga pendiente de contrato de archivos.
- El acceso real, la concurrencia con `version` y las operaciones deben ser validados por el backend al integrar. Los guards y perfiles actuales son de demostración.
