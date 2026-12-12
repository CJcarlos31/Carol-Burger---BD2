# Publicar Doña Burger en internet

| Parte | Servicio | Archivo de configuración |
|---|---|---|
| Base de datos PostgreSQL | [Neon](https://neon.tech) | `database/database.sql`, `database/data.sql` |
| Servidor Java | [Render](https://render.com) | `render.yaml`, `backend/Dockerfile` |
| Páginas web | [Vercel](https://vercel.com) | `frontend/vercel.json` |

Antes de empezar, estos cambios deben estar subidos a GitHub. Puedes crear las tres cuentas entrando con GitHub.

## 1. Base de datos en Neon

1. Crea un proyecto nuevo.
2. Abre **SQL Editor**, pega el contenido de `database/database.sql` y ejecútalo.
3. Haz lo mismo con `database/data.sql` (una sola vez: si lo repites, el menú se duplica).
4. Cambia los PIN, porque la página será pública. Reemplaza los valores y ejecuta:

   ```sql
   UPDATE usuarios SET pin = 'PIN_MESERO' WHERE rol = 'mostrador';
   UPDATE usuarios SET pin = 'PIN_COCINA' WHERE rol = 'cocina';
   UPDATE usuarios SET pin = 'PIN_ADMIN'  WHERE rol = 'admin';
   ```

   Cada PIN puede tener hasta 6 caracteres. No los guardes en el repositorio.
5. En **Connect**, anota el servidor (host), el nombre de la base, el usuario y la contraseña.

## 2. Servidor en Render

1. Elige **New > Blueprint** y conecta el repositorio `CJcarlos31/Carol-Burger---BD2`.
2. Render pedirá tres variables:

   | Variable | Valor |
   |---|---|
   | `DB_URL` | `jdbc:postgresql://HOST/BASE?sslmode=require` (con el host y la base de Neon) |
   | `DB_USER` | usuario de Neon |
   | `DB_PASSWORD` | contraseña de Neon |

3. Espera a que termine el despliegue y copia la dirección del servicio, por ejemplo `https://donaburger-api.onrender.com`.

## 3. Conectar las páginas con el servidor

Si la dirección de Render **no** es `https://donaburger-api.onrender.com`, cámbiala en `frontend/vercel.json` y sube el cambio a GitHub.

## 4. Páginas en Vercel

1. Elige **Add New > Project** e importa el mismo repositorio.
2. En **Root Directory** selecciona `frontend`.
3. En **Framework Preset** deja **Other**, sin comando de compilación.
4. Pulsa **Deploy**. La dirección que te da Vercel es la que abrirás en los tres equipos.

## 5. Instalar en los celulares

- **Android (Chrome):** abre la dirección, menú ⋮ > **Instalar app** o **Agregar a pantalla principal**.
- **iPhone (Safari):** abre la dirección, botón **Compartir** > **Agregar a inicio**.

## Actualizar una base de datos ya publicada

Cuando cambie la estructura de las tablas (por ejemplo, precios decimales o productos activos/desactivados), hay que actualizar Neon **antes** de publicar el código nuevo:

1. En el SQL Editor de Neon, pega el contenido actualizado de `database/database.sql` y ejecútalo. Es seguro repetirlo: no borra pedidos ni productos, y solo cambia lo que falta.
2. **No** vuelvas a ejecutar `database/data.sql`: duplicaría el menú.
3. Sube el código a GitHub. Render y Vercel se actualizan solos.

Entre el paso 1 y el 3 la página puede fallar unos minutos, así que no lo hagas durante una demostración.

## El día de la demostración

- El plan gratuito de Render apaga el servidor cuando nadie lo usa. Abre la página unos minutos antes e inicia sesión para despertarlo.
- Computador: entra como **Cocina**. Primer celular: **Mesero**. Segundo celular: **Administrador**.
- Si el servidor se reinicia, hay que iniciar sesión de nuevo.
- Haz un pedido de prueba completo antes de presentar.
