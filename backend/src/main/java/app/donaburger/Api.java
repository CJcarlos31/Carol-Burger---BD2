package app.donaburger;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/* Los DTOs definen el contrato HTTP sin exponer las entidades JPA. */
record LoginRequest(@NotBlank String rol, @NotBlank String pin) {}
record LoginResponse(String rol, String token, OffsetDateTime vence) {}
record SessionResponse(String rol, OffsetDateTime vence) {}
record MenuRequest(
        @NotBlank(message = "Escribe el nombre del producto") String nombre,
        @NotNull(message = "Escribe un precio") @PositiveOrZero(message = "El precio no puede ser negativo") Integer precio,
        @NotNull(message = "Indica el stock disponible") @PositiveOrZero(message = "El stock no puede ser negativo") Integer stock,
        String emo,
        @NotBlank(message = "Selecciona un tipo de producto") String tipo) {}
record ItemRequest(
        @NotNull(message = "Selecciona un producto") Long id_prod,
        @NotNull(message = "Indica la cantidad") @Positive(message = "La cantidad debe ser mayor que cero") Integer cant,
        List<String> notas) {}
record PedidoRequest(
        @NotBlank(message = "Escribe el destino del pedido") String destino,
        @NotEmpty(message = "Agrega al menos un producto") List<@Valid ItemRequest> items) {}
record CotizarRequest(@NotEmpty(message = "Agrega al menos un producto") List<@Valid ItemRequest> items) {}
record EstadoRequest(@NotBlank(message = "Indica el estado") String estado) {}
record GrupoCambios(String titulo, String emo, List<String> tipos, List<String> opciones) {}
record CotizacionItem(Long id_prod, String nombre, Integer precio, Integer cant, List<String> notas) {}
record CotizacionResponse(Integer total, List<CotizacionItem> items) {}
record EstadisticasResponse(Long ventas, Long entregados, Double promedio, String masVendido) {}

/* Devuelve los errores esperados de la API con un mensaje JSON uniforme. */
@RestControllerAdvice
class ApiErrorHandler {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> handle(ResponseStatusException exception) {
        String message = Optional.ofNullable(exception.getReason()).orElse("Solicitud inválida");
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message", message));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, String>> handleValidation(MethodArgumentNotValidException exception) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getDefaultMessage())
                .findFirst()
                .orElse("Revisa los datos enviados");
        return ResponseEntity.badRequest().body(Map.of("message", message));
    }
}

@Service
class AuthService {
    private static final Set<String> ROLES = Set.of("mostrador", "cocina", "admin");
    private static final long SESSION_HOURS = 8;
    private final UsuarioRepo usuarios;
    private final Map<String, SesionActiva> sesiones = new ConcurrentHashMap<>();

    private record SesionActiva(String rol, OffsetDateTime vence) {}

    AuthService(UsuarioRepo usuarios) {
        this.usuarios = usuarios;
    }

    LoginResponse login(LoginRequest request) {
        if (!ROLES.contains(request.rol())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Rol inválido");
        }

        Usuario usuario = usuarios.findByRolAndPinAndActivoTrue(request.rol(), request.pin())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "PIN incorrecto"));

        OffsetDateTime ahora = OffsetDateTime.now(ZoneOffset.UTC);
        sesiones.entrySet().removeIf(entrada -> !entrada.getValue().vence().isAfter(ahora));
        OffsetDateTime vence = ahora.plusHours(SESSION_HOURS);
        String token = java.util.UUID.randomUUID().toString();
        sesiones.put(token, new SesionActiva(usuario.rol, vence));
        return new LoginResponse(usuario.rol, token, vence);
    }

    SessionResponse validarSesion(String authorization) {
        SesionActiva sesion = buscarSesion(authorization);
        return new SessionResponse(sesion.rol(), sesion.vence());
    }

    String validarToken(String authorization) {
        return buscarSesion(authorization).rol();
    }

    void cerrarSesion(String authorization) {
        sesiones.remove(extraerToken(authorization));
    }

    private SesionActiva buscarSesion(String authorization) {
        String token = extraerToken(authorization);
        SesionActiva sesion = sesiones.get(token);
        if (sesion == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "La sesión no existe o ya fue cerrada");
        }
        if (!sesion.vence().isAfter(OffsetDateTime.now(ZoneOffset.UTC))) {
            sesiones.remove(token, sesion);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "La sesión expiró; inicia sesión de nuevo");
        }
        return sesion;
    }

    private String extraerToken(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Falta un token de sesión válido");
        }
        String token = authorization.substring("Bearer ".length()).trim();
        if (token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Falta un token de sesión válido");
        }
        return token;
    }
}

