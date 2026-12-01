# FarusFly 0.9.6 — Centro DJI + FarusFly

Aplicación Android para DJI Mini 2 basada en DJI Mobile SDK V4. El Centro de Vuelo reúne en la misma app funciones accesibles del controlador, cámara y sensores DJI, junto con las herramientas creativas de FarusFly.

## Centro de Vuelo DJI

Desde «CENTRO» en la pantalla de cámara se puede consultar el estado en vivo y usar controles con confirmación:

- Estado real de vuelo: modo, altura barométrica, señal GPS y brújula.
- Calibración de brújula e IMU desde DJI SDK, con avisos de seguridad y bloqueo si los motores están encendidos o el dron está volando.
- Ajuste del límite de altura y del radio máximo, con lectura del valor actual y validación de rango del SDK.
- Ajuste de altura de regreso al punto de origen.
- Actualización del punto de origen desde la posición actual del dron, solo en tierra y después de confirmar.
- Regreso al punto de origen bajo confirmación explícita.
- Importación GPX para dibujar la ruta de bicicleta, contar puntos GPS y estimar distancia antes de volar. En el Mini 2 se usa como planificación y revisión: el SDK V4 no admite misiones Waypoint en este modelo, así que FarusFly no ejecuta esa ruta como piloto automático.
- Captura de fotos a la microSD y ajustes de cámara 4K/30 o 1080p/60 cuando el firmware/cámara los admite.
- Grabación nativa de video a la microSD. El botón vertical de la pantalla principal continúa creando aparte un MP4 9:16 con audio del teléfono.

La confirmación reduce toques accidentales; el piloto sigue siendo responsable de revisar el punto de origen, altura RTH, obstáculos, espacio aéreo y estado de batería antes de cada vuelo. La app no despega automáticamente ni manda control de sticks virtuales.

## Herramientas FarusFly

- Visor DJI con recorte vertical 9:16 y alertas visuales IA de trazo fino.
- Grabación vertical de la vista previa a 720×1280, 12 fps, con audio del micrófono del teléfono.
- FarusFly Studio: simulador GPS local, perfiles de práctica para bici/moto, Reverse Reveal AI y ejemplos de trayectorias QuickShot.
- Los perfiles, gestos y vuelos del Studio permanecen en simulación y no envían comandos al dron.

## Compatibilidad y límites reales

FarusFly conserva DJI Mobile SDK V4 para el Mini 2. Algunas funciones internas de DJI Fly y del firmware no están expuestas por el SDK; por eso no se promete paridad completa ni se simulan controles inexistentes. El Mini 2 carece de sensores de evitación de obstáculos y DJI no ofrece seguimiento visual de sujetos como función nativa para este modelo. Las cajas IA son alertas experimentales de imagen, no miden distancia ni pilotan.

Los QuickShots oficiales del Mini 2 son Dronie, Helix, Rocket, Circle y Boomerang. FarusFly puede planificar y simular ideas de toma, pero no inicia esos QuickShots propietarios desde el SDK. Reverse Reveal es un perfil creativo FarusFly.

La cámara Mini 2 captura video horizontal hasta 4K/30. El archivo vertical local 9:16 se recorta desde la señal previa y se guarda a 720×1280/12 fps; no es el archivo 4K de la tarjeta ni una grabación nativa vertical. Para conservar la toma original, puede activarse en el Centro la grabación DJI a microSD. El Centro ofrece 4K/30 y 1080p/60 cuando el sistema de video configurado los acepta.

## Compilación

Requiere Android Studio, Android SDK 36, JDK 17 y acceso a Maven/Gradle. Configura `DJI_APP_KEY` localmente o como secreto de GitHub Actions; no la guardes en el repositorio.

## Estado

Versión 0.9.6 (versionCode 24). La compilación de CI valida el APK, pero se requiere probar calibración, cámara, límites y RTH con un Mini 2 real antes de confiar en esos controles durante un vuelo.

## Fuentes oficiales

- [Manual DJI Mini 2](https://dl.djicdn.com/downloads/DJI_Mini_2/20240110/DJI_Mini_2_User_Manual_EN.pdf)
- [DJI Mobile SDK V4 — Flight Controller](https://developer.dji.com/iframe/mobile-sdk-doc/android/reference/dji/sdk/FlightController/DJIFlightController.html)
- [DJI Mobile SDK V4 — Compass](https://developer.dji.com/iframe/mobile-sdk-doc/android/reference/dji/sdk/FlightController/DJICompass.html)
