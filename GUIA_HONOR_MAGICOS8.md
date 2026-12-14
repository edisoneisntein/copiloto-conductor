# Copiloto Conductor · v0.2 (Multiplataforma en Tiempo Real: Uber + inDrive)
## Guía de Instalación y Pruebas en HONOR con MagicOS 8 (Android 14)

> **Estado de validación:** Esta versión 0.2 implementa detección multiplataforma para **Uber Driver** (paquete de referencia `com.ubercab.driver`) e **inDrive** (paquete de referencia `sinet.startup.inDriver`), parsers separados (`UberOfferParser`, `InDriveOfferParser`, `OfferParser`), motor de rentabilidad `ProfitabilityCalculator` (< 3 s) con parámetros base editables para **Chevrolet Tracker 2014 1.8 (COP)**, comparador `OfferComparisonEngine`, diagnóstico `HonorCompatibilityManager`, pestaña **Reglas** (`RulesRepository` + DataStore) y alerta flotante inteligente (`OverlayManager`) con semáforo de 4 colores (Verde / Amarillo / Rojo / Gris) persistente mientras la oferta esté vigente. **La lectura real en campo sobre Uber Driver e inDrive NO se declara funcional hasta validarse en un dispositivo físico.**

---

## 1. Requisitos previos
- Teléfono **HONOR con MagicOS 8** (basado en Android 14).
- APK compilado del proyecto (`app-debug.apk` o `app-release.apk`).
- Aplicaciones **Uber Driver** (`com.ubercab.driver`) y/o **inDrive** (`sinet.startup.inDriver`) instaladas para pruebas reales. (Verifica en la pestaña **HONOR** dentro de la app si esos paquetes coinciden con los instalados en tu equipo).

---

## 2. Pasos de instalación y configuración en MagicOS 8

### Paso 1 · Instalar el APK (sideload)
1. Transfiere el APK al teléfono HONOR (USB o descarga directa).
2. Abre el APK desde el gestor de archivos y concede **Instalar aplicaciones desconocidas** si MagicOS lo solicita.

### Paso 2 · Permitir "Ajustes restringidos" (obligatorio en Android 14 por sideload)
1. Abre **Copiloto Conductor > pestaña HONOR** y pulsa **Info / Restringidos** (o ve a **Ajustes > Aplicaciones > Aplicaciones > Copiloto Conductor**).
2. Pulsa el menú superior derecho (**⋮**).
3. Selecciona **Permitir ajustes restringidos** y autentica con huella o PIN.

### Paso 3 · Activar el Servicio de Accesibilidad (Solo lectura)
1. En **Control** o **HONOR**, pulsa **Accesibilidad** (o ve a **Ajustes > Funciones de accesibilidad > Accesibilidad > Servicios instalados**).
2. Selecciona **Copiloto Conductor · Uber + inDrive** y actívalo.
3. El servicio tiene `canPerformGestures="false"`: jamás acepta, rechaza ni pulsa controles.

### Paso 4 · Evitar cierre en segundo plano de MagicOS 8
1. En **HONOR**, pulsa **Batería** y excluye **Copiloto Conductor** de la optimización.
2. En **Ajustes > Batería > Inicio de aplicaciones**, desactiva **Gestionar automáticamente** para **Copiloto Conductor** y habilita manualmente:
   - **Inicio automático**
   - **Inicio secundario**
   - **Ejecutar en segundo plano**
3. Abre **Recientes** (multitarea) y desliza hacia abajo la tarjeta de **Copiloto Conductor** para fijar el **candado**.

### Paso 5 · Permiso de Superposición (`SYSTEM_ALERT_WINDOW`)
1. Pulsa **Superposición** (o **Ajustes > Aplicaciones > Copiloto Conductor > Mostrar sobre otras aplicaciones**) y actívalo.
2. La tarjeta flotante inteligente muestra plataforma, tarifa, km recogida, km viaje, km total, ganancia neta, `Rkm`, `Rh`, confianza y semáforo (Verde/Amarillo/Rojo/Gris). Permanece visible mientras la oferta esté vigente (sin cierre forzado a los 3 s), se marca **VENCIDA** al expirar y permite mover, minimizar (`—`/`+`) o cerrar (`✕`).

---

## 3. Procedimiento de prueba controlada en dispositivo físico

1. **Verificación de paquetes y diagnóstico (pestaña HONOR):**
   - Comprueba el modelo, versión de Android/MagicOS, estado de permisos, exclusión de batería y si `com.ubercab.driver` y `sinet.startup.inDriver` aparecen como `INSTALADO`.
2. **Revisión de reglas económicas (pestaña Reglas):**
   - Verifica los valores base para **Chevrolet Tracker 2014 1.8** (`34 km/galón`, `$650 COP/km`, `$1.500 COP/km` bruto mínimo, `$14.000 COP/h` neto objetivo, `+3 min` de seguridad, recogida máx `2.5 km` / `8 min`) y ajusta según tu operación real.
3. **Prueba controlada local (pestaña Prueba):**
   - Carga una plantilla ficticia en COP o pega texto propio, pulsa **EVALUAR OFERTA**, prueba **COMPARAR UBER vs INDRIVE (NETO/MIN)** y pulsa **PROBAR OVERLAY**.
4. **Autorización explícita OCR (`MediaProjection`) y captura real:**
   - En **Control**, pulsa **Autorizar captura** y elige **Toda la pantalla** (necesario en Android 14 para cubrir Uber Driver e inDrive).
   - Pulsa **ACTIVAR LECTOR** y confirma la notificación persistente del servicio en primer plano.
   - Abre **Uber Driver** y/o **inDrive** cuando lleguen ofertas reales. Si falta algún dato en el árbol accesible, el respaldo OCR único se ejecuta bajo demanda (también puedes dispararlo manualmente con **OCR ÚNICO**).
   - Revisa en **Registros** el texto original, los campos interpretados, el cálculo económico y cualquier error registrado.

---

## 4. Limitaciones de compatibilidad declaradas

1. **Pendiente validación física en HONOR MagicOS 8:** la detección en vivo de tarjetas de oferta de Uber Driver e inDrive depende del árbol de accesibilidad real de cada versión de esas apps y solo puede confirmarse en teléfono físico.
2. **Paquetes de referencia verificables:** `com.ubercab.driver` y `sinet.startup.inDriver` se comprueban con `PackageManager`; variantes beta o regionales pueden diferir.
3. **Token por sesión de `MediaProjection` (Android 14+):** requiere consentimiento explícito del usuario y puede caducar al bloquear la pantalla o cambiar de usuario.
4. **Vistas protegidas (`FLAG_SECURE`):** si una app de transporte activa `FLAG_SECURE`, Android entrega fotogramas negros a `MediaProjection` y ML Kit no podrá leer texto.
5. **Privacidad y seguridad estrictas:** sin permiso `INTERNET` en `AndroidManifest.xml`, sin pulsaciones automáticas (`canPerformGestures="false"`), sin interceptación de red, sin APIs privadas y sin almacenamiento de capturas en disco.