@RestController
@RequestMapping("/api/auth")
class AuthController {
    private final AuthService authService;

    AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @GetMapping("/session")
    SessionResponse session(@RequestHeader("Authorization") String authorization) {
        return authService.validarSesion(authorization);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@RequestHeader("Authorization") String authorization) {
        authService.cerrarSesion(authorization);
    }
}

@Service
class AppService {
    private static final ZoneId RESTAURANT_ZONE = ZoneId.of("America/Bogota");
    private static final String NOTA_SIN_VEGETALES = "Sin nada de vegetales";
    private static final Set<String> NOTAS_VEGETALES = Set.of(
            "Sin cebolla", "Sin tomate", "Sin lechuga", "Sin pepinillos");
    private static final List<GrupoCambios> GRUPOS_CAMBIOS = List.of(
            new GrupoCambios("Quitar", "🚫", List.of("hamburguesa", "plato"), List.of(
                    "Sin cebolla", "Sin tomate", "Sin lechuga", "Sin pepinillos",
                    "Sin salsas", "Sin queso", "Sin sal", NOTA_SIN_VEGETALES)),
            new GrupoCambios("Agregar", "➕", List.of("hamburguesa", "plato"), List.of(
                    "Extra queso", "Extra carne", "Extra tocineta", "Salsas aparte", "Extra salsas")),
            new GrupoCambios("Cómo prepararla", "👩‍🍳", List.of("hamburguesa", "plato"), List.of(
                    "Partida a la mitad", "Bien asada", "Término medio", "Sin tostar el pan", "Empacada aparte")),
            new GrupoCambios("Cómo servirla", "🥤", List.of("bebida"), List.of(
                    "Sin hielo", "Con hielo", "Bien fría", "Sin pitillo")));
    private static final Set<String> MENU_TYPES = Set.of("hamburguesa", "plato", "bebida");
    private static final List<String> MENU_TYPE_OPTIONS = List.of("hamburguesa", "plato", "bebida");
    private static final Set<String> ORDER_STATES = Set.of("cocinando", "listo", "entregado", "cancelado");

    private final MenuRepo menu;
    private final PedidoRepo pedidos;

    AppService(MenuRepo menu, PedidoRepo pedidos) {
        this.menu = menu;
        this.pedidos = pedidos;
    }

    List<Producto> listarMenu() {
        return menu.findByEliminadoFalseOrderByIdAsc();
    }

    List<String> listarTiposMenu() {
        return MENU_TYPE_OPTIONS;
    }

    List<GrupoCambios> listarCambios() {
        return GRUPOS_CAMBIOS;
    }

    List<String> listarDestinosRapidos() {
        return List.of("Para llevar", "Domicilio", "Come aquí");
    }

    Producto guardarProducto(Long id, MenuRequest request) {
        if (!MENU_TYPES.contains(request.tipo())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de producto inválido");
        }

        Producto producto = id == null
                ? new Producto()
                : menu.findById(id).orElseThrow(() -> notFound("Producto no encontrado"));

        producto.nombre = request.nombre().trim();
        producto.precio = request.precio();
        producto.stock = request.stock();
        producto.emo = request.emo() == null || request.emo().isBlank() ? "🍽️" : request.emo().trim();
        producto.tipo = request.tipo();
        producto.actualizado = OffsetDateTime.now();
        return menu.save(producto);
    }

