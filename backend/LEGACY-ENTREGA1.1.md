# Legacy — Entrega 1.1

Esta revisión actualiza el contrato provisional de `LEGACY-ENTREGA1.md` con los
formatos confirmados. El informe `LEGACY-COMPATIBILIDAD-EJEMPLO.md` conserva el
resultado histórico anterior a estas correcciones.

## Cambios

- `cod_opera` sigue obligatorio. Texto: se conservan los ceros iniciales y se
  eliminan espacios exteriores. Número Excel: se usa el decimal original OOXML,
  conversión entera exacta y salida String, sin paso por double ni cast a long.
  Se rechazan fracciones, negativos, más de 15 dígitos y formatos visuales distintos
  de `General` o `0` que pudieran ocultar ceros iniciales/formateos ambiguos.
  No se puede recuperar precisión que el exportador haya perdido antes de guardar.
  Los duplicados se comprueban solo por `cod_opera`, sin distinguir caja; un número
  123 y el texto "123" coinciden, mientras el texto "00123" conserva su identidad.
- `codcre_mig` es opcional: tanto encabezado ausente como celda vacía se aceptan.
  Nunca reemplaza `cod_opera` ni se usa como clave de deduplicación. Si tiene un
  valor, siguen las restricciones de tipos de la Entrega 1 (texto, sin fórmulas).
  Los otros 19 encabezados mantienen su obligatoriedad para evitar ampliar el alcance.
- Se conservan fechas Excel nativas e ISO. Se agrega texto estricto mes/día/año,
  con año de cuatro dígitos y mes/día de uno o dos. No se invierte día y mes por
  heurística. El día ficticio 60 del calendario 1900 y fracciones horarias siguen
  rechazados. Ausencia: blanco, `- -`, `/ /`, `00/00/0000`, quitando espacios
  internos (incluido NBSP) solo al reconocer esos marcadores. Otros textos
  inválidos permanecen como errores. Una ausencia genera `DATE_MISSING`.
- Importes: `BigDecimal` a partir del valor OOXML original para celdas numéricas;
  texto con punto o coma decimal, sin redondeos. Una única coma representa siempre
  decimales, nunca miles. Se rechazan formatos mixtos `1,234.50`, `1.234,50` y
  separadores repetidos, porque no se confirmó una convención de agrupación.
  Un valor ausente sigue produciendo advertencia, nunca cero. Se conserva la
  escala del texto/decimal almacenado; no se pueden recuperar dígitos perdidos en Excel.
- Comprobación financiera opcional mediante
  `legacy.import.check-financial-totals=false` por defecto. Para activarla, usar
  `--legacy.import.check-financial-totals=true` al iniciar el módulo.
  Compara exactamente `total_mora` con `cap_mora + int_mora + mor_actual`, sin
  tolerancia ni redondeo y **sin añadir cap_vencid**. Solo compara cuando los cuatro
  valores están presentes y son válidos. Diferencias: `FINANCIAL_TOTAL_DIFFERENCE`,
  gravedad WARNING; no altera importes ni invalida por sí sola la fila.
- V/F conservan sus categorías. Otros valores generan `EXECUTION_FLAG_INVALID`:
  fila inválida que requiere revisión, sin clasificarla como V o F. No se cambia
  la estructura pública de `LegacyReport` ni sus categorías excluyentes.

## Seguridad y compatibilidad

Sin nuevas dependencias, endpoints, tablas ni operaciones SQL. El módulo sigue
desactivado por defecto y rechaza activación con `dry-run=false`. Se conserva
el sondeo, estabilidad, SHA-256, originales y reportes sin datos personales.
Los constructores existentes del lector y del validador siguen disponibles.
La comprobación financiera también puede activarse con `new LegacyValidator(true)`
para pruebas o adaptadores internos; el constructor sin argumentos la desactiva.

Archivos ajustados: `LegacyExcelReader.java`, `LegacyValidator.java`,
`LegacyImportConfig.java`, `application.properties`, `LegacyImportTests.java` y
este documento; se agrega un aviso en la documentación original.

## Validación

Pruebas sintéticas en `LegacyImportTests`, incluidas las regresiones de Entrega 1:
cuatro V y un F, codcre_mig vacío/sin encabezado, cod_opera obligatorio sin sustituto,
fechas Excel, ISO y M/d/yyyy, marcadores/fechas imposibles, coma decimal,
precisión del decimal OOXML original, importes ausentes frente a cero, diferencias
financieras opcionales, omisión de cap_vencid, totales con datos faltantes/erróneos,
códigos numéricos exactos y ambiguos, y duplicados entre número y texto.

Comando de verificación: Maven 3.10.0 local con `-Dtest=LegacyImportTests verify`,
JDK 25. Solo pruebas legacy, sin arrancar PostgreSQL ni ejecutar migraciones.
Resultado ejecutado el 17 de noviembre de 2026: **21 pruebas, 0 fallos, 0 errores,
0 omitidas**, `BUILD SUCCESS`, compilación y empaquetado JAR correctos.
Maven mostró advertencias HTTP 401 al consultar metadatos de repositorios
Flyway/Redgate; no impidieron completar la verificación.
No se ejecuta la suite global porque inicializa scripts/migraciones SQL aislados.
Los cuatro V y un F corresponden al fixture sintético solicitado; no se afirma
que sean los conteos del archivo real (la muestra anterior tenía 59 V y 1.468 F).

## Reversión y pendientes

Para desactivar, conservar `legacy.import.enabled=false` y reiniciar; ninguna
recuperación de datos es necesaria. Para revertir solo 1.1, retirar los ajustes
indicados revisando diferencias, sin descartar la Entrega 1 ni otros cambios locales.

Pendientes: confirmar escalas y formatos de miles si se necesitan, validar una
exportación que preserve códigos e importes reales anonimizados y revisar las
advertencias de totales con negocio. No se implementó Entrega 2.
