# AT2 · Cálculo financiero

## A03 · Costas del alta ordinaria

El alta individual y el registro completo reutilizan `CalculoFinanciero`.
La base de las costas es el saldo generado al sumar capital, gastos
administrativos y mora. Si el cliente omite las costas o envía `null`,
Spring Boot aplica el 10 % con mínimo de Q500 y redondeo HALF_UP a centavos.
Angular anticipa el mismo cálculo en centavos enteros. Un importe explícito
autorizado, incluido Q0, prevalece. La cobranza de un alta ordinaria sigue
siendo Q350 por persona. Por ejemplo, una base de Q5,000.05, con edictos en
Q0, genera Q500.01 de costas y Q5,850.06 de total.

## A04 · Totales de lectura

La ficha individual calcula `totalCobrar` con el saldo almacenado más
cobranza, costas y edictos. Si falta un componente, devuelve `null`.
El resumen y el reporte por expediente suman los totales individuales
cuando todos son conocidos. Un expediente sin demandados tiene una suma
vacía de Q0. Un expediente con algún total individual desconocido muestra
el total como desconocido. En Excel queda una celda en blanco.

`TotalFinancieroSql` comparte la expresión PostgreSQL para resumen y reportes
y conserva el mismo criterio de `CalculoFinanciero.total`. El agregado usa
una sola consulta y puede aprovechar el índice existente de demandados por expediente.
Los catálogos de reportes publican como columnas opcionales
`totalACobrar` para expedientes y `totalCobrar` para demandados. En el
consolidado de demandados también puede seleccionarse el total de su
expediente. Las hojas de grupos, actuaciones y documentos conservan
sus columnas sin importes financieros.
`montoDemanda` conserva su significado de importe registrado, que puede
diferir del total histórico. Los expedientes y demandados existentes se
leen con sus importes persistidos. H2B conserva su cálculo de importación.

## A20 · Angular

Registro, edición y el formulario genérico comparten el validador monetario.
La vista previa reutiliza su parser de centavos y solo convierte a número
para transportar campos editables ya validados. La edición de expedientes,
demandados y actuaciones comparte la comprobación de versión.
Angular omite `montoDemanda` de los cuerpos de alta y edición, y sigue
leyendo y mostrando el valor de la respuesta. Spring Boot mantiene
compatibilidad con clientes que aún envían ese campo de solo lectura.

Los cambios de producción están en `demandados`, `casos/repository`,
`reportes/service` y en los modelos, validadores y formularios Angular
afectados. Esta fase conserva el esquema y deja pendiente M4.

## Verificación del 1 de diciembre de 2026

- `mvnw.cmd -o verify` con las 11 clases dirigidas aprobó **266 pruebas**,
  sin fallos ni errores, con **una omitida** de rendimiento de exportación
  que requiere habilitación explícita. Integración sobre PostgreSQL 17.11
  desechable con Testcontainers.
- Angular aprobó **395 pruebas dirigidas** en 15 archivos. La compilación
  de producción terminó con avisos preexistentes de presupuesto SCSS en
  ficha de expediente, listado de usuarios y listado de actuaciones.
- El caso de contrato de alta usa la misma base de Q5,000.05 que la prueba
  de la vista previa. El escenario de PostgreSQL y Excel cubre un saldo
  histórico de Q777 con capital Q100, dos demandados en un expediente,
  una suma incompleta y una suma vacía.
- Se ejecutaron las comprobaciones históricas con datos sintéticos,
  sin habilitar flujos de Legacy ni H2B. La base habitual no se utilizó.

Los registros locales quedan en `backend/target/at2-backend-final.log`,
`backend/target/at2-angular.log` y `backend/target/at2-angular-build.log`.

## Contrato monetario y mantenimiento

`CalculoFinanciero` utiliza `BigDecimal`. Las bases judiciales admiten diez
enteros y dos decimales (`numeric(12,2)`); `base` rechaza valores fuera de rango,
negativos o que requieran redondeo. Se validan bases y resultados antes de
modificar la entidad. En un alta ordinaria, una base omitida conserva el contrato
existente de cero; en edición, una base omitida conserva su valor anterior si es
conocido y exige un valor explícito si el dato histórico es desconocido.

En edición se comparan las bases por valor, sin considerar diferencias de escala.
Si no cambian, se conservan los derivados persistidos, aunque correspondan a una
regla anterior. Consultar no recalcula importes ni versiones. Cambiar solo el
nombre o leer la procedencia no aplica reglas financieras nuevas retroactivamente.
Los fallos de validación no dejan escrituras parciales ni eventos de auditoría
independientes del registro.

La correspondencia actual de cartera se centraliza en
`CalculoFinanciero.asignarCartera`; su versión, las correcciones manuales y la
auditoría de diferencias se describen en [M4.6](m4.6-resultados.md). Los cuatro
componentes de la fuente permanecen separados, sin inferir integrantes grupales.

### Antecedente sustituido

La documentación inicial de cálculo describía costas como
`(saldoSistema + gastosCobranza) * 0.10`, trataba las bases omitidas de PUT como
cero, marcaba las costas como solo lectura y mantenía `montoDemanda` independiente
en ese contrato. Esas descripciones son históricas y quedaron sustituidas por
las reglas de alta y edición vigentes expuestas aquí. Se conserva este antecedente
para no perder la decisión anterior; no debe utilizarse como contrato actual.