    void eliminarProducto(Long id) {
        Producto producto = menu.findById(id).orElseThrow(() -> notFound("Producto no encontrado"));
        producto.eliminado = true;
        producto.actualizado = OffsetDateTime.now();
        menu.save(producto);
    }

    List<Pedido> listarPedidos(String estado, boolean hoy, LocalDate desde, LocalDate hasta) {
        if (hoy && (desde != null || hasta != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Usa hoy o un rango de fechas, no ambos");
        }
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha inicial no puede ser posterior a la fecha final");
        }

        OffsetDateTime inicio = hoy
                ? LocalDate.now(RESTAURANT_ZONE).atStartOfDay(RESTAURANT_ZONE).toOffsetDateTime()
                : desde == null ? null : desde.atStartOfDay(RESTAURANT_ZONE).toOffsetDateTime();
        OffsetDateTime finExclusivo = hoy
                ? inicio.plusDays(1)
                : hasta == null ? null : hasta.plusDays(1).atStartOfDay(RESTAURANT_ZONE).toOffsetDateTime();

        List<String> estadosSolicitados = estado == null || estado.isBlank()
                ? new ArrayList<>(ORDER_STATES)
                : java.util.Arrays.stream(estado.split(","))
                        .map(String::trim)
                        .toList();
        if (estadosSolicitados.isEmpty() || !ORDER_STATES.containsAll(estadosSolicitados)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Filtro de estado inválido");
        }

        return pedidos.buscarHistorial(inicio != null, inicio, finExclusivo != null, finExclusivo, estadosSolicitados);
    }

    /** Cotiza con precios consultados en PostgreSQL; el navegador nunca envía precios. */
    @Transactional(readOnly = true)
    CotizacionResponse cotizar(List<ItemRequest> itemsSolicitados) {
        Map<Long, Integer> cantidades = totalizarCantidades(itemsSolicitados);
        Map<Long, Producto> productos = new java.util.HashMap<>();
        for (Map.Entry<Long, Integer> entrada : cantidades.entrySet()) {
            Producto producto = productoDisponible(entrada.getKey());
            validarStock(producto, entrada.getValue());
            productos.put(producto.id, producto);
        }

        List<CotizacionItem> itemsCotizados = new ArrayList<>();
        int total = 0;

        for (ItemRequest solicitado : itemsSolicitados) {
            Producto producto = productos.get(solicitado.id_prod());
            List<String> notas = normalizarNotas(producto.tipo, solicitado.notas());
            total = Math.addExact(total, Math.multiplyExact(producto.precio, solicitado.cant()));
            itemsCotizados.add(new CotizacionItem(
                    producto.id, producto.nombre, producto.precio, solicitado.cant(), notas));
        }
        return new CotizacionResponse(total, itemsCotizados);
    }

