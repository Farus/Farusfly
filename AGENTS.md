# Instrucciones del proyecto FarusFly AI

## Contexto vigente

- Aplicación Android Java para DJI Mini 2 con RC-N1.
- Integración con DJI Mobile SDK V4.18.
- Teléfono objetivo: Honor 400 Pro con Android 16.
- La base de esta rama contiene FarusFly 0.9.31 y el ajuste de lectura de videos y fotos JPG desde la microSD. La candidata local 0.9.32 añade seguimiento y simulación visual sin control real del dron.
- La compilación y las pruebas de CI pasaron, pero el acceso a la microSD aún requiere una prueba física con el dron.

## Reglas obligatorias

- Conservar las funciones existentes salvo que la tarea solicite expresamente cambiarlas.
- Antes de modificar código, revisar `git status`, `git diff` y leer `README.md`, `VALIDACION.md`, `AUDITORIA_Y_PLAN_FARUSFLY_AI.md`, `app/build.gradle` y `.github/workflows/android-apk.yml`.
- Antes de cada cambio, explicar brevemente su objetivo.
- Después de cada cambio, ejecutar las pruebas y la compilación del proyecto y comunicar cualquier limitación o fallo real.
- No exponer, imprimir, documentar ni guardar la DJI App Key en código, documentación, commits o registros. Debe inyectarse mediante el secreto `DJI_APP_KEY` o una configuración local no versionada.
- No afirmar que una función se probó con el dron, RC-N1 u Honor 400 Pro si no hubo una prueba física real.
- La IA de obstáculos únicamente genera alertas. No controla, pilota, frena ni evita obstáculos con el DJI Mini 2.
- Distinguir siempre entre verificación de código/CI y validación física del equipo.
- No presentar simulaciones, planificación GPX, seguimiento visual ni ejemplos de QuickShots como órdenes reales de vuelo.

## Comprobaciones mínimas

Usar JDK 17 y Gradle 8.13, como en CI:

```powershell
gradle :app:testDebugUnitTest --stacktrace -PDJI_APP_KEY="$env:DJI_APP_KEY"
gradle :app:assembleDebug --stacktrace -PDJI_APP_KEY="$env:DJI_APP_KEY"
```

No sustituir la clave ausente por una clave real dentro del repositorio. Si el secreto no está disponible localmente, indicarlo con claridad y usar únicamente mecanismos seguros de inyección.
