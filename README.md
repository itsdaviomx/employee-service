# Employee Service

Microservicio REST para gestionar empleados: alta individual o por lotes, consulta, búsqueda parcial por nombre, actualización total o parcial y baja. Está construido con arquitectura hexagonal y principios SOLID, y tiene seguridad, observabilidad, contenedores y un pipeline de CI.

**Stack:** Java 17 · Spring Boot 2.7.18 · Spring Data JPA / Hibernate · MySQL 8.4 · Spring Security · springdoc-openapi · JUnit 5 · Mockito · Maven · Docker · GitHub Actions.

## Contenido

1. [Endpoints](#endpoints)
2. [Arquitectura](#arquitectura)
3. [Requisitos](#requisitos)
4. [Configuración](#configuración)
5. [Ejecución local](#ejecución-local)
6. [Ejecución con Docker](#ejecución-con-docker)
7. [Uso de la API](#uso-de-la-api)
8. [Documentación de la API](#documentación-de-la-api)
9. [Pruebas](#pruebas)
10. [Observabilidad](#observabilidad)
11. [Seguridad y DevSecOps](#seguridad-y-devsecops)
12. [CI/CD](#cicd)
13. [Git Flow](#git-flow)
14. [Decisiones y limitaciones](#decisiones-y-limitaciones)
15. [Evidencias](#evidencias)

## Endpoints

Todas las rutas de la API llevan el prefijo `/v1`, que identifica la versión mayor del contrato HTTP. Son las rutas del enunciado con ese prefijo: por ejemplo, `GET /employees` es `GET /v1/employees`.

| Método | Ruta | Descripción | Rol | Respuestas |
|---|---|---|---|---|
| `GET` | `/v1/employees` | Lista de empleados activos e inactivos, ordenados por ID, con paginación opcional | `READER` o `ADMIN` | `200`, `400` |
| `GET` | `/v1/employees/{id}` | Detalle de un empleado | `READER` o `ADMIN` | `200`, `400`, `404` |
| `GET` | `/v1/employees/search?name={name}` | Búsqueda parcial en los cuatro campos de nombre, sin distinguir mayúsculas, con paginación opcional | `READER` o `ADMIN` | `200`, `400` |
| `POST` | `/v1/employees` | Alta de uno o varios empleados en una misma petición | `ADMIN` | `201`, `200`, `400`, `406`, `413`, `503` |
| `PUT` | `/v1/employees/{id}` | Actualiza todos o algunos campos | `ADMIN` | `200`, `400`, `404`, `406`, `409` |
| `DELETE` | `/v1/employees/{id}` | Elimina un empleado | `ADMIN` | `204`, `400`, `404`, `409` |

Además: `/actuator/health`, `/actuator/health/liveness` y `/actuator/health/readiness` (públicos), Swagger UI en `/swagger-ui.html` y el contrato OpenAPI en `/v3/api-docs`.

### Modelo de datos

| Campo | Tipo | Reglas |
|---|---|---|
| `id` | número | Lo asigna la base de datos |
| `firstName` | texto | Obligatorio |
| `middleName` | texto | Opcional |
| `paternalLastName` | texto | Obligatorio |
| `maternalLastName` | texto | Opcional |
| `age` | entero JSON | Se calcula desde `birthDate`. Si el cliente lo envía, debe coincidir |
| `sex` | texto | Obligatorio |
| `birthDate` | `dd-MM-yyyy` | Obligatorio, no puede ser futura |
| `jobTitle` | texto | Obligatorio |
| `createdAt` | fecha y hora local ISO-8601, sin desplazamiento UTC | Lo asigna el servidor al dar de alta. Ejemplo: `2026-01-15T10:30:00.123456` |
| `active` | booleano JSON (`true` o `false`) | Obligatorio en el alta |

Los seis campos de texto admiten hasta 255 caracteres Unicode cada uno. Una fecha imposible, por ejemplo `29-02-2023`, se rechaza; `29-02-2024` sí es válida. En un alta por lote el error corresponde solo a ese elemento.

## Arquitectura

Arquitectura hexagonal (puertos y adaptadores). El dominio y los casos de uso no dependen de Spring Web, de JPA ni de Spring Security. Lombok sí se usa en esas capas, pero solo actúa al compilar.

```mermaid
flowchart LR
    client([Cliente]) --> sec[Spring Security<br/>RequestLoggingFilter]
    sec --> web[Adaptadores web<br/>EmployeeController<br/>EmployeeQueryController<br/>ApiExceptionHandler]
    web --> app[Casos de uso<br/>Create · Get · List · Search<br/>Update · Delete<br/>Alta idempotente]
    app --> domain[Dominio<br/>Employee]
    app --> port{{Puertos de salida<br/>EmployeeRepository<br/>CreationReceipts<br/>TransactionRunner}}
    adapter[Adaptadores de infraestructura<br/>EmployeePersistenceAdapter<br/>JdbcCreationReceipts<br/>SpringTransactionRunner] -. implementan .-> port
    adapter --> jpa[Spring Data JPA y JDBC] --> db[(MySQL 8.4)]
```

```text
src/main/java/com/employee/employeeservice
├── domain/            Employee (inmutable, calcula la edad y valida sus reglas), InvalidEmployeeException
├── application/
│   ├── port/in/       Datos de entrada: CreateEmployeeCommand, UpdateEmployeeCommand y EmployeePage (página solicitada)
│   ├── port/out/      EmployeeRepository, CreationReceipts y TransactionRunner: lo que la aplicación necesita del exterior
│   ├── service/       Un servicio por caso de uso, incluida el alta idempotente
│   └── exception/     EmployeeNotFoundException, InvalidSearchTermException, InvalidPaginationException, RequestIdConflictException
├── controller/        Adaptadores REST y traducción de excepciones a HTTP
├── dto/               Contrato JSON (requests, responses y errores)
├── infrastructure/
│   ├── persistence/   Entidad JPA, Spring Data, el adaptador del repositorio y el de transacciones
│   ├── idempotency/   Recibos de idempotencia en MySQL y su purga
│   └── logging/       Registro de peticiones con correlation ID
└── config/            Ensamblado de beans, seguridad, usuarios y OpenAPI
```

### SOLID en el proyecto

- **S (responsabilidad única):**
  - cada caso de uso es una clase;
  - las lecturas y las escrituras van en controladores distintos;
  - los errores se traducen en un solo `@RestControllerAdvice`.
- **O (abierto/cerrado):** un caso de uso nuevo es un servicio nuevo y un `@Bean`, sin tocar los existentes.
- **L (sustitución de Liskov):** cualquier implementación del puerto sirve. Las pruebas de los servicios usan un mock de Mockito en lugar del adaptador JPA.
- **I (segregación de interfaces):** el puerto expone las operaciones que necesita la aplicación, incluidas las consultas paginadas. `SpringDataEmployeeRepository` queda dentro del adaptador.
- **D (inversión de dependencias):** los servicios reciben sus puertos (`EmployeeRepository`, `CreationReceipts` y `TransactionRunner`) por constructor. `EmployeeConfiguration` los ensambla, así que no llevan anotaciones de Spring.

## Requisitos

- **Java:** JDK 17.
- **Maven:** 3.9 o superior, o IntelliJ IDEA con su Maven integrado.
- **Base de datos:** MySQL 8.4 para ejecutar en local, o Docker Desktop para levantar todo con Docker Compose.

## Configuración

La aplicación lee variables de entorno. En local las toma de un archivo `.env` en la raíz, que Git ignora; las variables reales del sistema (Docker, CI) tienen prioridad sobre ese archivo.

```bash
cp .env.example .env
```

| Variable | Valor por defecto | Descripción |
|---|---|---|
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `127.0.0.1` / `3306` / `employee_service` | Conexión a MySQL |
| `DB_USER` | `employee_app` | Usuario de la aplicación, no `root` |
| `DB_PASSWORD` | — | **Obligatoria** |
| `JPA_DDL_AUTO` | `validate` | `update` en desarrollo; `validate` en CI y producción |
| `API_ADMIN_USER` / `API_READER_USER` | `admin` / `reader` | Usuarios de la API |
| `API_ADMIN_PASSWORD` / `API_READER_PASSWORD` | — | **Obligatorias.** Si faltan o están en blanco, la aplicación no arranca |
| `LOG_LEVEL` / `SQL_LOG_LEVEL` | `INFO` / `WARN` | Nivel de log de la aplicación y de las consultas SQL |
| `LOG_FILE` | `logs/employee-service.log` | Vacío = solo salida estándar |
| `API_DOCS_ENABLED` | `true` | `false` oculta Swagger y `/v3/api-docs` |

Usa contraseñas sin `$`, `\` ni comillas: Docker Compose y Spring leen el mismo `.env` y tratan esos caracteres de forma distinta.

## Ejecución local

**1. Crea el esquema y el usuario** (como `root` en MySQL):

```sql
CREATE DATABASE employee_service CHARACTER SET utf8mb4;
CREATE USER 'employee_app'@'localhost' IDENTIFIED BY '<contraseña>';
GRANT ALL PRIVILEGES ON employee_service.* TO 'employee_app'@'localhost';
```

**2. Crea las tablas** con los scripts versionados (pide la contraseña de `employee_app`):

```bash
cat src/main/resources/db/mysql/*.sql | mysql -h 127.0.0.1 -u employee_app -p employee_service
```

En bases existentes, `CREATE TABLE IF NOT EXISTS` conserva las columnas actuales. Para adoptar la restricción de campos obligatorios, consulta primero las filas que necesitan corrección:

```sql
SELECT id FROM employees
WHERE first_name IS NULL OR paternal_last_name IS NULL OR sex IS NULL OR job_title IS NULL;
```

Completa los datos de esos empleados por ID mediante `PUT /v1/employees/{id}`. Cuando la consulta devuelva cero filas y el servicio actualizado gestione las escrituras, aplica:

```sql
ALTER TABLE employees
    MODIFY first_name VARCHAR(255) NOT NULL,
    MODIFY paternal_last_name VARCHAR(255) NOT NULL,
    MODIFY sex VARCHAR(255) NOT NULL,
    MODIFY job_title VARCHAR(255) NOT NULL;
```

En bases creadas con la versión anterior, la purga funciona con la tabla existente. Para indexar el vencimiento en esas instalaciones, comprueba si existe `ix_receipts_created_at` con `SHOW INDEX FROM employee_creation_receipts`. Si falta, añádelo una vez con `CREATE INDEX ix_receipts_created_at ON employee_creation_receipts (created_at)`.

**3. Completa el `.env`** con `DB_PASSWORD`, `API_ADMIN_PASSWORD` y `API_READER_PASSWORD`.

**4. Compila, prueba y arranca:**

```bash
mvn -B verify
```
```bash
java -jar target/employee-service-2.0.1.jar
```

El servicio queda en `http://localhost:8080`. Desde IntelliJ también se puede ejecutar `EmployeeServiceApplication`, que lee el mismo `.env`.

## Ejecución con Docker

```bash
docker compose up --build -d
```

Compose levanta dos contenedores:

- **MySQL 8.4:** crea el usuario `employee_app` y las dos tablas en el primer arranque, con una contraseña de `root` aleatoria. No publica su puerto.
- **El servicio:** se construye con un `Dockerfile` multi-stage, corre con un usuario sin privilegios y espera a que MySQL esté sano. Publica el puerto HTTP en `127.0.0.1` para la evaluación local. El acceso desde otra máquina requiere un proxy que termine TLS antes de reenviar las credenciales Basic.

Usa los valores de tu `.env`.

```bash
docker compose ps
```
```bash
docker compose logs -f app
```
```bash
docker compose down
```

`docker compose down -v` borra también los datos. Si el puerto 8080 está ocupado, arranca con `APP_PORT=8081 docker compose up --build -d`.

## Uso de la API

Todas las peticiones a `/v1/employees` usan HTTP Basic. Para estos ejemplos, carga tu `.env` en la terminal:

```bash
set -a; . ./.env; set +a
```

**Alta por lotes:**

```bash
curl -i -u "$API_ADMIN_USER:$API_ADMIN_PASSWORD" -H 'Content-Type: application/json' \
  -d '{"employees":[{"requestId":"0bf9286e-5898-4d13-af0b-ed441ef1d4e2","firstName":"Ana","middleName":"Maria","paternalLastName":"Garcia","maternalLastName":"Lopez","sex":"F","birthDate":"14-03-1995","jobTitle":"Developer","active":true},{"firstName":"Eva","paternalLastName":"Ruiz","sex":"F","birthDate":"02-11-1990","jobTitle":"Analyst","active":false}]}' \
  http://localhost:8080/v1/employees
```

Se admiten de 1 a 100 empleados y hasta 1 MiB (1 048 576 bytes) de JSON por petición. Un lote mayor se rechaza completo antes de procesar empleados. Dentro de esos límites, cada elemento se valida y se guarda por separado. La respuesta informa el resultado de cada uno, en el orden en que llegaron:

- Cada posición devuelve `CREATED`, `REPLAYED`, `CONFLICT`, `INVALID`, `PERSISTENCE_ERROR` o `NOT_ATTEMPTED`.
- Si MySQL deja de responder, el lote se detiene en esa posición. Esa escritura queda como `PERSISTENCE_ERROR`, porque no se pudo confirmar. Las posiciones válidas siguientes reciben `NOT_ATTEMPTED` sin intentar escribir; las inválidas se siguen reportando como `INVALID`. Obtener o abrir una conexión espera como máximo dos segundos, así que una caída no hace esperar al cliente por cada empleado.
- Para reintentar de forma segura una posición `PERSISTENCE_ERROR` o `NOT_ATTEMPTED`, utiliza el `requestId` del intento original.
- **Código HTTP:** `201` cuando se crean todos. Si la base no responde y no se crea ningún empleado, se devuelve `503` con los resultados por posición. Los demás lotes procesados devuelven `200`, incluidos los mixtos y las repeticiones.
- **`requestId` (opcional):** protege los reintentos durante 24 horas desde el alta confirmada.
  - el mismo `requestId` con los mismos datos devuelve `REPLAYED` con el empleado original y no crea un duplicado;
  - con datos distintos dentro de la ventana, devuelve `CONFLICT`.
  - si se elimina el empleado, un reintento idéntico dentro de la ventana devuelve la respuesta original y el empleado sigue eliminado. Al vencer las 24 horas, la clave vuelve a estar disponible. Reenviar el alta puede crear otro ID, incluso si el anterior sigue existiendo.
  - el servicio elimina los recibos vencidos al iniciar y luego cada hora, en bloques de 500. La caducidad de la clave se comprueba también al recibir el reintento, aunque la purga física siga pendiente.

Los ejemplos siguientes usan el `id` del primer empleado de esa respuesta. Guárdalo en la terminal; por ejemplo, si la respuesta trae `"id":27`:

```bash
ID=27
```

**Consultas:**

```bash
curl -i -u "$API_READER_USER:$API_READER_PASSWORD" http://localhost:8080/v1/employees
```
```bash
curl -i -u "$API_READER_USER:$API_READER_PASSWORD" http://localhost:8080/v1/employees/$ID
```
```bash
curl -i -u "$API_READER_USER:$API_READER_PASSWORD" 'http://localhost:8080/v1/employees/search?name=gar'
```

El listado y la búsqueda aceptan `page` y `size`. Si omites ambos, recibes todos los resultados. La primera página es la `0`. Si envías solo `page`, el tamaño es 20. Si envías solo `size`, recibes la primera página. El tamaño permitido es de 1 a 100. Un valor inválido devuelve `400 INVALID_PARAMETER`.

```bash
curl -i -u "$API_READER_USER:$API_READER_PASSWORD" 'http://localhost:8080/v1/employees?page=0&size=20'
curl -i -u "$API_READER_USER:$API_READER_PASSWORD" 'http://localhost:8080/v1/employees/search?name=gar&page=1&size=10'
```

Ambas rutas devuelven un arreglo JSON ordenado por ID ascendente. La búsqueda filtra antes de paginar. Una página fuera de los resultados devuelve `200` y `[]`. Para recorrerlos, incrementa `page` hasta recibir menos elementos que `size`. Los cambios en los datos entre peticiones pueden mover elementos entre páginas.

El `PUT` acepta un solo objeto JSON con campos de actualización conocidos. Los campos omitidos o `null` conservan su valor. Una propiedad desconocida o contenido después del objeto produce `400` antes de guardar.

```bash
curl -i -u "$API_ADMIN_USER:$API_ADMIN_PASSWORD" -X PUT -H 'Content-Type: application/json' \
  -d '{"jobTitle":"Architect","active":false}' http://localhost:8080/v1/employees/$ID
```

**Baja:** responde `204` sin cuerpo; un segundo intento responde `404`.

```bash
curl -i -u "$API_ADMIN_USER:$API_ADMIN_PASSWORD" -X DELETE http://localhost:8080/v1/employees/$ID
```

### Errores

Todos los errores tienen el mismo formato:

```json
{"error": "EMPLOYEE_NOT_FOUND", "message": "Employee with ID 1 was not found"}
```

| HTTP | `error` | Cuándo |
|---|---|---|
| `400` | `VALIDATION_FAILED` | Un campo no cumple sus reglas, o la cantidad de empleados está fuera del intervalo de 1 a 100 |
| `400` | `MALFORMED_REQUEST` | JSON ilegible o fecha que no usa `dd-MM-yyyy` |
| `400` | `INVALID_EMPLOYEE` | Regla de dominio, como una edad que no coincide con la fecha de nacimiento |
| `400` | `INVALID_PARAMETER` | ID no numérico o parámetros de paginación inválidos |
| `400` | `MISSING_PARAMETER` / `INVALID_SEARCH_TERM` | Búsqueda sin `name`, en blanco o de más de 100 caracteres |
| `401` | `UNAUTHORIZED` | Sin credenciales o con credenciales incorrectas |
| `403` | `FORBIDDEN` | El rol no permite la operación |
| `404` | `EMPLOYEE_NOT_FOUND` | El ID no existe |
| `404` | `NOT_FOUND` | La ruta no existe |
| `405` | `METHOD_NOT_ALLOWED` | Método no soportado en esa ruta; la cabecera `Allow` indica los válidos |
| `409` | `CONCURRENT_MODIFICATION` | Conflicto de bloqueo al actualizar o borrar. La petición se puede reintentar |
| `413` | `PAYLOAD_TOO_LARGE` | El cuerpo del alta supera 1 MiB |
| `415` | `UNSUPPORTED_MEDIA_TYPE` | El cuerpo no es JSON; la cabecera `Accept` indica los tipos válidos |
| `500` | `INTERNAL_ERROR` | Error inesperado. La respuesta no da detalles; el log lo registra con el `X-Correlation-Id` |

En el alta por lotes, los errores de cada elemento van dentro de su resultado y no detienen a los demás. Si el cliente excluye JSON en `Accept`, el alta y la actualización devuelven `406` antes de escribir.

## Documentación de la API

- **Swagger UI:** http://localhost:8080/swagger-ui.html. El botón **Authorize** acepta las credenciales de HTTP Basic.
- **Contrato OpenAPI 3:** http://localhost:8080/v3/api-docs.
- **Colección de Postman:** [docs/postman/employee-service.postman_collection.json](docs/postman/employee-service.postman_collection.json).
  - **Contenido:** 28 peticiones con 61 aserciones, en 6 carpetas que se ejecutan en orden: health, alta, consulta, actualización, seguridad y limpieza. La última carpeta elimina los empleados creados por esa corrida y comprueba los casos de ID ausente con un ID recién eliminado.
  - **Contraseñas:** captúralas en *Current value* de las variables `adminPassword` y `readerPassword`; la colección no las guarda.
  - **Ejecución desde la terminal:**

```bash
npx newman@6.2.1 run docs/postman/employee-service.postman_collection.json \
  --env-var adminPassword="$API_ADMIN_PASSWORD" --env-var readerPassword="$API_READER_PASSWORD"
```

## Pruebas

```bash
mvn -B verify
```

Son **139 pruebas** con JUnit 5:

| Tipo | Pruebas | Qué cubren | Necesita MySQL |
|---|---|---|---|
| Unitarias (JUnit 5 y Mockito) | 50 | Reglas del dominio, servicios de escritura, búsqueda y alta idempotente, validación previa a persistir, logging, recibos de idempotencia y usuarios | No |
| Web (`@WebMvcTest`) | 56 | Contrato HTTP de cada endpoint, parámetros de paginación, códigos de estado, validaciones, errores y reglas de seguridad | No |
| Integración (`@SpringBootTest`, `@DataJpaTest`) | 33 | Flujo completo contra MySQL: alta parcial e idempotente (también con peticiones simultáneas), consultas paginadas, actualización, baja, mapeo JPA, OpenAPI, health checks y HTTP Basic real | Sí |

Las pruebas de integración usan una marca única en `jobTitle` y borran sus datos al terminar, así que pueden correr contra la base de desarrollo. En CI corren contra un MySQL desechable con `JPA_DDL_AUTO=validate`.

## Observabilidad

- **Health checks** (públicos y sin detalles internos):
  - `/actuator/health/liveness` indica si el proceso está vivo;
  - `/actuator/health/readiness` incluye MySQL. Si la base cae, el servicio deja de recibir tráfico (`503`) sin que lo reinicien en bucle.
- **Logs:**
  - niveles configurables por variable de entorno;
  - fecha en ISO-8601 con zona horaria;
  - archivo rotativo de 10 MB con 7 de historial; en contenedor, solo salida estándar.
- **Registro de peticiones:** una línea por petición con método, ruta, status, duración y headers.

  ```text
  INFO [demo-001] ... RequestLoggingFilter : HTTP GET /v1/employees/search -> 200 in 35 ms headers={accept=*/*, authorization=***, ...}
  ```

- **Correlation ID:**
  - se reutiliza el `X-Correlation-Id` del cliente si es válido, o se genera uno;
  - se devuelve en la respuesta;
  - aparece en **todas** las líneas de log de esa petición.

## Seguridad y DevSecOps

- **Acceso:**
  - HTTP Basic sin sesión, con dos roles: `READER` (solo lectura) y `ADMIN` (lectura y escritura);
  - contraseñas guardadas en memoria como hash BCrypt;
  - la aplicación no arranca si falta alguna contraseña o está en blanco.
- **CSRF desactivado a propósito:** no hay cookie de sesión de la que un sitio externo pueda aprovecharse.
- **Respuestas:** cabeceras de seguridad (`X-Content-Type-Options`, `X-Frame-Options`, `Cache-Control: no-store`), y `401`/`403` en el mismo formato JSON que los demás errores.
- **Logs:**
  - los únicos valores registrados son `Accept`, `Content-Type` y el identificador de correlación validado. Para las demás cabeceras se registra el nombre con `***`;
  - los saltos de línea se neutralizan para evitar inyección en logs;
  - no se registran el query string ni el cuerpo, porque pueden traer datos personales.
- **Errores:** los mensajes no exponen detalles internos (clases de Jackson, valores rechazados ni trazas), tampoco en un `500` inesperado.
- **Superficie expuesta:** Actuator solo publica `health`. La documentación se puede apagar con `API_DOCS_ENABLED=false`.
- **Secretos:** fuera del repositorio. `.env` está en `.gitignore` y en `.dockerignore`, y las credenciales llegan como variables al arrancar.
- **Contenedores:**
  - imagen final solo con el JRE y el jar, con un usuario sin privilegios;
  - MySQL sin puerto publicado;
  - la aplicación usa un usuario de base de datos con acceso a un solo esquema.
- **Pipeline:** permisos mínimos (`contents: read`) y escaneo de la imagen con Trivy. La acción de Trivy está fijada al SHA de un commit verificado, porque una etiqueta se puede mover o borrar.

## CI/CD

[`.github/workflows/ci.yml`](.github/workflows/ci.yml) se ejecuta en cada push a `main`, `develop`, `feature/**`, `release/**` y `hotfix/**`, y en cada pull request hacia `main` y `develop`:

1. **`build-test`:**
   - levanta un MySQL 8.4 desechable y crea el esquema con los scripts versionados;
   - ejecuta `mvn -B verify` con `JPA_DDL_AUTO=validate`, así que si la entidad y el script no coinciden, el pipeline falla;
   - publica los reportes de pruebas y el jar como artefactos.
2. **`docker`:** construye la imagen y la escanea con Trivy (`CRITICAL` y `HIGH`).

## Git Flow

- **Ramas:** `main` (releases, con una etiqueta `vX.Y.Z` por versión), `develop` (integración), una rama `feature/*` por funcionalidad, y `release/*` y `hotfix/*` para preparar o corregir una versión. Todas se integran con `git merge --no-ff`.
- **Commits atómicos:** cada uno agrupa un solo cambio, con [Conventional Commits](https://www.conventionalcommits.org/) (`feat`, `refactor`, `build`, `ci`, `docs`, `chore`).

```bash
git log --oneline --graph --first-parent develop
```

## Decisiones y limitaciones

- **La edad no se guarda:** se calcula desde `birthDate`. Guardarla la dejaría desactualizada cada año.
- **Alta por lotes con resultado por elemento:** un elemento inválido no rechaza a los demás. El `requestId` protege los reintentos durante 24 horas, incluso con peticiones simultáneas.
- **`PUT` parcial:** el enunciado pide actualizar "todos o algunos" campos con `PUT`. Como `null` significa "conservar", el segundo nombre y el apellido materno no se pueden borrar. En una API propia usaría `PATCH` con JSON Merge Patch (RFC 7396).
- **Actualizaciones concurrentes:** cada `PUT` bloquea la fila por ID en MySQL, lee sus valores vigentes y aplica el cambio en la misma transacción. Dos peticiones que tocan campos distintos conservan ambos cambios. Para un mismo campo prevalece la última escritura completada. Un conflicto de bloqueo devuelve `409`.
- **Spring Boot 2.7 sin soporte:** la versión la pide el enunciado. Por eso el escaneo de Trivy solo reporta: una migración a Spring Boot 3 permitiría hacerlo bloqueante.
- **Siguiente paso de seguridad:** OAuth2 Resource Server con JWT de un proveedor de identidad, para que el servicio no guarde contraseñas. HTTP Basic solo es aceptable detrás de HTTPS.
- **Siguiente paso del esquema:** migraciones con Flyway, partiendo de los scripts ya versionados.
- **La transacción también es un puerto:** el alta idempotente guarda el recibo y el empleado juntos, o ninguno. El caso de uso lo pide con `TransactionRunner` y la infraestructura lo cumple con el gestor de transacciones de Spring, así que el núcleo sigue sin depender de Spring.
- **Simplificación de la arquitectura:** los controladores dependen de los servicios concretos, sin interfaces de puerto de entrada. Es una concesión consciente para un servicio de este tamaño.

## Evidencias

Todo el material está en [`docs/evidence/`](docs/evidence/). Las capturas salen del video de demostración, grabado con la versión 1.0.1 y el servicio en local. Por eso muestran 119 pruebas y las rutas sin el prefijo `/v1`: la paginación llegó en la versión 1.1.0 y el prefijo, en la 2.0.0.

### Video de demostración

[`employee-service-demo-720p.mp4`](docs/evidence/employee-service-demo-720p.mp4): 9 minutos, 720p, con narración en español (unos 42 MB).

| Minuto | Contenido |
|---|---|
| 0:00 | Presentación, README y ejecución de las 119 pruebas |
| 1:00 | Health check: readiness en `DOWN` con MySQL detenido y en `UP` al arrancarlo |
| 1:36 | Swagger UI |
| 2:00 | Contenedores con Docker Compose |
| 2:15 | Seguridad: `401` sin credenciales y autenticación con *Authorize* |
| 3:00 | Alta por lotes (`201`) e idempotencia (`REPLAYED`) |
| 4:30 | Consulta por ID (`404` y `200`) y búsqueda parcial |
| 5:30 | Lote con un elemento inválido |
| 6:30 | Actualización parcial y validaciones (`400`) |
| 8:15 | Eliminación (`204`) y `404` posterior |
| 9:00 | Cierre |

> **Credenciales:** en algunas peticiones, el comando `curl` que genera Swagger muestra la cabecera `Authorization`. Eran credenciales de demostración local y se cambiaron después de grabar, así que ya no sirven. Las capturas están recortadas para no mostrarla.

### Capturas

<table>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/evidence/01-tests-119.png" alt="Ejecución de Maven en IntelliJ: 119 pruebas sin fallas">
      <br><b>Pruebas:</b> 119 pruebas, 0 fallas y 0 errores (<code>BUILD SUCCESS</code>).
    </td>
    <td width="50%" valign="top">
      <img src="docs/evidence/04-swagger-ui.png" alt="Swagger UI con los seis endpoints de empleados">
      <br><b>OpenAPI:</b> Swagger UI con los seis endpoints, protegidos con HTTP Basic.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <img src="docs/evidence/02-readiness-down.png" alt="Readiness en DOWN con MySQL detenido">
      <br><b>Readiness sin base:</b> con MySQL detenido, <code>/actuator/health/readiness</code> responde <code>DOWN</code>.
    </td>
    <td valign="top">
      <img src="docs/evidence/03-readiness-up.png" alt="Readiness en UP después de arrancar MySQL">
      <br><b>Readiness con base:</b> al arrancar MySQL, vuelve a <code>UP</code>.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <img src="docs/evidence/05-docker-containers.png" alt="Docker Desktop con los contenedores mysql y app">
      <br><b>Docker Compose:</b> los contenedores <code>mysql</code> y <code>app</code> del proyecto en ejecución.
    </td>
    <td valign="top">
      <img src="docs/evidence/06-unauthorized-401.png" alt="GET /employees sin credenciales responde 401">
      <br><b>Seguridad:</b> <code>GET /employees</code> sin credenciales responde <code>401 UNAUTHORIZED</code>, con el formato de error de la API.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <img src="docs/evidence/07-batch-created-201.png" alt="Alta por lotes con respuesta 201">
      <br><b>Alta por lotes:</b> <code>POST /employees</code> responde <code>201</code> con el resultado de cada elemento.
    </td>
    <td valign="top">
      <img src="docs/evidence/08-retry-replayed.png" alt="Reintento con el mismo requestId: REPLAYED con el mismo ID">
      <br><b>Idempotencia:</b> el reintento con el mismo <code>requestId</code> responde <code>200</code> y <code>REPLAYED</code>, con el mismo ID y sin duplicar.
    </td>
  </tr>
  <tr>
    <td valign="top">
      <img src="docs/evidence/09-put-invalid-age-400.png" alt="PUT con una edad incongruente responde 400 INVALID_EMPLOYEE">
      <br><b>Regla de dominio:</b> un <code>PUT</code> con una edad que no coincide con la fecha de nacimiento responde <code>400 INVALID_EMPLOYEE</code>.
    </td>
    <td valign="top">
      <img src="docs/evidence/10-delete-204.png" alt="DELETE responde 204 con la cabecera x-correlation-id">
      <br><b>Baja:</b> <code>DELETE</code> responde <code>204</code> sin cuerpo; la respuesta incluye <code>x-correlation-id</code>.
    </td>
  </tr>
</table>