    /** Crea el pedido y sus productos en una transacción con precios y turno calculados en Java. */
    @Transactional
    Pedido crearPedido(PedidoRequest request) {
        // Bloquea en orden de ID para que dos pedidos simultáneos no vendan las mismas unidades.
        Map<Long, Integer> cantidades = totalizarCantidades(request.items());
        Map<Long, Producto> productosBloqueados = new java.util.HashMap<>();
        for (Map.Entry<Long, Integer> entrada : cantidades.entrySet()) {
            Producto producto = menu.bloquearPorId(entrada.getKey())
                    .filter(actual -> !actual.eliminado)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.CONFLICT, "Un producto del pedido ya no está disponible"));
            validarStock(producto, entrada.getValue());
            productosBloqueados.put(producto.id, producto);
        }

        CotizacionResponse cotizacion = cotizar(request.items());

        // Se descuenta solo después de validar todas las líneas; si algo falla, la transacción revierte.
        OffsetDateTime ahora = OffsetDateTime.now(RESTAURANT_ZONE);
        for (Map.Entry<Long, Integer> entrada : cantidades.entrySet()) {
            Producto producto = productosBloqueados.get(entrada.getKey());
            producto.stock -= entrada.getValue();
            producto.actualizado = ahora;
        }
        menu.saveAll(productosBloqueados.values());

        // Bloquea una fila estable para que dos solicitudes no reciban el mismo turno.
        if (pedidos.bloquearTurno().isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR, "Falta el usuario admin semilla para asignar turnos");
        }
        LocalDate hoy = LocalDate.now(RESTAURANT_ZONE);
        int siguienteTurno = pedidos.maxTurnoHoy(java.sql.Date.valueOf(hoy)) + 1;

        Pedido pedido = new Pedido();
        pedido.turno = siguienteTurno;
        pedido.destino = request.destino().trim();
        pedido.estado = "cocinando";
        pedido.total = cotizacion.total();
        pedido.creado = OffsetDateTime.now(RESTAURANT_ZONE);
        pedido.actualizado = pedido.creado;

        for (CotizacionItem cotizado : cotizacion.items()) {
            ItemPedido item = new ItemPedido();
            item.pedido = pedido;
            item.idProd = cotizado.id_prod();
            item.nombre = cotizado.nombre();
            item.precio = cotizado.precio();
            item.cant = cotizado.cant();
            item.notas = cotizado.notas().toArray(String[]::new);
            pedido.items_pedido.add(item);
        }
        return pedidos.save(pedido);
    }

    /** Valida aquí las transiciones por rol; la solicitud del cliente no autoriza cambios. */
    @Transactional
    Pedido cambiarEstado(Long id, String estadoNuevo, String rol) {
        if (!ORDER_STATES.contains(estadoNuevo)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado inválido");
        }
        Pedido pedido = pedidos.findById(id).orElseThrow(() -> notFound("Pedido no encontrado"));
        boolean permitido = switch (rol) {
            case "admin" -> true;
            case "cocina" -> (pedido.estado.equals("cocinando") && estadoNuevo.equals("listo"))
                    || (pedido.estado.equals("listo") && estadoNuevo.equals("cocinando"));
            case "mostrador" -> (pedido.estado.equals("listo") && estadoNuevo.equals("entregado"))
                    || (Set.of("cocinando", "listo").contains(pedido.estado) && estadoNuevo.equals("cancelado"));
            default -> false;
        };

        if (!permitido) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Transición no permitida para el rol");
        }

        if (!pedido.estado.equals(estadoNuevo)) {
            if (!pedido.estado.equals("cancelado") && estadoNuevo.equals("cancelado")) {
                devolverStock(pedido);
            } else if (pedido.estado.equals("cancelado") && !estadoNuevo.equals("cancelado")) {
                reservarStock(pedido);
            }
        }
        pedido.estado = estadoNuevo;
        pedido.actualizado = OffsetDateTime.now(RESTAURANT_ZONE);
        return pedidos.save(pedido);
    }

    /** Calcula las métricas del día usando consultas JPA y la zona horaria del restaurante. */
    @Transactional(readOnly = true)
    EstadisticasResponse obtenerEstadisticas() {
        OffsetDateTime inicio = LocalDate.now(RESTAURANT_ZONE)
                .atStartOfDay(RESTAURANT_ZONE)
                .toOffsetDateTime();
        OffsetDateTime fin = inicio.plusDays(1);

        ResumenVentasProjection resumen = pedidos.resumirVentasEntregadas(inicio, fin);
        String masVendido = pedidos.productosMasVendidosEntregados(inicio, fin)
                .stream()
                .findFirst()
                .orElse("Sin ventas");

        return new EstadisticasResponse(
                resumen.getVentas(),
                resumen.getEntregados(),
                resumen.getPromedio(),
                masVendido);
    }

    /** Suma artículos repetidos antes de comparar contra el inventario disponible. */
    private Map<Long, Integer> totalizarCantidades(List<ItemRequest> items) {
        Map<Long, Integer> cantidades = new TreeMap<>();
        try {
            for (ItemRequest item : items) {
                cantidades.merge(item.id_prod(), item.cant(), Math::addExact);
            }
        } catch (ArithmeticException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cantidad solicitada es demasiado grande");
        }
        return cantidades;
    }

    private void validarStock(Producto producto, int cantidad) {
        if (producto.stock < cantidad) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Stock insuficiente para " + producto.nombre + ". Disponibles: " + producto.stock);
        }
    }

    /** Devuelve al inventario productos de un pedido que acaba de cancelarse. */
    private void devolverStock(Pedido pedido) {
        Map<Long, Integer> cantidades = cantidadesDePedido(pedido);
        for (Map.Entry<Long, Integer> entrada : cantidades.entrySet()) {
            menu.bloquearPorId(entrada.getKey()).ifPresent(producto -> {
                try {
                    producto.stock = Math.addExact(producto.stock, entrada.getValue());
                } catch (ArithmeticException exception) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "El stock supera el límite permitido");
                }
                producto.actualizado = OffsetDateTime.now(RESTAURANT_ZONE);
            });
        }
    }

    /** Reserva nuevamente las unidades si Admin reactiva un pedido cancelado. */
    private void reservarStock(Pedido pedido) {
        Map<Long, Integer> cantidades = cantidadesDePedido(pedido);
        for (Map.Entry<Long, Integer> entrada : cantidades.entrySet()) {
            Producto producto = menu.bloquearPorId(entrada.getKey())
                    .filter(actual -> !actual.eliminado)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.CONFLICT, "Un producto del pedido ya no está disponible"));
            validarStock(producto, entrada.getValue());
            producto.stock -= entrada.getValue();
            producto.actualizado = OffsetDateTime.now(RESTAURANT_ZONE);
        }
    }

    private Map<Long, Integer> cantidadesDePedido(Pedido pedido) {
        Map<Long, Integer> cantidades = new TreeMap<>();
        try {
            for (ItemPedido item : pedido.items_pedido) {
                if (item.idProd != null) {
                    cantidades.merge(item.idProd, item.cant, Math::addExact);
                }
            }
        } catch (ArithmeticException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La cantidad del pedido supera el límite permitido");
        }
        return cantidades;
    }

    private Producto productoDisponible(Long id) {
        return menu.findById(id)
                .filter(producto -> !producto.eliminado)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Producto no disponible"));
    }

    /** Acepta solo opciones del catálogo del servidor y resuelve notas incompatibles. */
    private List<String> normalizarNotas(String tipoProducto, List<String> notasRecibidas) {
        if (notasRecibidas == null || notasRecibidas.isEmpty()) {
            return List.of();
        }

        Set<String> permitidas = new LinkedHashSet<>();
        GRUPOS_CAMBIOS.stream()
                .filter(grupo -> grupo.tipos().contains(tipoProducto))
                .forEach(grupo -> permitidas.addAll(grupo.opciones()));

        LinkedHashSet<String> notasUnicas = new LinkedHashSet<>();
        for (String nota : notasRecibidas) {
            if (nota == null || !permitidas.contains(nota)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cambio no válido para este producto");
            }
            notasUnicas.add(nota);
        }

        // Si llegan notas incompatibles, prevalece la opción de vegetales seleccionada al final.
        int indiceGeneral = notasRecibidas.lastIndexOf(NOTA_SIN_VEGETALES);
        int indiceVegetal = -1;
        for (int i = 0; i < notasRecibidas.size(); i++) {
            if (NOTAS_VEGETALES.contains(notasRecibidas.get(i))) {
                indiceVegetal = i;
            }
        }
        if (indiceGeneral >= 0 && indiceVegetal >= 0) {
            if (indiceGeneral > indiceVegetal) {
                notasUnicas.removeAll(NOTAS_VEGETALES);
            } else {
                notasUnicas.remove(NOTA_SIN_VEGETALES);
            }
        }
        return List.copyOf(notasUnicas);
    }

    private ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}

