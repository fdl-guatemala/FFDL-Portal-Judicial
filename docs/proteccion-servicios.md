# Protección de auditoría y servicios (Fase 2B.1)

Los contratos y permisos HTTP existentes se conservan. La lectura de auditoría
continúa reservada a Admin; el rol Auditoria no recibe acceso a esos eventos.
POST, PUT y DELETE de auditoría permanecen denegados por SecurityConfig.

AccesoExpedientes centraliza también la comprobación administrativa. Se consulta
el usuario autenticado y su rol actual persistido, no una autoridad antigua ni
datos de usuario enviados en una solicitud. UsuarioService exige Admin antes de
listar, obtener, crear, actualizar o eliminar usuarios.

AuditoriaService exige Admin para listar y obtener eventos. Actualizar y eliminar
siempre producen AccessDeniedException, incluido Admin, sin buscar ni alterar el
evento. Sus firmas se conservan; los controladores y respuestas HTTP no cambian.

La creación interna de eventos conserva la firma crear(AuditoriaDto). Exige una
transacción activa (Propagation.MANDATORY) y un actor con permiso de escritura
según AccesoExpedientes. El usuarioId recibido debe coincidir con el autenticado;
si no coincide, se rechaza la operación. El usuario persistido en el evento se
obtiene del alcance autenticado. Los servicios de negocio siguen siendo
responsables de autorizar la operación y la entidad/sucursal afectada.
Los fallos de auditoría revierten la transacción de negocio; no se abre una
transacción independiente para conservar eventos de operaciones fallidas.

AdminBootstrap y DevSeed usan UsuarioRepository directamente, con sus propias
condiciones de habilitación y validaciones. No necesitan un usuario autenticado
ni se añade una excepción que permita eludir UsuarioService. Se conservan sus
pruebas y su ejecución desactivada en los contextos de integración habituales.

Esta protección corresponde a los servicios: no establece inmutabilidad frente
a SQL externo o escrituras directas mediante repositorios/EntityManager.
No cambia esquema, permisos de base de datos, eventos auditados ni reglas
judiciales o financieras. No registra contraseñas ni hashes en auditoría.
