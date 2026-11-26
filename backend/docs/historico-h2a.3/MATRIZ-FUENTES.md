# Matriz de identidad y saldos individuales — H2A.3

Revisión del 18 de noviembre de 2026. Solo se inspeccionó la estructura del volcado
MySQL local; no se ejecutó SQL del archivo, no se mostraron filas de clientes y no
se copió el volcado al repositorio. No se abrió una conexión remota MySQL.

## Evidencia disponible

En el repositorio y Compose solo se encontró PostgreSQL. No se detectaron servicios
MySQL/MariaDB, puertos locales 3306/3307/33060 o variables de configuración MySQL
en el .env del proyecto (solo se inspeccionaron nombres, no se publicaron secretos).
Esto no demuestra que no exista un servidor remoto: no se dispone de su esquema
completo ni de una conexión verificada para consultarlo.

En Descargas hay un volcado de 7283 bytes identificado como MySQL/InnoDB, con una
única tabla declarada: `cli_tbl_clientes`. SHA-256:
`5380D96992A2069E929AACA2A124A4BB98DDE58EDA0A26808C890F25E1BDA753`.
Su pertenencia y vigencia respecto de la base intermedia deben confirmarse: se
trata como evidencia estructural candidata, no como un catálogo ya autorizado.
El archivo periódico encontrado corresponde a EnEjecucion-Ejemplo; no se toma un
ejemplo como fuente autorizada de saldos reales ni se modifica su importador.

Campos estructurales relevantes comprobados en el volcado:

| Campo MySQL | Tipo / restricción | Alcance comprobado |
|---|---|---|
| codigo_cliente | decimal(10,0), PK, NOT NULL | Identidad del cliente en esa tabla. Leer como entero/texto exacto, sin double. |
| codigo_cliente_migracion | varchar(12), NOT NULL | Candidato de correspondencia legacy; no tiene UNIQUE declarado. No se verificaron vacíos/duplicados de los datos. |
| codcli_alternativo | varchar(10), nullable | Otro candidato; preservar ceros y namespace, sin asumir equivalencia. |
| codigo_tipo_documento + valor_documento_identificacion | decimal(2,0) + varchar(20) | Datos personales de posible corroboración bajo acceso autorizado; no se extrajeron valores. |
| nombre_completo | varchar(100), NOT NULL | Etiqueta de persona; no prueba suficiente de identidad. |
| ultima_operacion | decimal(12,0), NOT NULL | Campo de última operación, no una relación completa cliente-crédito. |
| ultimo_credito_migrado | varchar(20), nullable | Último crédito; no demuestra todos los créditos o participantes históricos. |
| codigo_usuario / usuario_actualizacion | decimal(3,0) | Operadores del registro de cliente, no autores verificados de actuaciones judiciales. |
| oficina_actualizacion | decimal(3,0) | No demuestra la sucursal de origen del crédito o del expediente. |

No hay tablas de préstamos, membresía de créditos grupales, puentes crédito-cliente
ni saldos individuales en esta copia. No se declaró una FK que relacione un crédito
del resumen judicial con `codigo_cliente`. Por eso **esta copia puede aportar
candidatos de identidad de clientes, pero no basta para asignarlos a casos ni
obtener sus saldos individuales**. No se afirma que la base MySQL completa carezca
de esas tablas: su disponibilidad sigue pendiente de verificar.

## Matriz de obtención de datos