@RestController
@RequestMapping("/api")
class ApiController {
    private final AppService service;
    private final AuthService authService;

    ApiController(AppService service, AuthService authService) {
        this.service = service;
        this.authService = authService;
    }

    @GetMapping("/menu")
    List<Producto> menu(@RequestHeader("Authorization") String authorization) {
        exigirRol(authorization);
        return service.listarMenu();
    }

    @GetMapping("/menu/tipos")
    List<String> tiposMenu(@RequestHeader("Authorization") String authorization) {
        exigirRol(authorization);
        return service.listarTiposMenu();
    }

    @GetMapping("/menu/cambios")
    List<GrupoCambios> cambiosPermitidos(@RequestHeader("Authorization") String authorization) {
        exigirRol(authorization);
        return service.listarCambios();
    }

    @GetMapping("/pedidos/destinos")
    List<String> destinosRapidos(@RequestHeader("Authorization") String authorization) {
        exigirRol(authorization);
        return service.listarDestinosRapidos();
    }

    /** Las métricas son información administrativa y se calculan en el servicio. */
    @GetMapping("/admin/estadisticas")
    EstadisticasResponse estadisticas(@RequestHeader("Authorization") String authorization) {
        exigirAdmin(authorization);
        return service.obtenerEstadisticas();
    }

