# Arquitectura Borrador — MenuDash (Doña Burger)

**Curso:** Arquitectura de Software Orientada a Plataformas  
**Programa:** Ingeniería de Sistemas — Universidad de Pamplona  
**Proyecto:** MenuDash (Sistema de gestión operativa y comandas para restaurante)  
**Estado del documento:** Consolidado Talleres Clases 01, 02 y 03  

---

## Clase 01: Fundamentos y Decisiones Arquitectónicas

### 1. Descripción de la arquitectura actual (sin nombres de tecnologías)
> **Sistema cliente-servidor de tres capas donde múltiples interfaces web independientes consultan y actualizan pedidos en tiempo real operativo a través de una API centralizada que concentra todas las reglas del negocio y persiste la información en una base de datos relacional pura.**

---

### 2. Cinco decisiones arquitectónicas tomadas y sus alternativas descartadas

1. **Centralización de toda la lógica de negocio en un servidor backend dedicado (Spring Boot)**
   * **Alternativa descartada:** Mantener la lógica de negocio repartida en el navegador (JavaScript) y en triggers/funciones almacenadas dentro de la base de datos (arquitectura BaaS con Supabase).
   * **Justificación y costo (Trade-off):** *Elegimos* un backend dedicado en Java *porque necesitamos* garantizar que las reglas críticas (cálculo de tarifas, asignación de turnos diarios y transiciones de estado por rol) se ejecuten en un entorno controlado, auditable y desacoplado del motor de almacenamiento, *y aceptamos el costo* de desarrollar, configurar y mantener una capa de servidor adicional.

2. **Base de datos relacional utilizada exclusivamente para persistencia pura (PostgreSQL)**
   * **Alternativa descartada:** Emplear procedimientos almacenados, triggers y políticas RLS dentro de PostgreSQL, o migrar a una base de datos documental (NoSQL).
   * **Justificación y costo (Trade-off):** *Elegimos* PostgreSQL sin lógica interna *porque necesitamos* asegurar integridad referencial estricta entre catálogo, pedidos y detalles, manteniendo la base de datos portable y limpia de reglas ocultas, *y aceptamos el costo* de gestionar la concurrencia (como los bloqueos transaccionales de turno) explícitamente desde el código del backend.

3. **Sincronización entre vistas mediante API REST y Polling periódico (cada 3.5 segundos)**
   * **Alternativa descartada:** Mantener conexiones persistentes bidireccionales mediante WebSockets o suscripciones Realtime push.
   * **Justificación y costo (Trade-off):** *Elegimos* peticiones HTTP periódicas (polling) sobre REST *porque necesitamos* sincronizar las pantallas de Mostrador y Cocina con baja complejidad de infraestructura y alta tolerancia a microcortes en redes locales, *y aceptamos el costo* de una latencia de actualización de hasta 3.5 segundos y un mayor volumen de tráfico de consultas repetitivas.

4. **Cálculo de totales y asignación de consecutivos de turno en el servidor**
   * **Alternativa descartada:** Confiar en el total calculado por el carrito del navegador y generar números de turno desde el cliente.
   * **Justificación y costo (Trade-off):** *Elegimos* recalcular los precios consultando el catálogo vigente dentro de una transacción en el servidor *porque necesitamos* evitar manipulaciones de precios desde el cliente y prevenir colisiones de turnos cuando dos meseros registran órdenes simultáneamente, *y aceptamos el costo* de realizar lecturas y bloqueos transaccionales adicionales por cada orden creada.

5. **Copia histórica de productos en el detalle de orden y borrado lógico (`soft delete`)**
   * **Alternativa descartada:** Eliminar registros físicamente de la tabla `menu` y referenciar siempre el precio actual del catálogo mediante llave foránea.
   * **Justificación y costo (Trade-off):** *Elegimos* duplicar el nombre y precio en `items_pedido` y marcar productos inactivos con una bandera `eliminado` *porque necesitamos* preservar la exactitud contable de las ventas pasadas aunque el administrador cambie precios o retire platos, *y aceptamos el costo* de redundancia controlada de datos en cada línea de pedido.

---

