# Seed local

Usar exclusivamente contra PostgreSQL de desarrollo. No se ejecuta por defecto:
requiere el perfil `dev`, la bandera y una contraseña explícita (1–72 bytes UTF-8).
Rechaza cualquier combinación de perfiles; sin `dev` no se registra el componente.
Producción debe arrancar sin `dev` y sin `DEV_SEED_ENABLED`.

Configurar en el entorno de ejecución de IntelliJ, junto con las variables
PostgreSQL y JWT existentes:

```text
SPRING_PROFILES_ACTIVE=dev
DEV_SEED_ENABLED=true
DEV_SEED_PASSWORD=<contraseña local elegida>
```

También se puede iniciar desde `backend` con `./mvnw spring-boot:run` después
de configurar esas variables. No guardar la contraseña en el repositorio.

Se leen los roles y las dos sucursales de menor ID de PostgreSQL, sin crear ni
modificar catálogos. Deben existir roles y al menos dos sucursales; de lo contrario
el arranque falla sin insertar datos del seed. Con los siete roles actuales crea:

| Rol | Cuentas | Alcance existente |
| --- | --- | --- |
| Admin | 1 | Global, administración |
| Gerencia general | 1 | Global, lectura |
| Auditoria | 1 | Global, lectura |
| Asistente | 2 | Una por sucursal, lectura y escritura |
| Asesor legal | 2 | Una por sucursal, lectura y escritura |
| Gerente de sucursal | 2 | Una por sucursal, lectura y escritura |
| Jefe de operaciones | 2 | Una por sucursal, lectura y escritura |

Correos: `dev.rol<ID_ROL>.global@example.test` y
`dev.rol<ID_ROL>.sucursal<ID_SUCURSAL>@example.test`.
Se usa el PasswordEncoder BCrypt inyectado. Un correo existente se omite siempre,
conservando contraseña, rol, sucursal, estado y nombre. Cambiar la variable de
contraseña no cambia cuentas ya creadas. Cualquier rol adicional recibe dos
cuentas de sucursal; sus permisos siguen dependiendo de la seguridad existente.

Cada sucursal recibe un caso con expediente `DEV-SEED-SUCURSAL-<ID>` y un
demandado marcado `DEV-SEED`. Se elige el primer correlativo positivo libre.
Si ya existe ese expediente en la sucursal, se omite el caso completo, sin alterar
sus demandados. Todas las inserciones se realizan en una sola transacción.
No ejecutar arranques concurrentes del seed: las restricciones únicas existentes
rechazarán colisiones y harán rollback. Desactivar la bandera tras usarlo no
elimina los datos ficticios.

Pruebas unitarias (sin PostgreSQL):

```powershell
.\mvnw.cmd '-Dtest=DevSeedTests,AdminBootstrapTests' test
```

Pruebas de permisos contra PostgreSQL de pruebas, con las variables de conexión
configuradas y el seed desactivado (datos de prueba en transacciones con rollback):

```powershell
.\mvnw.cmd '-Dtest=AutorizacionSucursalTests,AuthSecurityTests' test
```