    @PostMapping("/menu")
    Producto crearProducto(@RequestHeader("Authorization") String authorization, @Valid @RequestBody MenuRequest request) {
        exigirAdmin(authorization);
        return service.guardarProducto(null, request);
    }

    @PutMapping("/menu/{id}")
    Producto editarProducto(
            @RequestHeader("Authorization") String authorization,
            @PathVariable Long id,
            @Valid @RequestBody MenuRequest request) {
        exigirAdmin(authorization);
        return service.guardarProducto(id, request);
    }

    @DeleteMapping("/menu/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void eliminarProducto(@RequestHeader("Authorization") String authorization, @PathVariable Long id) {
        exigirAdmin(authorization);
        service.eliminarProducto(id);
    }

    @PostMapping("/pedidos/cotizar")
    CotizacionResponse cotizar(
            @RequestHeader("Authorization") String authorization,
            @Valid @RequestBody CotizarRequest request) {
        exigirRol(authorization);
        return service.cotizar(request.items());
    }

    @PostMapping("/pedidos")
    @ResponseStatus(HttpStatus.CREATED)
    Pedido crearPedido(
            @RequestHeader("Authorization") String authorization,
            @Valid @RequestBody PedidoRequest request) {
        if (!Set.of("mostrador", "admin").contains(exigirRol(authorization))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No autorizado para crear pedidos");
        }
        return service.crearPedido(request);
    }

    @GetMapping("/pedidos")
    List<Pedido> pedidos(
            @RequestHeader("Authorization") String authorization,
            @RequestParam(required = false) String estado,
            @RequestParam(defaultValue = "false") boolean hoy,
            @RequestParam(required = false) LocalDate desde,
            @RequestParam(required = false) LocalDate hasta) {
        exigirRol(authorization);
        return service.listarPedidos(estado, hoy, desde, hasta);
    }

    @PatchMapping("/pedidos/{id}/estado")
    Pedido cambiarEstado(
            @RequestHeader("Authorization") String authorization,
            @PathVariable Long id,
            @Valid @RequestBody EstadoRequest request) {
        return service.cambiarEstado(id, request.estado(), exigirRol(authorization));
    }

    private void exigirAdmin(String authorization) {
        if (!"admin".equals(exigirRol(authorization))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo admin puede gestionar el menú");
        }
    }

    private String exigirRol(String authorization) {
        return authService.validarToken(authorization);
    }
}

@org.springframework.context.annotation.Configuration
class WebConfig implements org.springframework.web.servlet.config.annotation.WebMvcConfigurer {
    @Override
    public void addCorsMappings(org.springframework.web.servlet.config.annotation.CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*");
    }
}
