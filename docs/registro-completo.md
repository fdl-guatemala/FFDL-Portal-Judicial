# Registro completo de expedientes

## POST /api/casos/registro-completo

Solicitud:

```json
{
  "caso": {
    "correlativo": 123,
    "fechaTrasladoJuridico": "2026-11-03",
    "noAsistenciaFinanciera": "AF-123",
    "juzgado": "Juzgado competente"
  },
  "grupo": { "codigo": "GR-123", "nombre": "Grupo de credito" },
  "demandados": [
    {
      "nombre": "Demandado uno",
      "capital": 100.00,
      "gastosAdministrativos": 20.00,
      "mora": 5.00,
      "gastosCobranza": 10.00,
      "edictos": 3.00,
      "montoDemanda": 999.00
    }
  ]
}
```

`caso` admite los campos actuales de `CasoDto`: sucursalId, correlativo,
noAsistenciaFinanciera, tipoGarantiaId, fechaTrasladoJuridico, juzgado,
noExpediente, oficialId, tipoJuicioId, estadoId, fechaPresentacionDemanda y
los indicadores booleanos existentes. No admite `grupoId` existente.
Los IDs y versiones de creacion se asignan en servidor.

Sin `grupo` (omitido o null), debe existir exactamente un demandado.
Con grupo nuevo se admite uno o varios; codigo y nombre son obligatorios.
Codigo: maximo 30 caracteres, unico global. Nombre de grupo: maximo 150.
No se modifica la cardinalidad de expedientes historicos ni los endpoints viejos.

Cada demandado admite nombre, montoDemanda, las cinco bases financieras,
origenDatos y referenciaOrigen. No admite IDs de demandados/casos existentes.
Las bases omitidas/null se interpretan como cero segun el contrato financiero.
Los derivados enviados por el cliente se ignoran; el servidor reutiliza
CalculoFinanciero (BigDecimal, costas HALF_UP a dos decimales antes del total).
MontoDemanda es independiente. Las deudas nunca se agregan ni se duplican.

Respuesta: HTTP 201, Location `/api/casos/{id}`, cuerpo:

```json
{
  "caso": { "id": 1, "sucursalId": 1, "grupoId": 1, "version": 0 },
  "grupo": { "id": 1, "codigo": "GR-123", "nombre": "Grupo de credito", "version": 0 },
  "demandados": [
    { "id": 1, "casoId": 1, "saldoSistema": 125.00, "costasProcesales": 13.50, "totalCobrar": 151.50, "version": 0 }
  ]
}
```

El ejemplo abrevia los DTO: la respuesta incluye los campos completos actuales
de caso y demandados, y las versiones finales. Grupo es null en individuales.

## POST /api/casos/{casoId}/grupo

```json
{
  "versionCaso": 0,
  "grupo": { "codigo": "GR-124", "nombre": "Grupo nuevo" }
}
```

Crea un grupo nuevo y lo vincula a un caso sin grupo. No adopta, reemplaza ni
desvincula grupos existentes. Respuesta HTTP 201, Location `/api/grupos/{id}`,
con el mismo envoltorio: caso actualizado, grupo creado y `demandados: []`
(esta operacion no registra demandados). Utilizar la version devuelta para editar.

## Permisos, integridad y auditoria

- Admin puede registrar casos en cualquier sucursal, indicandola en caso.sucursalId.
- Asistente y Asesor legal usan su sucursal autenticada. Una sucursal distinta en el cuerpo se
  rechaza; no se utiliza como autoridad. Puede crear grupos solo dentro de estas
  operaciones atomicas. POST /api/grupos sigue reservado a Admin.
- Gerente de sucursal solo consulta su sucursal. Jefe de operaciones,
  Gerencia general y Auditoria solo consultan globalmente. Ninguno puede
  registrar ni vincular grupos. La vista previa nunca permite escrituras.
- Se comprueban permisos en HTTP y servicios; el caso existente se bloquea y
  refresca antes de revalidar alcance, version y ausencia de grupo.
- UNIQUE y claves foraneas permanecen vigentes. Las carreras de codigo o
  relacion producen conflicto; todo el registro y su auditoria se revierten.
- Se registra CREAR en casos con el grupo final, CREAR en grupos con codigo y
  nombre, y VINCULAR_GRUPO en casos con grupoId anterior null y nuevo asignado.
  Todos usan el actor autenticado. La vinculacion a caso existente genera solo
  CREAR grupo y VINCULAR_GRUPO, sin un MODIFICAR redundante.
- 400: datos invalidos, cardinalidad, IDs inconsistentes o desbordamiento
  financiero. 403: rol/sucursal no autorizados. 404: caso ajeno o inexistente.
  409: duplicados, version antigua, caso ocupado o conflicto de bloqueo.

No se requiere migracion ni sucursal_id en grupos. No hay cambios en MySQL,
datos existentes, frontend ni infraestructura.

## Contrato para la futura interfaz Angular

El formulario completo de demandado sera reutilizable. Mostrar grupo opcional;
sin grupo, mostrar solo el primer demandado. Con grupo, permitir varios.
Conservar temporalmente campos ocultos al alternar el grupo, pero al enviar sin
grupo incluir exclusivamente el primer demandado. Los resultados financieros
son de solo lectura y se toman de la respuesta del backend. Esta fase no
implementa interfaz ni conexion Angular.
