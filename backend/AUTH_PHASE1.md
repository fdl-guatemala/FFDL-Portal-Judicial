# Autenticacion: fase 1

En las variables de ejecucion de IntelliJ, configura `POSTGRES_PASSWORD` y `JWT_SECRET`.
`JWT_SECRET` debe ser Base64 de al menos 32 bytes aleatorios; generacion local en PowerShell:
`[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))`
Conserva ese valor fuera del repositorio. `JWT_TTL` es opcional: `PT1H` por defecto, maximo `PT24H`.

Para crear el administrador inicial, configura explicitamente estas variables y reinicia:
`BOOTSTRAP_ADMIN_ENABLED=true`, `BOOTSTRAP_ADMIN_NOMBRE`, `BOOTSTRAP_ADMIN_CORREO`, `BOOTSTRAP_ADMIN_PASSWORD`.
El password debe tener entre 1 y 72 bytes UTF-8. No hay credenciales predeterminadas.
El correo debe estar libre: el bootstrap no modifica usuarios anteriores ni los convierte a BCrypt.
Al repetir con el mismo Admin activo con BCrypt no crea duplicados ni cambia su password.
Tras crearlo, deshabilita `BOOTSTRAP_ADMIN_ENABLED` y retira las credenciales del bootstrap del entorno.
No se ejecuto el bootstrap contra tus datos durante las pruebas.

Postman: `POST http://localhost:8080/api/auth/login`, Content-Type `application/json`:
`{"correo":"{{adminCorreo}}","contrasena":"{{adminPassword}}"}`.
Usa `accessToken` de la respuesta como Bearer Token en `GET http://localhost:8080/api/auth/me`.
El CRUD de usuarios ahora recibe `contrasena` en texto plano por HTTPS y guarda BCrypt; no recibe hashes.
Los usuarios anteriores con formatos distintos requieren cambio explicito de password por un Admin.

Archivos modificados (rutas relativas a backend):
- `pom.xml`, `src/main/resources/application.properties`, `src/main/java/com/ffdl/webjudicial/config/SecurityConfig.java`.
- Modulo `usuarios`: `dto/UsuarioDto.java`, `entity/Usuario.java`, `repository/UsuarioRepository.java`, `service/UsuarioService.java`.
- Modulo `roles`: `repository/RolRepository.java`.
- `src/test/java/com/ffdl/webjudicial/WebjudicialApplicationTests.java`.

Archivos creados en `src/main/java/com/ffdl/webjudicial/auth`:
- `config/AdminBootstrap.java`, `config/JwtConfig.java`.
- `controller/AuthController.java`, `controller/AuthExceptionHandler.java`.
- `dto/LoginRequest.java`, `dto/LoginResponse.java`, `dto/UsuarioAutenticadoDto.java`.
- `security/SecurityErrors.java`, `security/UsuarioJwtConverter.java`.
- `service/AuthService.java`, `service/Contrasenas.java`, `service/UsuarioSecurityService.java`.
Pruebas nuevas: `src/test/java/com/ffdl/webjudicial/auth/{AuthSecurityTests,AdminBootstrapTests}.java`.
Este archivo tambien es nuevo. No se modificaron tablas ni Angular.
