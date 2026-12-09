# Guía de etiquetado en CVAT

Procedimiento para anotar árboles y ramas con CVAT y exportar el COCO que consume el
entrenamiento. CVAT es software libre con licencia MIT.

## 1. Instalación y privacidad

Dos opciones:

- **CVAT autoalojado** (recomendado): `docker compose` oficial. Los videos no salen de
  tu equipo. Requiere Docker.
- **CVAT en la nube** (`app.cvat.ai`): más rápido de empezar, pero sube el material a
  un tercero. No subir imágenes con personas identificables ni ubicaciones sensibles.

El material de FarusFly es propio; aun así, lo prudente es autoalojar.

## 2. Crear el proyecto y las etiquetas

1. Crear un **proyecto** llamado `FarusFly arboles`.
2. En el proyecto, abrir `Labels` y elegir la pestaña `Raw`.
3. Pegar el contenido de `tools/cvat_labels.json` (o importarlo).
4. Guardar.

El archivo define dos etiquetas:

```json
[
  { "name": "arbol", "color": "#2e7d32", "type": "any", "attributes": [] },
  { "name": "rama",  "color": "#6d4c41", "type": "any", "attributes": [] }
]
```

`type: any` permite dibujar rectángulo para `arbol` y polígono para `rama` con la misma
etiqueta.

## 3. Crear una tarea por escena

- Una **tarea por escena**, dentro del proyecto.
- Nombre de la tarea: exactamente el nombre de la escena, por ejemplo
  `2026-12-15_cerro_nublado`.
- Subir solo los cuadros de `datasets/frames/<escena>/`.
- No mezclar escenas en una misma tarea: la partición de entrenamiento/prueba se
  decide por escena y mezclarlas rompe esa garantía.

Ventaja de usar un proyecto: CVAT exporta el **proyecto completo** en un solo COCO,
uniendo todas las tareas y remapeando los identificadores.

## 4. Atajos útiles

| Acción | Atajo por defecto |
|---|---|
| Guardar | `Ctrl+S` |
| Siguiente / anterior imagen | `F` / `D` |
| Rectángulo | `N` |
| Polígono | empezar con `N` y elegir la forma, o usar la herramienta de polígono |
| Deshacer | `Ctrl+Z` |
| Zoom | rueda del ratón |

Los atajos pueden variar según la versión; se muestran en la interfaz.

## 5. Criterios por clase

### `arbol` — rectángulo

- Ajustar al árbol visible: copa y tronco juntos si ambos se ven.
- Un rectángulo por árbol distinguible.
- Copas solapadas sin límite claro: un solo rectángulo que las englobe.
- Incluir el árbol aunque esté parcialmente ocluido o cortado por el borde.
- **No** anotar: sombras, reflejos, setos bajos (<1 m aparente), árboles de fondo de
  menos de 16 px de alto, dibujos o texturas verdes de paredes y lonas.

### `rama` — polígono

- Dibujar siguiendo la rama visible, con un ancho que cubra su grosor real.
- Un polígono por rama continua; ramas cruzadas se anotan por separado.
- Solo si el grosor aparente es de 3 px o más.
- Las ramas con hojas cuentan: el obstáculo es la estructura.
- **No** anotar ramitas finas, cables, tendederos ni bordes de edificios.

## 6. Orden de trabajo recomendado

1. Anotar primero todas las imágenes de una escena con `arbol`.
2. Revisar la escena completa una vez de principio a fin.
3. Solo en la fase 2, volver a las escenas elegidas para `rama`.

Anotar por escenas completas mantiene el criterio estable y facilita la revisión.

## 7. Exportar

1. Abrir el proyecto `FarusFly arboles`.
2. `Menu` → `Export project dataset`.
3. Formato: **COCO 1.0**.
4. Guardar el `.zip` y descomprimirlo.

El COCO resultante tendrá rutas del tipo `<tarea>/<archivo>.jpg`, donde `<tarea>` es el
nombre de la escena. Esa ruta es la que usa `tools/check_coco_dataset.py` para deducir
la escena y comprobar que no hay fuga entre particiones.

Copiar el `annotations/instances_default.json` a:

```
datasets/annotations/instances.json
```

No es necesario duplicar las imágenes: el script resuelve cada `file_name` contra
`datasets/frames/`.

## 8. Validar antes de entrenar

```powershell
py -3 tools/check_coco_dataset.py --annotations datasets/annotations/instances.json --images-root datasets/frames
```

Debe terminar con código 0. Si informa de una escena repetida en dos particiones,
detener el entrenamiento y corregir la partición.

## 9. Errores comunes

| Error | Consecuencia | Corrección |
|---|---|---|
| Caja que incluye cielo o suelo | El modelo aprende contexto, no el objeto | Ajustar al objeto |
| Anotar sombras como árbol | Falsos positivos en exteriores | Revisar la escena |
| Mezclar escenas en una tarea | Fuga entre entrenamiento y prueba | Una tarea por escena |
| Anotar ramitas de 1–2 px | Ruido imposible de aprender | No anotarlas |
| Dejar imágenes vacías en una escena con árboles | Falsos negativos en el entrenamiento | Completar la escena |
| Exportar por tarea y unir a mano | Ids duplicados | Exportar el proyecto completo |

## 10. Tiempo estimado

- `arbol`: 10–20 s por imagen con varios árboles.
- `rama`: 60–120 s por imagen con varias ramas.
- Una sesión de 2 h cubre unas 300–500 imágenes de `arbol` o 60–100 de `rama`.

Con esos ritmos, las ~4.000 imágenes de la fase 1 suponen entre 30 y 40 horas de
etiquetado repartidas en varias sesiones.