### 3. Decisión más costosa de cambiar y por qué
La decisión más costosa de revertir es **el contrato relacional transaccional combinado con la separación estricta en tres capas desacopladas (Frontend estático → API REST centralizada → Persistencia pura)**.

* **Por qué tiene el mayor costo de reversión:** A diferencia de una decisión de *diseño* (reorganizar componentes visuales en CSS) o de *código* (renombrar un método interno), cambiar esta base estructural impactaría simultáneamente todo el sistema. Volver a un esquema sin backend o migrar a un modelo NoSQL obligaría a rediseñar la estructura de tablas e integridad histórica, reescribir las transacciones de concurrencia y validación de roles en el servidor, y reconstruir la capa de consumo HTTP y manejo de estados en las cuatro vistas del cliente (`login`, `mostrador`, `cocina` y `admin`).

---

## Clase 02: Ecosistema y Arquitectura Orientada a Plataformas

### 1. Identificación de plataformas del proyecto

| Tipo de Plataforma | Plataformas en MenuDash | Rol que cumple en el sistema |
| :--- | :--- | :--- |
| **Plataforma de Ejecución** | **Navegadores Web modernos** (Chrome, Safari, Edge) y **Java Virtual Machine (JVM 17+)** | Los navegadores ejecutan las interfaces HTML/JS de Mostrador, Cocina y Admin; la JVM ejecuta el servidor backend de forma multiplataforma (macOS/Windows/Linux). |
| **Plataforma de Desarrollo** | **Java 17/18 + Spring Boot 3**, **Maven**, **HTML5 / CSS3 / Vanilla JS** y **Git / GitHub** | Proveen el framework de inyección de dependencias, acceso a datos (Spring Data JPA), servidor embebido (Tomcat) y control de versiones colaborativo. |
| **Plataforma de Infraestructura** | **Servidor Local (Localhost)** con **PostgreSQL 14+** (con proyección a contenedores Docker o PaaS como Railway/Render) | Provee el almacenamiento relacional persistente en disco, gestión de sockets de red y entorno de ejecución aislado para el backend y la base de datos. |

---

### 2. ¿Aplicación o Plataforma? Análisis de evolución
* **Estado actual — Es una Aplicación:** Actualmente MenuDash es una **aplicación cerrada** diseñada para resolver un flujo operativo específico dentro de un único negocio (*Doña Burger*). Su crecimiento actual consiste en agregar nuevas funciones internas (como estadísticas del día, filtros de historial o control de stock).
* **Proyección — Podría evolucionar a una Plataforma (SaaS Multi-inquilino):** Tiene el potencial arquitectónico para convertirse en una **plataforma de gestión gastronómica** si se transforma su núcleo bajo tres pilares:
  1. **Aislamiento Multi-tenant:** Incorporar una entidad `restaurante_id` en `menu`, `pedidos` y `usuarios` para que cientos de locales operen de forma aislada sobre la misma infraestructura.
  2. **API Pública Estable y Versionada:** Exponer contratos documentados para que desarrolladores terceros o socios comerciales construyan integraciones externas (kioscos de autoatención, apps de domicilios o sistemas contables).
  3. **Gobernanza y Autoservicio:** Permitir que cada dueño de restaurante registre su local, configure sus roles/PINs y gestione sus credenciales de API sin intervención del equipo de desarrollo.

---

### 3. Terceros e integraciones que aportarían capacidades al ecosistema
Si MenuDash se abre como plataforma o se integra con servicios externos, los siguientes terceros aportarían capacidades clave sin tener que construirlas desde cero:

1. **Pasarelas de Pago Digital (ej. Wompi, Mercado Pago o Stripe):** Aportarían el procesamiento seguro de pagos con tarjeta, PSE o QR en mostrador y domicilios, devolviendo confirmaciones vía webhooks sin que MenuDash tenga que almacenar datos financieros sensibles (cumplimiento PCI).
2. **Agregadores de Domicilios y Logística (ej. Rappi o Uber Direct):** Aportarían demanda externa y flota de repartidores; mediante integración API, los pedidos realizados en esas apps entrarían directamente a la cola de `cocina.html` con su turno asignado.
3. **Servicios de Facturación Electrónica (ej. Alegra o Siigo API):** Aportarían la emisión legal de facturas ante la DIAN (Colombia) a partir de los pedidos marcados como `entregado`, evitando desarrollar la compleja normativa tributaria dentro del core del restaurante.
4. **Proveedores de Mensajería Instantánea (ej. WhatsApp Cloud API / Twilio):** Aportarían notificaciones automáticas al cliente final cuando su pedido cambie de estado de `cocinando` a `listo`.

