# FarusFly 0.9.32 — simulación y validación física pendiente

## Evidencia automática

- `AutonomousFlightSimulatorTest` ejecuta 1.200 pasos de 100 ms en un mundo 2-D determinista.
- El mundo contiene obstáculos programados `ÁRBOL`, `RAMAS` y `MURALLA`.
- La prueba exige desplazamiento del dron virtual, al menos una decisión de desvío o detención y cero colisiones virtuales.
- `VisualTargetTrackerTest` comprueba persistencia de ID, múltiples bicicletas, oclusión breve y expiración controlada.
- `VisualSideMemoryTest` comprueba retención temporal independiente de ambos bordes.

Los nombres de los obstáculos son datos perfectos del simulador. No prueban que EfficientDet‑COCO reconozca árboles o ramas en video real.

## Uso del simulador

1. Abrir **Studio**.
2. Ir a **Simulador de vuelo**.
3. Pulsar **Iniciar autonomía virtual**.
4. Observar objetivo, árbol, ramas, muralla, margen mínimo y estados `SIGUIENDO`, `EVITANDO` o `DETENIDO`.
5. Pulsar pausa o reiniciar. Ninguna acción de esta pantalla se transmite al DJI SDK.

## Prueba física permitida de la IA visual

1. Colocar Mini 2 en tierra, apagar motores y retirar hélices.
2. Conectar RC‑N1 y Honor 400 Pro; confirmar video en vivo.
3. Activar IA y presentar, por separado, una persona, bicicleta y motocicleta.
4. Tocar la caja y registrar continuidad del ID durante 60 segundos.
5. Ocultar parcialmente el objetivo durante 0,5; 1 y 2 segundos y registrar recuperación o cambio de ID.
6. Pasar objetos por ambos bordes y comprobar recordatorios izquierdo/derecho.
7. Medir latencia, falsos positivos, temperatura y batería.

No interpretar ausencia de alerta como ruta libre. Árboles y ramas no son clases del modelo actual. No realizar pruebas autónomas con el Mini 2; el movimiento real permanece bajo control manual del piloto.
