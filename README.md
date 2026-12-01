<div align="center">

<img src="docs/icon.png" width="112" alt="Icono de UscBrowser">

# UscBrowser para Android

[English](README.en.md) · **Español**

**Un navegador que bloquea anuncios, sigue sonando con la pantalla apagada y se maneja desde el auto.**

[![Descargar APK](https://img.shields.io/badge/Descargar-APK-3d7bff?style=for-the-badge&logo=android&logoColor=white)](https://github.com/A-Uscanga/uscBrowser-android/releases/latest)
[![Descargas del APK](https://img.shields.io/github/downloads/A-Uscanga/uscBrowser-android/total?style=for-the-badge&label=Descargas&color=2ea44f)](https://github.com/A-Uscanga/uscBrowser-android/releases)

Android 8.0 o superior · Kotlin + Jetpack Compose · Licencia MIT

</div>

---

<p align="center">
  <img src="docs/screenshots/inicio.png" width="30%" alt="Pantalla de inicio con reloj, búsqueda y accesos directos">
  <img src="docs/screenshots/reproductor.png" width="30%" alt="Video con reproductor flotante y visualizador de audio">
  <img src="docs/screenshots/bloqueo.png" width="30%" alt="Página de prueba con anuncios y rastreadores bloqueados">
</p>

## 🛡️ Anuncios y rastreadores fuera

- **Bloqueo en la red:** las solicitudes de publicidad y analítica se cortan antes de salir del teléfono. Menos datos, menos batería, páginas más limpias.
- **Listas comunitarias que se actualizan solas:** EasyList, EasyPrivacy, uBlock Origin y Brave, además de reglas integradas que funcionan desde el primer arranque.
- **Limpieza visual:** los huecos de anuncios desaparecen en lugar de quedar en blanco.
- **Video sin interrupciones:** en los reproductores compatibles, los anuncios se retiran de los datos **antes** de que el reproductor los pida.
- **Control total:** escudos por pestaña y por sitio, con el contador de lo bloqueado en cada página.

## 🎧 Un reproductor que no se rinde

| | |
|---|---|
| **Segundo plano** | La música y el video siguen con la pantalla apagada, en otra app o en otra pestaña. |
| **Reproductor flotante** | Portada, título, barra de avance y botones grandes, estés donde estés. |
| **Notificación y bloqueo** | Anterior, reproducir y siguiente desde la barra de notificaciones y la pantalla de bloqueo. |
| **Auto y Bluetooth** | Integración con Android Auto y controles del volante, con portada y accesos directos. |
| **Aleatorio y repetir** | Botones en el auto para mezclar la lista o repetir la lista o la canción, en sitios compatibles. |
| **Sin pausas molestas** | Responde solo al aviso de «¿sigues ahí?» y recupera el sonido cuando una página arranca silenciada. |
| **Visualizador** | Espectro de audio que reacciona a la música, con su botón para cerrarlo. |
| **Pantalla completa** | Video HTML5 a pantalla completa en horizontal. |

## 🔋 Pensado para la batería

Una pestaña solo trabaja cuando se ve o cuando suena. Las demás se duermen, y si nada está sonando en segundo plano, la app detiene temporizadores y consultas hasta que vuelvas o pulses un control (también desde el auto).

Consumo medido en un Philips S8325 con Android 16, en porcentaje de un núcleo de CPU (versión de depuración, antes y después de las optimizaciones):

| Situación en segundo plano | Antes | Ahora |
|---|---:|---:|
| Música en pausa | 7.1 % | **1.2 – 2.2 %** |
| Página animada sin audio | 2.0 % | **0.1 %** |
| Reproduciendo | 35.5 % | **31.2 %** |

Son mediciones de uso de CPU, no de miliamperios-hora; las cifras cambian según el teléfono y el sitio.

## 🧭 Y todo lo que esperas de un navegador

<p align="center">
  <img src="docs/screenshots/menu.png" width="30%" alt="Menú del navegador">
  <img src="docs/screenshots/temas.png" width="30%" alt="Catorce temas y pantalla Acerca de">
</p>

- Pestañas, ventanas emergentes como pestañas y sesión restaurada al volver a abrir.
- Pestañas privadas con cookies y datos aparte, que se borran al cerrarlas.
- Inicio con reloj, accesos directos propios y búsqueda por texto o por voz.
- Sugerencias al escribir, historial y marcadores.
- Barra lateral con sitios fijados.
- **14 temas** y barra superior que se oculta para ver más página.
- Cambio de User-Agent y opción de usarlo como navegador predeterminado.

## 📲 Instalación

1. Descarga el APK de la [última versión](https://github.com/A-Uscanga/uscBrowser-android/releases/latest).
2. Ábrelo en tu teléfono y permite instalar desde esa fuente cuando Android lo pida.
3. Para que el sistema no la cierre mientras reproduce: *Ajustes → Apps → UscBrowser → Batería → Sin restricciones*.
4. **Android Auto:** las apps instaladas fuera de Google Play solo aparecen si activas *Fuentes desconocidas* en los ajustes de desarrollador de Android Auto.

Cada versión publica la huella SHA-256 del APK para que puedas comprobar la descarga.

## 🛠️ Compilar

Requiere JDK 17 y Android SDK 35.

```bash
./gradlew :app:assembleDebug                      # APK de depuración
./gradlew testDebugUnitTest                       # pruebas
./gradlew :app:assembleRelease                    # APK optimizado
```

Para firmar la versión *release*, crea `keystore.properties` en la raíz (no se sube al repositorio):

```properties
storeFile=/ruta/a/tu-clave.jks
storePassword=...
keyAlias=...
keyPassword=...
```

### Estructura

```
app/                  actividad principal y navegación
core/                 tema y preferencias
feature/browser/      pestañas, WebView, reproductor, ahorro de batería
feature/adblock/      motor de filtros y listas
feature/visualizer/   visualizador de audio
feature/settings/     ajustes
```

## ⚠️ Limitaciones

- Las funciones del reproductor dependen de cómo esté hecha cada página; si un sitio cambia, algún control puede dejar de funcionar hasta actualizar la app.
- El visualizador no funciona en sitios que restringen el análisis de su audio.
- Probado en un Philips S8325 con Android 16.

Proyecto independiente, sin relación con ningún sitio web ni servicio. Úsalo respetando los términos de los sitios que visites.

## 👤 Autor y licencia

**J.Uscanga** · Código bajo licencia [MIT](LICENSE).

- Las listas de filtros se descargan al usar la app y pertenecen a sus autores, con sus propias licencias.
- Usa bibliotecas de AndroidX, Hilt, Kotlin Coroutines y Coil (Apache 2.0).
- El video de las capturas es *Big Buck Bunny*, © Blender Foundation, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/).