| Dato necesario | Excel histórico | MySQL / otra fuente | Validación o revisión pendiente |
|---|---|---|---|
| Caso, sucursal, correlativo | 41 filas; sucursal/correlativo conciliados por H1.2 | Catálogo PostgreSQL de referencia | Revalidar inventario antes de una futura escritura; no usar correlativos generados para asociar personas. |
| Número de expediente | 40 literales interpretables y 1 fórmula pendiente | Expediente/documentación judicial autorizada | No sustituirlo por número de proceso. |
| Número de proceso en resumen | Ausente en las 41 filas | Algunas fichas contienen proceso; requiere vínculo y significado verificado | No equivaler proceso y expediente por coincidencia textual. |
| Identificador de crédito candidato | 41 No. Asistencia Financiera sintácticamente válidos y distintos en el resumen | Tabla completa de créditos pendiente; EnEjecucion ofrece el campo cod_opera como contrato de su propio exportador | Confirmar namespaces y que se trate del mismo identificador; no dar por probado No. Asistencia = cod_opera. |
| Identificador individual de demandado | No disponible como clave inequívoca en el resumen | codigo_cliente PK; codigo_cliente_migracion/codcli_alternativo como candidatos de cruce | Falta relación verificable crédito-cliente; no asociar solo por nombre o última operación. |
| Nombres de demandados | 40 celdas literales, 1 fórmula no evaluada | nombre_completo de clientes puede corroborar una identidad ya resuelta | No separar automáticamente nombres en múltiples personas ni usar nombres como clave. |
| Participantes de un crédito grupal | Texto del resumen no define membresía completa | Se requiere tabla/relación de participantes por crédito | No asumir que un último crédito identifica a todos los integrantes. |
| Código de grupo de crédito | No hay código verificado para crear Grupo | Requiere catálogo/grupo-crédito original | No confundir grupos de personas o campos de grupo étnico con crédito grupal. |
| Capital individual | Importe por fila de resumen; 3 residuos de representación aceptados | Saldos por crédito y cliente, con fecha de corte | La interpretación numérica no demuestra propiedad individual; no dividir entre nombres. |
| Gastos administrativos individuales | Importe por fila; 4 residuos aceptados | Detalle individual autorizado, ausente en el volcado | No distribuir proporcionalmente sin regla/evidencia aprobada. |
| Mora individual | Mora por fila normalizada H2A.2 | Detalle de deuda individual al mismo corte | No asumir igualdad entre participantes. |
| Cobranza, costas, edictos individuales | Valores/cachés o ausencias por fila | Detalle original o revisión documental | No convertir ausencias en cero; las fórmulas no acreditan al titular individual. |
| Saldo y monto reclamado individual | Resumen y totales del caso, sin atribución individual verificable | Fuente de deuda/documentación judicial autorizada | Resolver compatibilidad con servicios que recalculan importes; conservar los cuatro totales pendientes. |
| Fecha y descripción de actuación | Se conservan originales en memoria; 250 filas válidas asociadas | No requiere datos financieros por persona | Alcance caso completo, demandadoId=null; las fechas inválidas siguen pendientes. |
| Autor histórico de actuación | No identificado de forma verificable | Archivo/documentación de autoría o correspondencia autorizada | No usar nombre del archivo, creator de Office, cliente.codigo_usuario o importador como sustituto. |
| Responsable de importar | No debe salir del Excel | Contexto autenticado futuro del servidor | La herramienta offline declara que el usuario real sigue sin resolver. |
| Origen e idempotencia | Snapshot + namespace + hoja/fila + sourceId | Ledger futuro revisado | No fusionar registros de distinta procedencia solo por fecha/descripcion. |

## Procedimiento de contraste futuro, todavía no implementado

1. Obtener esquema/snapshot completo y autorizado de solo lectura de créditos,
   participantes y saldos; documentar servidor, namespace, fecha de corte y alcance.
2. Inspeccionar PK, FK y cardinalidades reales antes de proponer una consulta.
   No inventar nombres de tablas o columnas de saldos que no aparecen en el volcado.
3. Probar la equivalencia del identificador de crédito del Excel con la clave
   de crédito de esa fuente. No usar codcre_mig vacío como fallback automático.
4. Resolver cada participante con una clave individual estable y única; validar
   alternativas legacy, duplicados, sucursal y contradicciones. Un resultado
   ambiguo no se resuelve con LIMIT 1, nombres parecidos o reparto de saldos.
5. Extraer saldos por esa clave individual y crédito al mismo corte, con precisión
   decimal y origen. Una suma coincidente del grupo no demuestra que la asignación
   entre sus integrantes sea correcta.
6. Generar un nuevo DRY-RUN con correspondencias verificadas; mantener cualquier
   déficit de cobertura o identidad como revisión. No habilitar importaciones por
   haber encontrado un código en una columna de última operación.

La entidad Demandado actual ofrece origen_datos/referencia_origen para procedencia,
pero eso no equivale a una relación de identidad ya validada ni a una restricción
de idempotencia suficiente. La propuesta futura de ledger puede complementarla;
no se creó ni aplicó aquí una migración. No se configuró un conector MySQL nuevo.
