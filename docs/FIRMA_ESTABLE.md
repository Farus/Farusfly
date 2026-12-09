# Firma estable de las APK de prueba

## Por qué

Cada ejecución de GitHub Actions crea un `debug.keystore` nuevo. Android identifica una
app por su firma, así que **cada APK de CI es incompatible con la anterior**: instalar
una nueva obliga a desinstalar y borra los datos locales.

Para la fase de pruebas físicas eso es insostenible: cada iteración perdería
configuración y evidencias. Con un keystore fijo, las APK se instalan **encima** de la
anterior y conservan los datos.

## Cómo funciona

`app/build.gradle` usa un keystore estable solo si se cumplen las cuatro condiciones:

- existe el archivo indicado por `FARUSFLY_KEYSTORE_PATH`;
- están definidas `FARUSFLY_STORE_PASSWORD`, `FARUSFLY_KEY_ALIAS` y
  `FARUSFLY_KEY_PASSWORD`.

Si falta cualquiera, la compilación **no falla**: vuelve a la firma debug de siempre.
Así el repositorio sigue funcionando sin secretos y CI no se rompe.

El keystore y los archivos `*.jks` están excluidos por `.gitignore`.

## 1. Crear el keystore (una sola vez)

En un equipo de confianza, con JDK 17:

```powershell
keytool -genkeypair `
  -keystore farusfly-release.jks `
  -alias farusfly `
  -keyalg RSA -keysize 4096 -validity 10000 `
  -storepass "UNA_CLAVE_LARGA_Y_UNICA" `
  -keypass "UNA_CLAVE_LARGA_Y_UNICA" `
  -dname "CN=FarusFly, O=FarusFly, C=CL"
```

Recomendaciones:

- Usa una contraseña larga y distinta de cualquier otra.
- Guarda el `.jks` y la contraseña en un gestor de secretos y en una copia de
  seguridad offline. **Si se pierde, no se podrá actualizar la app** instalada: habrá
  que desinstalar y empezar de cero.
- No lo subas al repositorio, ni a un chat, ni a una captura.

## 2. Codificar el keystore para el secreto

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("farusfly-release.jks")) | Set-Clipboard
```

El resultado va al portapapeles. No lo pegues en ningún documento ni en el chat.

## 3. Configurar los secretos en GitHub

En `Settings` → `Secrets and variables` → `Actions` → `New repository secret`:

| Secreto | Valor |
|---|---|
| `FARUSFLY_KEYSTORE_BASE64` | el base64 del paso 2 |
| `FARUSFLY_STORE_PASSWORD` | la contraseña del keystore |
| `FARUSFLY_KEY_ALIAS` | `farusfly` |
| `FARUSFLY_KEY_PASSWORD` | la contraseña de la clave |

El workflow decodifica el keystore antes de compilar y pasa las variables al build.

## 4. Verificar

1. Lanzar el workflow dos veces (por ejemplo, con `workflow_dispatch`).
2. Descargar las dos APK y comprobar la firma:

```powershell
apksigner verify --print-certs app-debug.apk
```

La línea `Signer #1 certificate SHA-256 digest` debe ser **idéntica** en las dos.

3. Instalar la segunda APK sobre la primera. Debe actualizar sin desinstalar.

## 5. Primera instalación tras el cambio

Si el teléfono ya tiene una APK firmada con el `debug.keystore` efímero de una
compilación anterior (por ejemplo, la 0.9.33 de CI), el sistema rechazará la primera
APK estable. Hay que desinstalar **una vez** y luego ya se actualiza con normalidad.

## 6. Qué no resuelve

- Sigue siendo una APK de depuración, no un release de tienda.
- No sustituye la revisión de seguridad ni un proceso de distribución firmado.
- No cambia la clave DJI ni el registro en el portal.
- No autoriza publicar la app: solo evita perder datos entre pruebas.
