# Correo de las cuentas en producción (Render)

Configuración del envío de los correos de las cuentas en producción (TEC-16, Jira RHE-88). Son cinco correos:

- activación (MEJ-01);
- restablecimiento de contraseña (MEJ-01);
- confirmación del correo nuevo (MEJ-02);
- aviso al correo anterior (MEJ-02);
- reenvío de invitación.

## Por qué una API HTTP

En desarrollo los correos salen por SMTP a Mailpit (`localhost:1025`). En Render no se cuenta con conexiones SMTP salientes: los servicios del plan gratuito no pueden abrir los puertos SMTP (25, 465 y 587). Por eso en producción los correos salen por la **API HTTP de Resend**: `POST https://api.resend.com/emails` por HTTPS (443). La restricción está verificada en la documentación de Render (TEC-07, 21/12/2026), y los dos Blueprints (`render.yaml` y `render.demo.yaml`) fijan `MAIL_TRANSPORT=api` ([render.md](render.md)).

El backend elige el transporte con `MAIL_TRANSPORT`:

| `MAIL_TRANSPORT` | Adaptador | Uso |
|---|---|---|
| vacío o `smtp` | `SmtpMailGateway` (`JavaMailSender`, `MAIL_HOST`/`MAIL_PORT`) | Desarrollo con Mailpit y pruebas |
| `api` | `ResendApiMailGateway` (API de Resend, cabecera `Authorization: Bearer`) | Producción en Render |

Cualquier otro valor, o `api` sin `RESEND_API_KEY`, impide que la aplicación arranque. El contenido de los correos es el mismo con los dos transportes: `AccountMailer` arma el mensaje (texto y HTML) y el adaptador solo lo entrega.

## Variables de entorno en Render

Las declara el Blueprint de cada entorno (`render.yaml` y `render.demo.yaml`, TEC-07). Los secretos van con `sync: false`: Render los pide al crear el Blueprint y nunca se escriben en el repositorio.

| Variable | Valor |
|---|---|
| `MAIL_TRANSPORT` | `api` (fijo en los dos Blueprints) |
| `RESEND_API_KEY` | La clave de la API de Resend (ver más abajo). Es un secreto (`sync: false`). |
| `MAIL_FROM` | El remitente, de un **dominio propio verificado en Resend**, `no-reply@rehabeliteec.com` (`sync: false`; ver "Remitente"). |
| `APP_FRONTEND_URL` | La URL pública del frontend de cada entorno (fija en su Blueprint): los enlaces de los correos apuntan a sus páginas `/activar-cuenta`, `/restablecer-contrasena`, `/confirmar-correo` y `/consentimiento`. |

Con `MAIL_TRANSPORT=api` no hacen falta `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME` ni `MAIL_PASSWORD`.

La dirección de la API y los tiempos de espera tienen valores por defecto en `application.yml` y no son variables de entorno:

| Propiedad | Valor por defecto |
|---|---|
| `app.mail.resend.base-url` | `https://api.resend.com` |
| `app.mail.resend.connect-timeout` | `5s` |
| `app.mail.resend.read-timeout` | `10s` |

## Configuración en Resend

