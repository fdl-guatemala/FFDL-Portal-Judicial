# Registro completo de expedientes

Contrato vigente según `RegistroCompletoDto`, `RegistroExpedienteService`,
`CasoService`, `DemandadoService` y sus pruebas HTTP, transaccionales y Angular.
El formulario integrado está en `frontend/src/app/features/casos/registro/`.

## POST /api/casos/registro-completo

Ejemplo manual sintético, abreviado:

```json
{
  "caso": {
    "sucursalId": 7,
    "fechaTrasladoJuridico": null,
    "noAsistenciaFinanciera": "AF-123",
    "noProceso": "PROCESO-123"
  },
  "grupo": null,
  "demandados": [
    {
      "nombre": "Persona sintética",
      "capital": 100.00,
      "gastosAdministrativos": 20.00,
      "mora": 5.00,
      "costasProcesales": null,
      "edictos": 3.00,
      "referenciaOrigen": null
    }
  ]
}
```

El servidor resuelve la sucursal autorizada y asigna el correlativo en la misma
transacción. Angular consulta su previsión sin consumirlo; no debe enviar una
numeración elegida por el usuario. Fecha de traslado es opcional y conserva
`null` si está ausente. El número de proceso es independiente del expediente.
Los campos y marcas se validan según el DTO vigente; no se infieren marcas o
catálogos a partir de textos de cartera.

La asociación grupal se indica únicamente en el nivel superior:

- Sin `grupo` ni `grupoId`: exactamente un demandado.
- Con `grupo` nuevo: uno o varios demandados explícitos; código obligatorio,
  máximo 30, único global; nombre opcional, máximo 150, no blanco si se proporciona.
- Con `grupoId` existente: un demandado en este contrato; se valida el grupo
  autorizado. No puede enviarse simultáneamente con `grupo` nuevo.
- `caso.grupoId` no se admite para eludir esas operaciones. IDs y versiones de
  creación de casos, grupos y demandados los asigna el servidor.

Las bases financieras siguen [AT2](at2-calculo-financiero.md): BigDecimal,
diez enteros y dos decimales; validación antes de persistir. Cobranza de alta
ordinaria Q350. Costas omitidas/null se calculan al 10 % del saldo con mínimo
Q500 y HALF_UP a centavos; una costa explícita válida prevalece. El cliente
omite derivados y `montoDemanda`; el servidor confirma el importe nuevo.
El ejemplo genera saldo Q125, costas Q500 y monto/total Q978.
Las bases omitidas/null conservan el contrato previo de cero en un alta.
No se redistribuyen deudas ni se recalculan expedientes históricos al consultarlos.

Cada demandado puede incluir `procedenciaCartera`, opaca y solo de entrada.
[M4.3](m4.3-resultados.md) define su revalidación transaccional y
[M4.6](m4.6-resultados.md) la asignación única del backend y las diferencias
auditadas. Nombre e importes admiten corrección manual; la fuente financiera
conserva sus cuatro originales. La sucursal procede del caso autorizado, y
`referenciaOrigen` conserva el `cod_opera` canónico al utilizar procedencia.

Respuesta: HTTP 201, Location `/api/casos/{id}` y envoltorio
`{caso, grupo, demandados}` con los DTO completos, IDs y versiones finales.
`grupo` es null en un individual. El token de procedencia no se devuelve.
El registro, correlativo, grupos, demandados y sus eventos se confirman o
revierten juntos; no se confunde procedencia con idempotencia del alta.

## POST /api/casos/{casoId}/grupo

```json
{
  "versionCaso": 0,
  "grupo": { "codigo": "GR-124", "nombre": "Grupo nuevo" }
}
```

Crea y vincula un grupo nuevo a un caso sin grupo. No adopta, reemplaza ni
desvincula grupos existentes. Responde HTTP 201, Location `/api/grupos/{id}`,
caso actualizado, grupo creado y `demandados: []`. Utilizar la versión devuelta
para editar. Esta operación no crea demandados ni implica identificación grupal.

## Permisos, integridad y auditoría

- Admin tiene alcance global; Asistente y Asesor legal operan en su sucursal.
  Una sucursal del cliente no es una autoridad de autorización.
- Los dos editores solo crean grupos vinculados en estas operaciones atómicas.
  La creación independiente de grupos sigue reservada a Admin.
- Los lectores no registran ni vinculan. Toda vista previa es de solo lectura,
  incluso Admin simulado. [Matriz de permisos](permisos-por-rol.md).
- Se preservan bloqueos, FK, UNIQUE, versión y auditoría del actor autenticado.
  La vinculación a caso existente genera CREAR del grupo y VINCULAR_GRUPO del
  caso, sin MODIFICAR redundante.
- 400: validación/cardinalidad/desborde; 403: permiso; 404: recurso ajeno o
  inexistente según su contrato; 409: conflicto de versión, relación o bloqueo.
  Una procedencia sustituida/expirada obliga a consultar nuevamente.

La sucursal del grupo sigue deduciéndose del caso, sin columna nueva.
No se modifica la cardinalidad histórica ni se infiere reparto financiero.

## Formulario y resultado incierto

Cada demandado usa su propio formulario. Al dejar de crear un grupo, se confirma
el descarte de información grupal y demandados adicionales, conservando el primero.
El usuario revisa antes del envío y Angular verifica la respuesta definitiva.
Un fallo de red, 5xx o respuesta no verificable conserva el borrador y bloquea
el reenvío hasta verificar el resultado; habilitar la revisión no envía otro POST.
[AT3](at3-registro-correlativos-auditoria.md) documenta los límites de esa garantía.
