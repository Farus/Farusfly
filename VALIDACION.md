# FarusFly 0.9.0 — estado de validación

## Implementado en el código

- Registro DJI SDK V4 y vista previa en modo de solo lectura.
- Captura de cuadros y análisis visual local con ML Kit Object Detection.
- Zona virtual y alertas en pantalla.
- Grabación local del video de cámara DJI con micrófono del teléfono.
- La pista de video del MP4 actual proviene de la vista previa a 1280×720 y 12 fps, no de la captura original 4K de la microSD.
- Perfil de práctica editable para bicicleta/motocicleta.
- Simulaciones animadas de Reverse Reveal AI y los cinco QuickShots oficiales del Mini 2.
- Simulador local de posición horizontal y altura relativa.
- Presets de planificación vertical, cámara lenta y mejora IA, con límites explicados en pantalla.
- Gestos demostrativos que sólo cambian texto en la aplicación.

## Pendiente de verificación

- Compilar la versión 0.9.0 en GitHub Actions con JDK 17, Gradle 8.13, Android SDK 36 y el secreto `DJI_APP_KEY`.
- Revisar instalación, navegación, cámara, grabación y rendimiento en el teléfono objetivo.
- Probar el SDK y video del Mini 2 con equipo físico.
- Probar conversión de video sólo cuando se integre un procesador de exportación.
- Añadir y validar modelos reales de reconocimiento de propietario, gestos, interpolación de cuadros y mejora de audio antes de anunciar esas funciones.

## Restricciones conocidas

DJI declara que Mini 2 no soporta evitación de obstáculos ni seguimiento automático de objetos. La cámara graba 4K/2.7K hasta 30 fps y 1080p hasta 60 fps; no tiene retrato nativo. FarusFly no envía comandos de vuelo y el simulador no utiliza GPS real. ML Kit no es un sistema certificado de seguridad.

## Fuentes

- [DJI Mini 2 FAQ](https://www.dji.com/support/product/mini-2)
- [DJI QuickShots](https://support.dji.com/help/content?customId=01700006482&lang=en&re=US&spaceId=17)
- [Google ML Kit Object Detection](https://developers.google.com/ml-kit/vision/object-detection/android)

