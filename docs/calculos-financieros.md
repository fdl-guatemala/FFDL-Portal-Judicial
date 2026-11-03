# Cálculos financieros por demandado

Los importes se calculan exclusivamente en el backend, individualmente:

- `saldoSistema = capital + gastosAdministrativos + mora`.
- `costasProcesales = (saldoSistema + gastosCobranza) * 0.10`.
- `totalCobrar = saldoSistema + gastosCobranza + costasProcesales + edictos`.

Se utiliza `BigDecimal`. Las bases admiten como máximo dos decimales y diez
dígitos enteros (`numeric(12,2)`); las bases omitidas/null conservan el contrato
anterior de cero en el DTO completo. No es una actualización parcial.
Por ejemplo, si un PUT omite `capital` (o lo envía null) cuando estaba en
`100.00`, se guarda `0.00` y se recalculan los derivados. Para cambiar solo
campos no financieros, el cliente debe reenviar las bases actuales.
Las costas se redondean con `HALF_UP` a dos decimales **antes** de sumarlas
al total. Por ejemplo, `10.05 * 0.10 = 1.005` produce costas `1.01`.
Se validan entradas y resultados nuevos antes de modificar la entidad;
los desbordamientos se rechazan con HTTP 400 sin escrituras parciales.

`saldoSistema`, `costasProcesales` y `totalCobrar` son de solo lectura en JSON:
sus valores enviados por el cliente se ignoran. La capa de servicio tampoco
utiliza los derivados recibidos. `montoDemanda` permanece independiente.

En creación se calculan los derivados. En modificación se comparan las cinco
bases con las persistidas, sin considerar diferencias de escala decimal.
Si cambia alguna base, se recalculan saldo y costas. En caso contrario se
conservan los derivados almacenados, incluso si no coinciden con las fórmulas
actuales. Cambiar nombre, montoDemanda o procedencia no provoca recálculo.
No se usa `origenDatos` para decidir si se recalcula.

Las respuestas de creación, modificación, detalle y listado incluyen
`totalCobrar`, sin columna nueva. Se suma usando saldo y costas almacenados,
cobranza y edictos; consultar nunca modifica importes ni versiones. Si el saldo
histórico es null, el total es null (desconocido), no cero. La lectura no impone
límites nuevos a los totales históricos ni recalcula sus componentes.

No se ejecutan migraciones, sincronizaciones ni recálculos masivos. Se mantienen
las autorizaciones, relaciones, auditoría y controles de versión existentes.