El proveedor es [Resend](https://resend.com) desde el 22/12/2026 (TEC-07). Reemplaza a Brevo, que rechazó la cuenta del proyecto. El plan gratuito incluye 3000 correos al mes, 100 al día y 3 dominios, y guarda cada correo 30 días. El cupo diario termina a medianoche UTC (19:00 en Quito).

1. **Dominio.** En **Domains → Add Domain**, agregar `rehabeliteec.com` en la región `us-east-1`, sin seguimiento de aperturas ni de clics (**Click tracking** reescribiría los enlaces de los correos) y sin recepción de correos.
2. **DNS.** Publicar en Cloudflare (**DNS → Registros**) los registros que muestra Resend, copiados de su panel, con los CNAME en **"Solo DNS"**:
   - **DKIM:** TXT en `resend._domainkey`. Firma cada mensaje con el dominio.
   - **SPF y ruta de retorno:** los CNAME `send` y `rsend`. No hace falta un SPF en la raíz del dominio.
   - **DMARC:** un TXT en `_dmarc`, uno solo por dominio. Empezar en observación, `v=DMARC1; p=none;`, y después de unas semanas sin fallos subir a `p=quarantine`.
3. **Verificar** en Resend hasta que el dominio aparezca como **Verified** (de minutos a 72 horas).
4. **Clave de la API.** En **API Keys → Create API Key**, una por entorno (`render-pruebas`, `render-demo`), con permiso **Sending access** y limitada a `rehabeliteec.com`. Resend la muestra una sola vez: guardarla en el gestor de contraseñas y cargarla en `RESEND_API_KEY` de Render.

Los dos entornos comparten la cuenta de Resend y su cupo.

## Remitente (D139)

El dominio propio es `rehabeliteec.com`, registrado en Cloudflare el 22/12/2026 y verificado en Resend el mismo día. El remitente es `no-reply@rehabeliteec.com` y el backend siempre envía con el nombre "Rehab Elite". Resend no pide registrar la dirección: basta con que su dominio esté verificado.

**`MAIL_FROM` no puede ser de gmail.com, outlook.com ni de otro proveedor de correo público.** Resend rechaza (403) un remitente cuyo dominio no está verificado en la cuenta. Por eso hace falta un dominio propio que la clínica controle.

Sin correo no se puede activar ninguna cuenta, salvo la dirección inicial, que ya nace activa.

## Cambiar de proveedor en un entorno desplegado

Render pide las variables `sync: false` solo al crear el Blueprint, no al actualizarlo. Por eso `RESEND_API_KEY` se agrega a mano (**Environment → Save only**) **antes** de desplegar una versión que la exige: sin ella la aplicación no arranca, y Render mantiene la versión anterior. Las claves de un proveedor anterior se quitan de Render después de comprobar un envío real.

## Comportamiento ante errores

| Respuesta de Resend | Efecto |
|---|---|
| 2xx | Correo aceptado |
| 4xx (clave inválida, dominio sin verificar, datos rechazados, cupo agotado), 5xx, tiempo de espera agotado, sin conexión | `MailSendException`, el mismo error que un servidor SMTP caído |

Así, cada correo conserva el comportamiento de MEJ-01 y MEJ-02:

- **Activación, invitación, reenvío y enlace al correo nuevo:** 503 "No se pudo enviar el correo de activación. Intente nuevamente en unos minutos." (o el mensaje del enlace de confirmación). No se crea ni cambia nada.
- **Restablecimiento de contraseña y aviso al correo anterior:** salen después del commit, en otro hilo. Un fallo solo queda en el log; la respuesta al usuario no cambia.

## Privacidad (LOPDP)

- **Lo que recibe Resend:** solo los correos de las cuentas. Cada uno lleva el correo y el nombre del destinatario, el asunto y el texto con el enlace. **Nunca** lleva datos clínicos.
- **Los logs del backend:** nunca escriben el destinatario, el asunto, el contenido, el token ni la respuesta de Resend, que puede repetir la dirección. Solo el código HTTP (`Resend API rejected the account email status=401`) o el tipo del fallo de red (`Resend API not reachable cause=java.net.http.HttpTimeoutException`).
- **Resend es un encargado del tratamiento:** guarda los correos enviados, con su contenido, en Estados Unidos (**Emails**, 30 días en el plan gratuito). El contenido incluye el enlace, que es de un solo uso y vence en 1 hora (restablecimiento) o 48 horas (activación y confirmación), y el código de consentimiento, que vence en 10 minutos. Debe constar en la documentación de protección de datos del proyecto.

## Comprobación después del despliegue

1. **Arranque.** El log muestra `Account emails transport=API`. Si falta `RESEND_API_KEY`, la aplicación no arranca y el log dice `MAIL_TRANSPORT=api needs RESEND_API_KEY`.
2. **Envío real.** Desde `/olvide-contrasena`, pedir el restablecimiento de una cuenta de prueba con un correo propio.
3. **Recepción.** El correo llega con el remitente "Rehab Elite <`MAIL_FROM`>" y el enlace a `APP_FRONTEND_URL`. En **Emails** de Resend aparece como **Delivered**.
4. **Autenticación.** En el mensaje recibido, "Mostrar original" (Gmail) debe decir `SPF: PASS`, `DKIM: PASS` y `DMARC: PASS`.
5. **Fallos.** Según el código del log: `401`, la clave es incorrecta o fue borrada; `403`, el dominio de `MAIL_FROM` no está verificado o la clave está limitada a otro dominio; `422`, datos rechazados; `429`, se agotó el cupo diario o mensual, o hubo demasiadas peticiones por segundo.

## Desarrollo y pruebas

- **Desarrollo:** sin `MAIL_TRANSPORT` (o vacío), los correos van a Mailpit (`docker compose --profile dev up -d mailpit`, interfaz en `http://localhost:8025`). El perfil `full` de `docker-compose.yml` fija `MAIL_TRANSPORT=smtp`, así que la pila local nunca envía correos reales aunque `.env` diga `api`.
- **Pruebas:** nunca llaman a Resend.
  - `ResendApiMailGatewayTests` usa un servidor HTTP local del JDK (`com.sun.net.httpserver.HttpServer`) para el envío correcto, los errores 4xx y 5xx, el tiempo de espera y el host inalcanzable.
  - `AccountLinkSenderApiTransportTests` comprueba que un fallo de la API da el mismo 503 que el SMTP.
  - `MailGatewayConfigTests` comprueba la elección del adaptador.
  - Las pruebas de integración siguen con `RecordingMailSender` (transporte SMTP).