---

### 4. Propuesta de tres endpoints públicos (API REST)
Pensando en abrir capacidades estables para socios externos (kioscos de autoservicio, aplicaciones de clientes o agregadores de domicilios), se proponen los siguientes endpoints públicos bajo el prefijo versionado `/api/v1/public`:

1. **Consultar catálogo público disponible**
   * **Método y Ruta:** `GET /api/v1/public/menu`
   * **Propósito:** Permite que una aplicación móvil de clientes, un menú QR en mesa o un agregador externo consulte únicamente los platos activos (`eliminado = false`) con su nombre, categoría, descripción y precio vigente en COP.
   * **Parámetros opcionales:** `?tipo=hamburguesa` (filtro por categoría).

2. **Registrar un pedido externo (Autoatención / Domicilio)**
   * **Método y Ruta:** `POST /api/v1/public/pedidos`
   * **Propósito:** Permite que un tercero (kiosco táctil o app asociada) envíe una orden con `destino`, lista de `id_prod`, `cant` y `notas`. El backend valida disponibilidad, calcula precios reales desde la BD, asigna el turno diario y lo inyecta directamente en la pantalla de Cocina en estado `cocinando`.
   * **Payload esperado (JSON):** `{ "destino": "Mesa 04", "items": [{ "idProd": 1, "cant": 2, "notas": ["Sin cebolla"] }] }`

3. **Consultar estado y turno de un pedido en tiempo real**
   * **Método y Ruta:** `GET /api/v1/public/pedidos/{turno}/estado`
   * **Propósito:** Permite que una pantalla de sala de espera o el celular del cliente consulte el progreso de su orden (`cocinando`, `listo`, `entregado`) usando el número de turno diario sin exponer información administrativa ni financiera del restaurante.

---

## Clase 03: Atributos de Calidad y Escenarios Verificables

### 1. Tres atributos de calidad prioritarios y su justificación

1. **Fiabilidad (Integridad Transaccional y Consistencia de Datos)**
   * **Justificación:** En la operación de un restaurante en hora pico, dos cajeros pueden tomar pedidos en el mismo segundo y el administrador puede actualizar precios mientras se cobran órdenes. El sistema debe garantizar que jamás se dupliquen números de turno diarios, que los totales financieros se calculen con exactitud en el servidor y que una orden nunca quede guardada a medias (sin sus ítems).

2. **Rendimiento (Baja Latencia de Respuesta y Sincronización Operativa)**
   * **Justificación:** El flujo entre Mostrador y Cocina ocurre bajo presión física en tiempo real. Si registrar una comanda o marcar un plato como `listo` tarda varios segundos, se generan cuellos de botella en la fila de clientes y retrasos en la entrega de comida caliente. La API debe responder casi instantáneamente y reflejar cambios entre pantallas en pocos segundos.

3. **Mantenibilidad (Claridad Modular y Facilidad de Evolución)**
   * **Justificación:** El proyecto es desarrollado por un equipo universitario de cuatro integrantes con distintos niveles de experiencia técnica y requiere incorporar nuevas funcionalidades por sprints (estadísticas, filtros, control de stock y tokens de sesión). Separar claramente responsabilidades entre frontend, controladores/servicios en Spring Boot y persistencia pura en PostgreSQL permite que cada integrante trabaje en su módulo sin romper el resto del sistema.

---

### 2. Escenarios de calidad medibles (Estímulo, Entorno, Respuesta y Medida)

