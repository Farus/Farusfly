# FarusFly 0.9.5 — video vertical y alertas IA finas

Aplicación Android Java para DJI Mini 2, paquete `cl.farus.farusfly`, basada en DJI Mobile SDK V4. El Studio organiza perfiles y enseña trayectorias en pantalla; sus controles son simulaciones locales y no envían órdenes de vuelo.

## Pantalla de vuelo 0.9.5

La pantalla horizontal, accesible desde «Abrir vista horizontal tipo DJI Fly», usa orientación landscape y una distribución inspirada en DJI Fly: video DJI a pantalla completa con una ventana central de encuadre 9:16, estado de conexión y cámara, controles flotantes para vista/alertas, botón «Grabar 9:16» y accesos a Studio y herramientas. La grabación vertical recorta el centro de la vista previa y guarda un MP4 720×1280 a 12 fps con micrófono. Se muestra una mira visual y un panel de GPS/altitud/distancia con guiones cuando la app aún no obtiene esos datos; no se presentan valores simulados como telemetría real.

## Funciones

- Visor 9:16 central para redes sociales y botón de grabación vertical 720×1280 a 12 fps, con recorte central y micrófono del teléfono.
- Líneas de encuadre y cuadros de alerta de IA con grosor fino para dejar más visible la cámara.

- Vista previa de la cámara DJI y grabación MP4 con el micrófono del teléfono. La grabación horizontal de la pantalla anterior se guarda a 1280×720 y 12 fps; el botón 9:16 de la pantalla DJI Fly genera 720×1280 recortando el centro de la vista previa.
- Alertas visuales locales con Google ML Kit Object Detection. La IA muestra objetos y una zona virtual; no mide distancia ni evita obstáculos.
- Perfil de práctica para bicicleta o motocicleta: separación horizontal inicial de 15 m, altura relativa de 8 m y encuadre 9:16, editables y guardados localmente.
- Vista animada de Reverse Reveal AI con los parámetros solicitados: 15→40 m, 8→25 m, 20 segundos, reproducción invertida y audio marcado para mejora IA.
- Ejemplos visuales de Dronie, Helix, Rocket, Circle y Boomerang.
- Simulador de vuelo local con avance, retroceso, desplazamiento lateral y altura relativa.
- Presets de edición para formato vertical, cámara lenta a 60 fps e intención de mejora de audio.

## Qué significa “simulación” en esta versión

FarusFly 0.9.5 no inicia QuickShots, no sigue una bicicleta o motocicleta en vuelo, no reconoce al propietario por cámara y no detecta gestos. El perfil, las rutas, los QuickShots y los gestos se muestran para configurar o practicar. La pantalla informa cuando un modelo o procesador de video aún no está integrado.

Los cuadros de ML Kit son una alerta visual experimental. No son detección certificada de obstáculos y no controlan el Mini 2. Mantén siempre el control manual y la línea de vista.

## Límites de la cámara DJI Mini 2

La cámara no tiene modo retrato nativo. DJI especifica video 4K y 2.7K hasta 30 fps, y 1080p hasta 60 fps. Un archivo vertical 9:16 obtenido desde el video 4K horizontal necesita recorte y ampliación; la ampliación no recupera detalle que la cámara no capturó. Crear 4K/60 con interpolación requiere un modelo de video que no está incluido en esta versión. El audio se graba desde el micrófono del teléfono; el denoising IA aún no está instalado.

DJI indica que Mini 2 no admite evitación de obstáculos ni seguimiento automático de objetos. Sus QuickShots oficiales son Dronie, Helix, Rocket, Circle y Boomerang. Reverse Reveal es un perfil creativo de FarusFly, no un QuickShot nativo de DJI.

La grabación MP4 actual usa una copia de la vista previa de pantalla, no el archivo 4K original de la microSD. Para obtener la máxima calidad, graba también con DJI Fly en la tarjeta del dron.

## Privacidad

El análisis de imagen existente se ejecuta en el teléfono. El Studio y sus simulaciones no usan GPS real, no transmiten imágenes a un servidor de FarusFly y no controlan el dron.

## Compilación

Requiere Android Studio compatible con Android 16, Android SDK 36, Android Gradle Plugin 8.13, Gradle 8.13, JDK 17 y acceso a repositorios Maven/Gradle. El proyecto no incluye Gradle Wrapper. Configura `DJI_APP_KEY` localmente o mediante el secreto de GitHub Actions; no la guardes en el repositorio. Compila con:

```powershell
gradle :app:assembleDebug -PDJI_APP_KEY="TU_APP_KEY"
```

## Estado

Código configurado como versión 0.9.5 (versionCode 19). La compilación de esta versión y las pruebas de cámara, rendimiento y conexión con un Mini 2 real deben ejecutarse antes de distribuir el APK.

## Fuentes oficiales

- [FAQ DJI Mini 2](https://www.dji.com/support/product/mini-2)
- [Introducción oficial a QuickShots](https://support.dji.com/help/content?customId=01700006482&lang=en&re=US&spaceId=17)
- [Detección de objetos de ML Kit para Android](https://developers.google.com/ml-kit/vision/object-detection/android)

