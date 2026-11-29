<p align="center"><img src="logo.png" width="140" alt="Logo de espacio3d"></p>

# espacio3d

App de Android para medir habitaciones con realidad aumentada (ARCore).
Toca puntos en el suelo o en las paredes, y la app muestra el largo de cada tramo,
el perímetro y, al cerrar la habitación, el área. Alterna entre metros y pies.

## Requisitos
- Teléfono Android 7.0 o superior compatible con ARCore
  ([lista de dispositivos](https://developers.google.com/ar/devices)).
- Google Play Services for AR (el teléfono lo pide instalar la primera vez).

## Obtener el APK sin Android Studio
1. Sube este proyecto a un repositorio de GitHub (rama `main`).
2. Abre la pestaña **Actions**, entra en la ejecución **Build APK** y espera a que termine.
3. Descarga el artefacto **espacio3d-debug-apk**, descomprímelo y pasa `app-debug.apk` al teléfono.
4. Al instalarlo, permite instalar apps de orígenes desconocidos.

## Compilar con Android Studio
Abre la carpeta del proyecto, espera la sincronización de Gradle y pulsa **Run**
con el teléfono conectado por USB (depuración USB activada).

## Cómo usarla
1. Apunta la cámara al suelo y muévela despacio hasta que detecte el entorno.
2. Toca cada esquina de la habitación.
3. Pulsa **Cerrar** para ver el área. **Deshacer** quita el último punto y **Borrar** empieza de nuevo.
4. Pulsa **3D** para ver la habitación con las paredes levantadas. Gira con un dedo, acerca con dos dedos
   y cambia la altura de las paredes con − y +. Pulsa **AR** para volver a la cámara.

## Estructura
- `MainActivity.kt`: sesión de ARCore, toques, anclas y cálculo de distancias y área.
- `BackgroundRenderer.kt`: dibuja la imagen de la cámara con OpenGL.
- `OverlayView.kt`: dibuja puntos, líneas y etiquetas sobre la cámara.
- `Plan3DView.kt`: vista 3D giratoria de la habitación con paredes y medidas.

Para cambiar el nombre del paquete (`com.example.arplan`), usa Refactor > Rename en Android Studio.
