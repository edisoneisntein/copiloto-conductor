<div align="center">
<img width="1200" height="475" alt="GHBanner" src="https://ai.google.dev/static/site-assets/images/share-ais-513315318.png" />
</div>

# Copiloto Conductor - Motor Económico para Conductores en Colombia

**App de análisis de rentabilidad de viajes para plataformas de movilidad (inDrive, Uber) en Colombia.**

## 📊 Historial de Reparaciones (Dec 2026)

### ✅ Fórmulas Económicas Corregidas
- Umbral efectivo/km: `$1.500/km` (calculado tras comisión)
- Neto/min como criterio secundario para filas de inDrive
- Piso absoluto de ganancia: `minAbsoluteNetProfit = $3.500 COP`

### ✅ OCR Reconfigurado
- **Sincronización de frame**: Espera 2 frames con Choreographer tras ocultar overlay
- **Aislamiento espacial**: ROI/bounding box para evitar leer propio overlay
- **Validación de rangos**: Tarifa `$4.000-$150.000`, distancia `0.1-60 km`
- **Detección de duplicados**: Texto idéntico <1s marcado como autolesión

### ✅ Parser de inDrive Mejorado
- **Nuevo**: `TRIP_BADGE_REGEX` para extraer badge del mapa `22 min / 11,5 km`
- **Prioridad**: Badge del mapa como fuente principal de viaje cuando está visible
- **Filtro de antigüedad**: "3 min", "2 min" (antigüedad pasajero) se ignoran para cálculos

### ✅ Nuevos Campos en Overlay
- `maxProfitablePickupKm`: km máx rentables según tarifa (`tarifa_efectiva / 1.500`)
- Muestra en tarjeta: "km máx rentables: 7.6 km"

## Run Locally

**Prerequisites:**  [Android Studio](https://developer.android.com/studio)


1. Open Android Studio
2. Select **Open** and choose the directory containing this project
3. Allow Android Studio to fix any incompatibilities as it imports the project.
4. Create a file named `.env` in the project directory and set `GEMINI_API_KEY` in that file to your Gemini API key (see `.env.example` for an example)
5. Remove this line from the app's `build.gradle.kts` file: `signingConfig = signingConfigs.getByName("debugConfig")`
6. Run the app on an emulator or physical device
7. If you have already published your app in AI Studio, please [request upload key reset](https://support.google.com/googleplay/android-developer/answer/9842756#zippy=%2Crequest-an-upload-key-reset) in Google Play Console.

## Pruebas

```bash
./gradlew testDebugUnitTest
```

**Estado actual:** 43/43 pruebas pasando ✅

## Uso en Dispositivo

1. Instala la app en HONOR MTN_NX3 (o dispositivo Android con accesibilidad)
2. Abre inDrive y navega a la lista de solicitudes
3. Toca una solicitud para ver detalles
4. La app mostrará análisis de rentabilidad en tiempo real

## Arquitectura

### Módulos Principales
- `profitability/`: Cálculo de rentabilidad con fórmulas económicas
- `parser/`: Parsers multiplataforma (inDrive, Uber)
- `ocr/`: Procesamiento ML Kit con filtros
- `overlay/`: Tarjeta de resultados en pantalla
- `capture/`: ScreenCapture con exclusion rects

### Flujo de Datos
```
AccessibilityReader → (si no hay datos) → OCR con exclusion rects
                              ↓
                    OfferParser → ProfitabilityCalculator
                              ↓
                         OverlayManager
                              ↓
                      (UI del conductor)
```

## Licencia

Ver archivo LICENSE para detalles.