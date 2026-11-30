# Firmar la APK de PapiroScan

Una APK firmada siempre con la misma clave se instala sin problemas y se puede **actualizar** encima de
la versión anterior sin perder los documentos. Si cambias de clave, Android obliga a desinstalar primero
(y se pierde todo lo guardado en la app). **Guarda la clave y sus contraseñas en un lugar seguro.**

## 1. Crear la clave (solo una vez)

Desde la carpeta del proyecto:

```bash
keytool -genkeypair -v \
  -keystore papiroscan-release.jks \
  -alias papiroscan \
  -keyalg RSA -keysize 4096 -validity 10000
```

Te pedirá una contraseña y algunos datos (nombre, ciudad…). Si no encuentras `keytool`, usa el de
Android Studio: `/opt/android-studio/jbr/bin/keytool`.

## 2. Crear `keystore.properties` (en la raíz del proyecto, junto a `settings.gradle.kts`)

```properties
storeFile=papiroscan-release.jks
storePassword=TU_CONTRASEÑA
keyAlias=papiroscan
keyPassword=TU_CONTRASEÑA
```

Este archivo y el `.jks` están en `.gitignore`: **nunca los subas** al repositorio público.

## 3. Compilar la versión firmada

```bash
./gradlew assembleRelease
```

La APK queda en `app/build/outputs/apk/release/app-release.apk`. Esa es la que compartes.

Para comprobar la firma:

```bash
$ANDROID_HOME/build-tools/<versión>/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

## Notas

- La versión `debug` se instala aparte (`io.github.frcprrtech.papiroscan.debug`), así puedes probar sin tocar tus
  documentos reales.
- Al instalar fuera de Google Play, Android pide permitir "instalar apps desconocidas" para la app desde
  la que se abre la APK (Archivos, el navegador, etc.). Es normal.
- Play Protect puede mostrar un aviso la primera vez porque la app no viene de Play Store. Si quieres
  evitarlo a futuro, publicar en F-Droid (tienda de código abierto) es la vía natural para este proyecto.
- Sube `versionCode` en `app/build.gradle.kts` en cada versión nueva que compartas.