#### Escenario 1: Fiabilidad (Concurrencia en creación de pedidos y turnos)
* **Estímulo:** Dos cajeros en distintas terminales de Mostrador envían simultáneamente (`t = 0 ms`) una petición `POST /api/pedidos` para registrar nuevas comandas.
* **Entorno:** Operación normal en hora pico con la base de datos PostgreSQL activa y bloqueo transaccional habilitado en el servicio de pedidos.
* **Respuesta:** El backend serializa el acceso al cálculo del consecutivo diario mediante transacción, asigna turnos distintos y consecutivos (ej. Turno #14 y Turno #15), calcula los subtotales desde la tabla `menu` y persiste ambos pedidos completos con sus respectivos `items_pedido`.
* **Medida verificable:** **0% de turnos duplicados o pedidos huérfanos** en pruebas de 50 peticiones concurrentes, y **100% de coincidencia** entre la suma de `items_pedido` y el campo `pedidos.total`.

#### Escenario 2: Rendimiento (Sincronización Mostrador ↔ Cocina)
* **Estímulo:** El mesero confirma un pedido en `mostrador.html` mientras la pantalla de `cocina.html` está abierta monitoreando órdenes activas.
* **Entorno:** Red local (LAN/Wi-Fi del restaurante) con hasta 10 clientes conectados concurrentemente y 500 pedidos históricos almacenados en la base de datos.
* **Respuesta:** El servidor procesa y persiste la orden, y el ciclo de polling automático de Cocina detecta el nuevo registro, actualiza el tablero visual y dispara la alerta sonora.
* **Medida verificable:** El endpoint `POST /api/pedidos` responde en **menos de 300 ms** (percentil 95), y la orden aparece visible en la pantalla de Cocina en un **tiempo máximo de 4.0 segundos** (3.5 s de intervalo de polling + < 0.5 s de latencia de red/renderizado).

#### Escenario 3: Mantenibilidad (Incorporación de nuevas reglas de negocio sin ruptura)
* **Estímulo:** Un integrante del equipo implementa la regla de validación y descuento de inventario (`stock`) dentro del flujo de creación de pedidos y añade los filtros de historial en el panel de administración.
* **Entorno:** Entorno de desarrollo local con el proyecto dividido en capas (`frontend/`, `backend/` y `database/`).
* **Respuesta:** El desarrollador modifica únicamente las entidades/servicios correspondientes en Java y las funciones de consumo en `scripts.js`, sin necesidad de escribir triggers en PostgreSQL ni reestructurar las vistas HTML de Mostrador o Cocina.
* **Medida verificable:** La nueva funcionalidad se integra y verifica mediante pruebas de API en **menos de 4 horas de desarrollo**, manteniendo **100% operativas las pruebas de flujo existente** (crear pedido, cambiar estado y listar menú) sin regresiones.

---

### 3. Atributo de calidad sacrificado (Trade-off consciente) y justificación

* **Atributo sacrificado:** **Disponibilidad ante fallos de infraestructura (Alta Disponibilidad / Tolerancia a caídas del servidor único) y Offline-First.**
* **Por qué aceptamos sacrificarlo:**
  * Para garantizar alta disponibilidad (99.99%) o funcionamiento sin conexión, tendríamos que implementar réplicas de base de datos, balanceadores de carga, múltiples nodos de Spring Boot y motores de sincronización/resolución de conflictos en el navegador (como IndexedDB con colas de reintento).
  * Dado el contexto del negocio (un restaurante físico operando en red local) y el alcance académico del equipo, **sacrificamos la redundancia multi-nodo y el modo offline** a favor de la **Fiabilidad (consistencia fuerte de turnos y precios)** y la **Mantenibilidad**.
  * **Costo aceptado:** Si el servidor local donde corre Spring Boot o PostgreSQL se apaga o pierde red, el sistema deja de registrar pedidos temporalmente hasta que se reinicie el servicio local.

---

## Clase 04: Estilos y organización arquitectónica

### 1. Estilos que utiliza el proyecto

MenuDash combina estos estilos en su arquitectura actual:

1. **Cliente-servidor:** las vistas web de Mostrador, Cocina y Administración envían solicitudes HTTP al backend, que responde con datos JSON. El backend concentra validaciones y reglas de negocio.
2. **Arquitectura en capas (presentación, aplicación y persistencia):** la presentación está en `frontend/`; los controladores REST y servicios de aplicación están en `backend/src/main/java/app/donaburger/Api.java`; el acceso a datos, entidades JPA y repositorios están en `Models.java`; PostgreSQL persiste los datos definidos en `database/database.sql`. Las capas existen por responsabilidades, aunque actualmente controladores, servicios, DTOs y manejo de errores comparten `Api.java` y no están separados en paquetes/carpeta propios.
3. **Monolito modular desplegable:** autenticación, menú, pedidos, estados y estadísticas forman parte de una sola aplicación Spring Boot y se ejecutan en un mismo proceso. Son módulos funcionales dentro del mismo backend, no microservicios desplegados de manera independiente.
4. **API REST con sincronización por polling:** el frontend usa recursos HTTP para consultar y modificar datos. Cocina actualiza su tablero periódicamente consultando la API; no hay WebSockets ni bus de eventos en la implementación actual.

### 2. Capas del backend según módulos y archivos reales

```text
Clientes web (frontend/*.html, scripts.js, styles/)
                 │ HTTP/JSON
                 ▼
┌──────────────────────────────────────────────────────────────┐
│ Presentación/API — backend/.../Api.java                     │
│ AuthController, AppController, ApiErrorHandler, DTOs, WebConfig│
├──────────────────────────────────────────────────────────────┤
│ Aplicación y reglas — backend/.../Api.java                   │
│ AuthService, AppService: permisos, menú, pedidos, stock,      │
│ turnos, estados, filtros y estadísticas                      │
├──────────────────────────────────────────────────────────────┤
│ Persistencia — backend/.../Models.java                       │
│ Entidades Usuario, Producto, Pedido, ItemPedido y repositorios│
├──────────────────────────────────────────────────────────────┤
│ Base de datos — PostgreSQL; esquema en database/database.sql │
└──────────────────────────────────────────────────────────────┘
```

`MenuDashApplication.java` inicia la aplicación Spring Boot y `application.properties` configura conexión y puerto. La configuración indica `ddl-auto=none`, por lo que el esquema SQL se mantiene aparte. La separación dibujada representa responsabilidades lógicas; en el código actual varias de ellas comparten archivo.

### 3. Monolito o microservicios

**Elegimos mantener un monolito modular porque** necesitamos que el equipo de cuatro integrantes pueda desarrollar y desplegar el sistema con sencillez, y que las operaciones relacionadas (validar catálogo, descontar stock y guardar pedido con sus ítems) se resuelvan en una misma aplicación y transacción. **Aceptamos** que un despliegue del backend agrupa todos los módulos y que el escalado es principalmente de la aplicación completa; también debemos cuidar las dependencias internas para que el monolito siga siendo mantenible.

Microservicios agregarían despliegues, comunicación de red, observabilidad y coordinación de datos entre servicios. Para el alcance y carga actuales, ese costo no aporta una ventaja suficiente. Si MenuDash creciera a múltiples restaurantes con equipos y necesidades de escalado independientes, se podría reevaluar la separación de módulos, empezando por límites de dominio claros.

### 4. Tarea candidata para eventos o serverless

Una tarea adecuada sería **enviar una notificación al cliente cuando un pedido cambie a `listo`** (por ejemplo, mensaje de WhatsApp o correo). El cambio de estado podría publicar un evento `PedidoListo` después de confirmar la transacción; un consumidor serverless procesaría el evento y contactaría al proveedor de mensajería. Esta tarea es secundaria al guardado de la comanda, puede ejecutarse de forma asíncrona y su demanda aparece de manera irregular según los pedidos.

La API debería guardar primero el cambio de estado y no depender de que el proveedor de notificaciones responda para completar esa operación. Harían falta reintentos idempotentes y registro de fallos para evitar mensajes duplicados o perdidos. **Es una propuesta futura, no una capacidad implementada:** actualmente el código cambia el estado en la API y no publica eventos ni integra mensajería/serverless.

---

## Clase 05: Frontend, camino móvil y límites de confianza

### 1. ¿El frontend es MPA o SPA?

El frontend actual es una **MPA (aplicación multipágina)**. Cada rol tiene un documento HTML independiente: `login.html`, `mostrador.html`, `cocina.html` y `admin.html`. El inicio de sesión y los cambios de rol navegan entre esos documentos mediante `window.location.href`; JavaScript actualiza dinámicamente el contenido de cada vista y consulta la API con `fetch`, pero no existe un router que convierta todo en una SPA.

### 2. Camino móvil y decisión

**Camino elegido: aplicación web responsiva en el navegador móvil.** Las cuatro páginas incluyen la etiqueta `viewport`, y el proyecto tiene estilos CSS/Sass en `frontend/styles/`. El mismo frontend puede abrirse desde un teléfono conectado a la red del servidor, sin instalar una aplicación nativa.

El árbol de decisión aplicado es: el uso desde teléfono requiere interfaz adaptable; las funciones actuales (tomar pedidos, ver comandas y administrar menú) no dependen de capacidades nativas como Bluetooth, cámara especializada o trabajo offline; por tanto, se conserva el frontend web responsivo. Esto reduce costo de desarrollo y permite compartir una sola implementación con escritorio. La prioridad de rendimiento y sincronización de clase 3 se atiende con consultas periódicas a la API; el polling de Cocina actualiza aproximadamente cada 3.5 segundos, con el costo de tráfico repetido y esa latencia de actualización.

Una PWA instalable podría evaluarse luego si la instalación aporta valor. No se encontró manifiesto, service worker ni estrategia de caché/offline en el repositorio, así que no se presenta como capacidad actual. Tampoco hay una app nativa o híbrida implementada.

### 3. Vista de frontend, backend y datos con tecnologías reales

```text
┌─────────────────────────────────────────────────────────────┐
│ Navegador de escritorio o móvil                             │
│ frontend/{login,mostrador,cocina,admin}.html                │
│ frontend/scripts.js + frontend/styles/{styles.css,scss}      │
│ HTML + CSS/Sass + JavaScript; sesión en sessionStorage       │
└──────────────────────────┬──────────────────────────────────┘
                           │ HTTP/JSON, API REST, Bearer token
                           ▼
┌─────────────────────────────────────────────────────────────┐
│ Backend: Java 17+ / Spring Boot 3 / Maven / Tomcat embebido  │
│ backend/src/main/java/app/donaburger/                       │
│ Api.java: controladores, servicios, validación y reglas      │
│ Models.java: entidades JPA y repositorios                   │
│ Puerto configurado: 8080                                    │
└──────────────────────────┬──────────────────────────────────┘
                           │ Spring Data JPA / Hibernate / JDBC
                           ▼
┌─────────────────────────────────────────────────────────────┐
│ PostgreSQL                                                   │
│ esquema en database/database.sql; configuración de conexión │
│ en backend/src/main/resources/application.properties        │
└─────────────────────────────────────────────────────────────┘
```

El diagrama representa la implementación documentada en el repositorio. La base configurada por defecto es local (`localhost:5432/donaburger_db`); no se afirma que ya esté desplegada en la nube.

### 4. Tres cosas que el backend no debe asumir sobre el cliente

1. **Que el precio, el total o el turno enviados por el navegador son correctos.** Un cliente puede modificarlos. El backend debe resolver productos y precios desde la base de datos, calcular el total y asignar el turno en el servidor. El código ya recibe IDs y cantidades y realiza esos cálculos en `AppService`.
2. **Que el usuario está autenticado o tiene permiso porque la interfaz lo muestra.** El navegador puede llamar la API directamente sin pasar por los botones de la pantalla. Cada endpoint protegido debe validar el token y el rol en el servidor; la ocultación de controles en frontend solo mejora la interfaz. La API valida Bearer token y comprueba roles para las operaciones.
3. **Que los datos recibidos son válidos, disponibles o no se repiten.** El backend debe validar campos, cantidades, estados permitidos y existencia/stock del producto, además de proteger las operaciones concurrentes. No debe confiar en validaciones HTML/JavaScript ni en que las solicitudes lleguen una sola vez. La API usa DTOs con Bean Validation y reglas de servicio; los productos se bloquean durante la venta para evitar stock negativo.
