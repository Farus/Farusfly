# Evaluación de la heurística de vegetación con video aéreo público

Fecha: 2026-12-08 (medición offline; no es una prueba con el Mini 2 ni con el Honor).

Objetivo: medir con cifras reales la heurística `VegetationEstimator` vigente en
0.9.35 sobre video aéreo con bosque y escenas sin vegetación, antes de tocar umbrales.

## Método

- Videos descargados de Wikimedia Commons con licencia clara (ver tabla de fuentes).
- Cuadros extraídos con `tools/extract_frames.py` cada 2 s, ancho 640 px: 212 cuadros.
- `tools/eval/VegetationEval.java` reproduce el pipeline de la app: reduce a 176 px
  de ancho con interpolación bilineal, extrae ARGB y llama a
  `VegetationEstimator.analyze`. No usa el APK ni el teléfono.
- Agregado con `tools/summarize_vegetation_eval.py`.
- Las escenas `train`/`val`/`test` son las que asigna el manifest por hash.

Límite del método: son videos aéreos descendentes o panorámicos, no la vista frontal
a baja altura del Mini 2. Sirven para descartar fallos gruesos, no para declarar
precisión de vuelo.

## Fuentes y licencias

| Escena | Fuente (Wikimedia Commons) | Autor | Licencia |
|---|---|---|---|
| `2026-12-08_molalla-otono_nublado` | Molalla River in autumn (45228879031) | BLM Oregon & Washington | Dominio público |
| `2026-12-08_oregon-gravel_sol` | Gravel bike race in southeast Oregon (42340124455) | BLM Oregon & Washington | Dominio público |
| `2026-12-08_rusia-bosque_nublado` | Aerial views of forest in Russia | Flykit production | CC BY 3.0 |
| `2026-12-08_bielorrusia-bosque_nublado` | Aerial views of a forest in Belarus | Vladislav Sanikovich | CC BY 3.0 |
| `2026-12-08_nieve-camino_nublado` | Aerial views of a car driving in snow through a forest | Vladislav Sanikovich | CC BY 3.0 |
| `2026-12-08_playa-arena_sol` | Aerial view of sand beach. Top view sea waves. Drone footage | Nature video, HD - 4K | CC BY 3.0 |
| `2026-12-08_puente-siuslaw_sol` | Drone video of Siuslaw River Bridge, with draw span slowly closing (2024) | Oregon Department of Transportation | CC BY 2.0 |

Estos videos son solo de evaluación local: no se versionan ni se distribuyen en el
APK. Si en el futuro se usan para entrenar, hay que conservar la atribución.

## Resultado (heurística 0.9.35, sin cambios)

| Escena | Cuadros | Aviso | Alerta | Rama | Veg media | Centro medio |
|---|---:|---:|---:|---:|---:|---:|
| `2026-12-08_bielorrusia-bosque_nublado` | 51 | 82 % | 33 % | 2 | 19.5 % | 18.9 % |
| `2026-12-08_molalla-otono_nublado` | 11 | 100 % | 100 % | 0 | 20.0 % | 25.8 % |
| `2026-12-08_nieve-camino_nublado` | 26 | 15 % | 0 % | 4 | 0.0 % | 0.0 % |
| `2026-12-08_oregon-gravel_sol` | 24 | 100 % | 62 % | 3 | 38.7 % | 43.7 % |
| `2026-12-08_playa-arena_sol` | 28 | 29 % | 0 % | 1 | 2.3 % | 4.4 % |
| `2026-12-08_puente-siuslaw_sol` | 11 | 9 % | 0 % | 1 | 2.2 % | 2.0 % |
| `2026-12-08_rusia-bosque_nublado` | 61 | 74 % | 20 % | 45 | 0.2 % | 0.1 % |

- **Vegetación (5 escenas, 173 cuadros):** aviso 73 %, alerta 32 %, 54 cuadros con
  etiqueta `POSIBLE RAMA`, vegetación media 12.5 %.
- **Sin vegetación (2 escenas, 39 cuadros):** aviso 23 %, alerta 0 %, 2 cuadros con
  `POSIBLE RAMA`.

## Hallazgos

1. **Bosque verde y camino (Bielorrusia, Oregón, Molalla):** la heurística avisa en
   casi todos los cuadros y alerta en el corredor. Es el caso previsto.
2. **Bosque de otoño (Rusia):** el follaje naranja no entra en la banda de verde
   (vegetación media 0.2 %), pero la textura de la copa dispara `POSIBLE RAMA` en 45
   de 61 cuadros. La etiqueta es engañosa aunque el aviso exista.
3. **Nieve (camino nevado):** la copa cubierta de nieve no se detecta (0 % vegetación)
   y solo 15 % de avisos, todos por rama. Limitación real del color.
4. **Playa (sin vegetación):** 7 de 28 cuadros marcan `POSIBLE VEGETACIÓN` por el agua
   turquesa (tono 161–171 dentro de la banda 65–175); 1 cuadro marca rama por la
   espuma. Son falsos positivos de aviso, sin alerta.
5. **Puente (sin vegetación):** 9 % de avisos, 0 alertas.

## Decisión

No se cambian umbrales con este conjunto: cualquier ajuste hecho y medido sobre los
mismos cuadros dejaría de ser una prueba independiente. Queda como línea base y como
caso de prueba para la próxima versión del estimador o del modelo entrenado.
Los bloqueos pendientes (otoño sin verde, agua turquesa, nieve, rama por textura)
están anotados para la fase de modelo entrenado y para la validación con el Mini 2.
