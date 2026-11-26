# Contrato verificado y propuestas H2A.4

Inspección de entidades, DTO, servicios y metadatos PostgreSQL mediante consultas
READ ONLY. Base local webjudicial, 127.0.0.1:5433, contenedor webjudicial-dev-db-1,
PostgreSQL 17.11. No se modificaron datos, esquema ni secuencias.

## Identidad y relaciones

| Elemento | Contrato existente | Dato externo realmente necesario |
|---|---|---|
| casos.id | GENERATED ALWAYS AS IDENTITY; JPA IDENTITY | Ningún número externo para la PK. Conservar clave de origen del expediente. |
| casos.sucursal_id + correlativo | Identidad lógica única por sucursal | Sucursal verificada y correlativo conservado/propuesto por H1.2; revalidación transaccional futura. |
| casos.no_asistencia_financiera | varchar(50), nullable; DTO solo Size | Opcional. NULL cuando falta, sin reemplazarlo por correlativo. |
| grupos.id | IDENTITY | Ninguna PK externa. Crear grupo solo si su existencia y composición están confirmadas. |
| grupos.codigo | varchar(30), NOT NULL, UNIQUE; DTO NotBlank | Código de grupo verificable si se necesita crear un grupo. No equivale al código histórico opcional del caso. |
| casos.grupo_id | FK nullable y UNIQUE | ID de grupo retornado por PostgreSQL en una futura transacción. No asociar por nombre. |
| demandados.id | IDENTITY | Ningún identificador personal externo obligatorio como PK. |
| demandados.caso_id | FK NOT NULL | ID real del caso; el grupo se obtiene del caso. No existe demandados.grupo_id. |
| integrantes | No hay tabla separada | Son demandados del caso asociado al grupo; no se simulan IDs o registros adicionales. |
| demandados.nombre | NOT NULL, máximo 150 | Persona integrante confirmada; un texto de varias personas no confirma su cardinalidad. |
| actuaciones | caso_id obligatorio, demandado_id nullable | Caso de origen verificado. Históricas con alcance CASE y demandadoId NULL. |

No se necesita relajar el esquema por ausencia del código histórico del crédito.
Si falta un código de grupo, mantener pendiente solo la creación de ese grupo;
no inventarlo ni crear un grupo para cada expediente por defecto. Un caso puede
no tener grupo cuando el carácter individual esté confirmado.

La creación futura obtendría primero las PK de PostgreSQL y usaría esos valores
en las FK dentro del mismo lote transaccional. Esta entrega solo prepara
referencias; 41 posibles casos, cero IDs numéricos reservados, cantidad de grupos
y demandados aún desconocida. No se invoca nextval para simularlos.

## Idempotencia

Se conservan namespace, hoja/fila y sourceId originales y sus claves de origen;
no se deduplican por nombre, código de crédito opcional o correlativo generado.
Los receipts existentes de H2A distinguen mismo origen/contenido de origen
alterado. Para personas se necesitará una correspondencia de integrante
confirmada y estable; no se crea una por cada nombre arbitrariamente separado.

Antes de escrituras, el ledger propuesto en H2A debe tener unicidad de origen,
vínculo al ID generado, huella, lote y auditoría, y confirmarse en la misma
transacción que las entidades. Revalidar cambios de origen y no reutilizar
receipts aprobados con reglas previas. El ledger no está desplegado; dos dry-runs
iguales no prueban aún una inserción idempotente concurrente en PostgreSQL.

## Cálculo financiero vigente

Fuente: demandados/service/CalculoFinanciero.java y DemandadoService.java.

```
saldo_sistema = capital + gastos_administrativos + mora
total_cobrar = saldo_sistema + gastos_cobranza + costas_procesales + edictos
```

El saldo requiere tres bases individuales; calcular y validar el resultado
completo para un demandado exige además las otras tres. El adaptador histórico
exige las seis explícitas para evitar que la API habitual introduzca cero para
ausencias o costas iniciales 500. No interpreta el 10% del Excel como regla del
Portal. Admite cero documentado; mantiene ausencias, negativos, exceso de escala
o rango como pendientes. No corrige ni redondea esas bases automáticamente.

| Fuente | Disponible | Falta para una persona |
|---|---|---|
| Resumen histórico | Capital, administrativos, mora y cobranza por fila/caso | Pertenencia y atribución individual verificables; no repartir ni adjudicar todo a uno. |
| Edictos | Vacío en las 41 filas | Importe individual explícito o confirmación documental de cero. |
| Costas | Fórmula en las 41 filas | Importe individual verificado y regla compatible; caché de fórmula no es prueba suficiente. |
| Saldo/total del resumen | Fórmulas/valores de control | No reemplazan bases individuales ni resuelven cuatro diferencias de totales. |
| Fuente intermedia | Solo evidencia estructural parcial examinada en H2A.3 | Puente completo crédito/persona y bases financieras por integrante, o revisión documental autorizada. |

No es imprescindible un código externo personal para generar una PK; sí hace
falta confirmar la persona y su vínculo mediante una fuente revisable. La copia
MySQL parcial anterior no acredita composición ni saldos. H2A.4 no abre nuevas
conexiones MySQL ni modifica el importador periódico cod_opera obligatorio.

Para cada fila del resumen, factibilidad-individual.csv enumera bases candidatas
del caso, sus problemas y las seis bases pendientes de atribución individual.
No informa cero como saldo desconocido. Reunir la información por persona
permitirá ejecutar el adaptador sin cambiar fórmulas habituales.

## Fecha de actualización histórica

| Capa actual | Hallazgo |
|---|---|
| Entidad Caso | actualizadoEn tiene UpdateTimestamp y Column(nullable=false). No hay campo histórico independiente. |
| CasoDto | actualizadoEn es READ_ONLY; no hay fecha histórica de entrada. |
| PostgreSQL | casos.actualizado_en es timestamp NOT NULL DEFAULT now(). Es auditoría técnica. |
| DRY-RUN H2A.4 | Campo de procedencia independiente: conserva literal válido, NULL para ausencia y revisión para fórmula/fecha inválida. |

No cambiar actualizado_en a NULL: destruiría la distinción entre auditoría y
procedencia. Propuesta para revisión, **no implementada**:

1. Preferir fecha histórica nullable dentro de la procedencia del futuro lote,
   con valor original, estado, fuente y fecha interpretada. No tiene efecto en
   actualizado_en ni se usa como reloj de importación.
2. Si la aplicación necesita consultarla directamente, añadir
   casos.fecha_actualizacion_historica DATE NULL sin DEFAULT, entidad LocalDate
   nullable y DTO sin NotNull. No rellenar registros existentes ni copiar fechas
   de actuaciones, presentación o importación. Requiere aprobación de esquema
   y contrato antes de implementarlo.
3. La eventual migración debe preservar auditoría, índices y registros, comprobar
   NULL y literal válida en creación/edición, rechazar fechas inválidas, probar
   compatibilidad de datos existentes y valores no sustituidos. La reversión
   necesitaría preservar previamente la procedencia incorporada; no eliminarla
   sin respaldo y revisión de dependencias.

En el original hay cinco fechas literales válidas y 36 fórmulas, no 36 ausencias.
Estas últimas siguen pendientes sin evaluar. La regla opcional no convierte
una fórmula sin verificar en una fecha aceptada ni elimina sus incidencias.
