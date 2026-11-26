# Incidencias individuales de la suite backend

Las 25 incidencias conservan resultado y primer mensaje identicos en el original, la copia anterior a H2A.1 y la suite actual. No se modificaron estas pruebas ni los contratos de documentos/grupos.

| ID | Clase / prueba (incluye indice parametrizado) | Antes de H2A.1 | Actual | Causa |
|---|---|---|---|---|
| E01 | AutorizacionSucursalTests.adminAccedeGlobalmenteYCreaGruposIndependientes | error | error | DOCUMENT_CATEGORY_NULL |
| E02 | AutorizacionSucursalTests.aislamientoEsSimetricoParaCasosYDemandadosDeCadaRol(String)[1] | error | error | DOCUMENT_CATEGORY_NULL |
| E03 | AutorizacionSucursalTests.aislamientoEsSimetricoParaCasosYDemandadosDeCadaRol(String)[2] | error | error | DOCUMENT_CATEGORY_NULL |
| E04 | AutorizacionSucursalTests.aislamientoEsSimetricoParaCasosYDemandadosDeCadaRol(String)[3] | error | error | DOCUMENT_CATEGORY_NULL |
| E05 | AutorizacionSucursalTests.aislamientoEsSimetricoParaCasosYDemandadosDeCadaRol(String)[4] | error | error | DOCUMENT_CATEGORY_NULL |
| E06 | AutorizacionSucursalTests.aislamientoEsSimetricoParaCasosYDemandadosDeCadaRol(String)[5] | error | error | DOCUMENT_CATEGORY_NULL |
| E07 | AutorizacionSucursalTests.aislamientoEsSimetricoParaCasosYDemandadosDeCadaRol(String)[6] | error | error | DOCUMENT_CATEGORY_NULL |
| E08 | AutorizacionSucursalTests.aislamientoEsSimetricoParaCasosYDemandadosDeCadaRol(String)[7] | error | error | DOCUMENT_CATEGORY_NULL |
| E09 | AutorizacionSucursalTests.editoresSoloListanConsultanYModificanSuSucursal(String)[1] | error | error | DOCUMENT_CATEGORY_NULL |
| E10 | AutorizacionSucursalTests.editoresSoloListanConsultanYModificanSuSucursal(String)[2] | error | error | DOCUMENT_CATEGORY_NULL |
| E11 | AutorizacionSucursalTests.lectoresGlobalesVenAmbasSucursalesSinEscribirNiVerHuerfanos(String)[1] | error | error | DOCUMENT_CATEGORY_NULL |
| E12 | AutorizacionSucursalTests.lectoresGlobalesVenAmbasSucursalesSinEscribirNiVerHuerfanos(String)[2] | error | error | DOCUMENT_CATEGORY_NULL |
| E13 | AutorizacionSucursalTests.lectoresGlobalesVenAmbasSucursalesSinEscribirNiVerHuerfanos(String)[3] | error | error | DOCUMENT_CATEGORY_NULL |
| E14 | AutorizacionSucursalTests.noTrasladaDemandadoConReferenciasNiMuestraRelacionesAnterioresInconsistentes | error | error | DOCUMENT_CATEGORY_NULL |
| E15 | AutorizacionSucursalTests.trasladoAdminConservaRelacionesYAjustaAccesoConAuditoria | error | error | DOCUMENT_CATEGORY_NULL |
| E16 | MigracionVersionesModulosTests.migracion002ConservaHistoricosORetrocedeCompletaSiFalla(boolean)[1] | error | error | DOCUMENT_CATEGORY_REQUIRED |
| E17 | MigracionVersionesModulosTests.migracion002ConservaHistoricosORetrocedeCompletaSiFalla(boolean)[2] | error | error | DOCUMENT_CATEGORY_REQUIRED |
| F01 | AutorizacionSucursalTests.creacionUsaSucursalYAutorAutenticados(String)[1] | failure | failure | DOCUMENT_HTTP_CONTRACT_EXPECTATION |
| F02 | AutorizacionSucursalTests.creacionUsaSucursalYAutorAutenticados(String)[2] | failure | failure | DOCUMENT_HTTP_CONTRACT_EXPECTATION |
| F03 | AutorizacionSucursalTests.demandadoDebePertenecerAlCasoInclusoDentroDeLaMismaSucursal | failure | failure | DOCUMENT_HTTP_CONTRACT_EXPECTATION |
| F04 | AutorizacionSucursalTests.filtrosYReasignacionesNoPermitenAccesoEntreSucursales | failure | failure | DOCUMENT_HTTP_CONTRACT_EXPECTATION |
| F05 | AutorizacionSucursalTests.grupoAjenoOHuerfanoNoSePuedeVincularNiModificar | failure | failure | GROUP_STATUS_EXPECTATION |
| F06 | AutorizacionSucursalTests.registroRechazaEntradasInconsistentesSinCrearFilas(String)[8] | failure | failure | GROUP_NAME_VALIDATION |
| F07 | VersionesModulosTests.contratoHttpVersionYRespuestas(String)[2] | failure | failure | DOCUMENT_HTTP_CONTRACT_EXPECTATION |
| F08 | VersionesModulosTests.postNoExigeNiCopiaVersionDelCliente(String)[2] | failure | failure | DOCUMENT_HTTP_CONTRACT_EXPECTATION |

Causas: DOCUMENT_CATEGORY_NULL (15 errores); DOCUMENT_CATEGORY_REQUIRED (2 errores); DOCUMENT_HTTP_CONTRACT_EXPECTATION (6 fallos); GROUP_STATUS_EXPECTATION (1 fallo); GROUP_NAME_VALIDATION (1 fallo).

Detalle con mensajes originales, de contraste y actuales: incidencias-suite.csv. Resultado: 0 de las 25 incidencias fueron introducidas por H2A.1; no se aplican correcciones fuera del alcance autorizado.

