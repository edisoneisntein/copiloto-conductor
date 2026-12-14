package com.example

import com.example.model.CaptureSource
import com.example.model.ConfidenceLevel
import com.example.model.OfferCompleteness
import com.example.model.RidePlatform
import com.example.parser.OfferChangeClassification
import com.example.parser.OfferParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pruebas unitarias obligatorias del parser multiplataforma (Uber + inDrive):
 * - Interpretación de tarifas (COP, USD, EUR, contraofertas inDrive)
 * - Interpretación de distancias (km, m, mi, recogida vs viaje)
 * - Interpretación de tiempos (recogida, viaje, total, horas + minutos)
 * - Datos incompletos (nulls estrictos, nunca inventa valores)
 * - Lecturas duplicadas vs actualización de oferta vs oferta nueva
 * - Separadores colombianos ($14.500, $18.500 COP, $1.250.000) y errores comunes de OCR
 */
class OfferParserTest {

    private lateinit var parser: OfferParser

    @Before
    fun setUp() {
        parser = OfferParser()
    }

    @Test
    fun `1_parses complete Uber Driver offer with fare, pickup, trip distances and separate times`() {
        val raw = """
            UberX
            Exclusivo
            $18.500 COP
            4.92 ★
            4 min (1,2 km) de distancia
            Calle 85 # 15-20, Chapinero
            16 min (6,8 km) viaje
            Aeropuerto Internacional El Dorado
            Aceptar
        """.trimIndent()

        val result = parser.parse(
            rawText = raw,
            source = CaptureSource.ACCESSIBILITY,
            sourcePackage = "com.ubercab.driver",
            timestampMillis = 1_700_000_000_000L
        )

        assertEquals("Uber Driver", result.platform)
        assertEquals(RidePlatform.UBER, result.ridePlatform)
        assertEquals(18500.0, result.offeredFare!!, 0.01)
        assertEquals("$", result.currencySymbol)
        assertEquals(1.2, result.pickupDistanceKm!!, 0.01)
        assertEquals(6.8, result.tripDistanceKm!!, 0.01)
        assertEquals(8.0, result.totalDistanceKm!!, 0.01)
        assertEquals(4, result.pickupTimeMinutes)
        assertEquals(16, result.tripTimeMinutes)
        assertEquals(20, result.totalTimeMinutes)
        assertEquals("Calle 85 # 15-20, Chapinero", result.origin)
        assertEquals("Aeropuerto Internacional El Dorado", result.destination)
        assertEquals(OfferCompleteness.COMPLETA, result.completeness)
        assertEquals(ConfidenceLevel.ALTA, result.confidenceLevel)
        assertNotNull(result.farePerKm)
    }

    @Test
    fun `2_parses Colombian currency formats with thousands dots and million separators`() {
        val raw1 = "UberX\n$14.500\n3 min (900 m) recogida\n12 min (5,1 km) viaje"
        val r1 = parser.parse(raw1, CaptureSource.ACCESSIBILITY, "com.ubercab.driver")
        assertEquals(14500.0, r1.offeredFare!!, 0.01)
        assertEquals(0.9, r1.pickupDistanceKm!!, 0.01)
        assertEquals(5.1, r1.tripDistanceKm!!, 0.01)

        val raw2 = "Uber Comfort\n$1.250.000 COP\n5 min (1,5 km) recogida\n45 min (38 km) viaje"
        val r2 = parser.parse(raw2, CaptureSource.OCR)
        assertEquals(1_250_000.0, r2.offeredFare!!, 0.01)

        val raw3 = "inDrive\nAceptar por 18,500 COP\n2 min (600 m) de ti\n14 min (6,0 km) recorrido"
        val r3 = parser.parse(raw3, CaptureSource.OCR, "sinet.startup.inDriver")
        assertEquals(18500.0, r3.offeredFare!!, 0.01)
        assertEquals(0.6, r3.pickupDistanceKm!!, 0.01)
    }

    @Test
    fun `3_handles common OCR numeric noise like letter O instead of zero`() {
        val rawOcrNoise = """
            UberX
            $ 14.5OO COP
            3 min (800 m) de distancia
            14 min (5,2 km) viaje
        """.trimIndent()

        val result = parser.parse(rawOcrNoise, CaptureSource.OCR)

        assertEquals(14500.0, result.offeredFare!!, 0.01)
        assertEquals(0.8, result.pickupDistanceKm!!, 0.01)
        assertEquals(5.2, result.tripDistanceKm!!, 0.01)
        assertEquals(17, result.totalTimeMinutes)
    }

    @Test
    fun `4_parses European euro format and hour plus minutes duration`() {
        val raw = """
            UberX
            32,40 €
            2,1 km recogida
            24,5 km viaje
            1 h 10 min
            Plaza Mayor, Madrid
            Aeropuerto Adolfo Suárez
        """.trimIndent()

        val result = parser.parse(raw, CaptureSource.OCR)

        assertEquals(32.40, result.offeredFare!!, 0.001)
        assertEquals("€", result.currencySymbol)
        assertEquals(2.1, result.pickupDistanceKm!!, 0.01)
        assertEquals(24.5, result.tripDistanceKm!!, 0.01)
        assertEquals(70, result.totalTimeMinutes)
        assertEquals("Plaza Mayor, Madrid", result.origin)
        assertEquals("Aeropuerto Adolfo Suárez", result.destination)
    }

    @Test
    fun `5_converts miles cleanly to kilometers`() {
        val raw = """
            UberX
            US$ 16.00
            1.0 mi away
            5.0 mi trip
            20 min
        """.trimIndent()

        val result = parser.parse(raw, CaptureSource.OCR)

        assertEquals(16.0, result.offeredFare!!, 0.001)
        assertEquals(1.61, result.pickupDistanceKm!!, 0.02)
        assertEquals(8.05, result.tripDistanceKm!!, 0.02)
        assertEquals(20, result.totalTimeMinutes)
    }

    @Test
    fun `6_never invents missing origin, destination, or pickup distance and marks partial completeness`() {
        val raw = """
            UberX
            $15.000 COP
            12 min (4,5 km) viaje
        """.trimIndent()

        val result = parser.parse(raw, CaptureSource.MANUAL_TEST)

        assertEquals(15000.0, result.offeredFare!!, 0.01)
        assertNull(result.pickupDistanceKm)
        assertEquals(4.5, result.tripDistanceKm!!, 0.01)
        assertTrue(result.isDistancePartial)
        assertEquals(12, result.totalTimeMinutes)
        assertNull(result.origin)
        assertNull(result.destination)
        assertEquals(OfferCompleteness.PARCIAL, result.completeness)
        assertEquals(ConfidenceLevel.MEDIA, result.confidenceLevel)
    }

    @Test
    fun `7_parses inDrive offer and ignores quick counter-offer chip amounts`() {
        val raw = """
            inDrive
            Pasajero ofrece $16.500 COP
            Aceptar por $16.500
            3 min (800 m) de ti
            11 min (4,4 km) recorrido
            Origen: Carrera 15 # 93-40
            Destino: Centro Comercial Andino
            Ofrece tu tarifa
            $18.000  $19.000  $20.000
        """.trimIndent()

        val result = parser.parse(
            rawText = raw,
            source = CaptureSource.ACCESSIBILITY,
            sourcePackage = "sinet.startup.inDriver"
        )

        assertEquals("inDrive", result.platform)
        assertEquals(RidePlatform.INDRIVE, result.ridePlatform)
        assertEquals(16500.0, result.offeredFare!!, 0.01)
        assertEquals(0.8, result.pickupDistanceKm!!, 0.01)
        assertEquals(4.4, result.tripDistanceKm!!, 0.01)
        assertEquals(5.2, result.totalDistanceKm!!, 0.01)
        assertEquals(3, result.pickupTimeMinutes)
        assertEquals(11, result.tripTimeMinutes)
        assertEquals(14, result.totalTimeMinutes)
        assertEquals("Carrera 15 # 93-40", result.origin)
        assertEquals("Centro Comercial Andino", result.destination)
        assertEquals(OfferCompleteness.COMPLETA, result.completeness)
    }

    @Test
    fun `8_classifies duplicate readings vs updated fare vs new offer correctly`() {
        val t0 = 1_700_000_000_000L
        val baseRaw = """
            inDrive
            Aceptar por $15.000 COP
            3 min (0,8 km) de ti
            12 min (4,5 km) recorrido
            Origen: Calle 100 # 15-20
            Destino: Parque de la 93
        """.trimIndent()
        val updatedRaw = baseRaw.replace("$15.000", "$17.000")
        val differentRaw = """
            inDrive
            Aceptar por $22.000 COP
            5 min (2,1 km) de ti
            22 min (11,4 km) recorrido
            Origen: Portal Sur
            Destino: Aeropuerto El Dorado
        """.trimIndent()

        val first = parser.parse(baseRaw, CaptureSource.ACCESSIBILITY, "sinet.startup.inDriver", t0)
        val duplicate = parser.parse(baseRaw, CaptureSource.ACCESSIBILITY, "sinet.startup.inDriver", t0 + 1_200L)
        val updated = parser.parse(updatedRaw, CaptureSource.ACCESSIBILITY, "sinet.startup.inDriver", t0 + 2_500L)
        val brandNew = parser.parse(differentRaw, CaptureSource.ACCESSIBILITY, "sinet.startup.inDriver", t0 + 3_000L)

        assertEquals(
            OfferChangeClassification.DUPLICATE_READING,
            parser.classifyOfferChange(first, duplicate, duplicateWindowMs = 3_500L)
        )
        assertEquals(
            OfferChangeClassification.UPDATED_OFFER,
            parser.classifyOfferChange(first, updated, duplicateWindowMs = 3_500L)
        )
        assertEquals(
            OfferChangeClassification.NEW_OFFER,
            parser.classifyOfferChange(first, brandNew, duplicateWindowMs = 3_500L)
        )
    }

    @Test
    fun `9_returns insufficient completeness and null metrics for non-offer screens and star ratings`() {
        val noiseRaw = """
            Estás desconectado
            4.95 ★
            Ganancias de hoy
            Promociones
        """.trimIndent()

        val result = parser.parse(noiseRaw, CaptureSource.ACCESSIBILITY, "com.ubercab.driver")

        assertNull(result.offeredFare)
        assertNull(result.pickupDistanceKm)
        assertNull(result.tripDistanceKm)
        assertNull(result.totalTimeMinutes)
        assertEquals(OfferCompleteness.INSUFICIENTE, result.completeness)
        assertEquals(ConfidenceLevel.BAJA, result.confidenceLevel)
        assertFalse(parser.isLikelyOfferScreen(noiseRaw))
    }

    @Test
    fun `10_empty input produces safe OfferData with zero confidence`() {
        val result = parser.parse("   \n  ", CaptureSource.MANUAL_TEST)

        assertNull(result.offeredFare)
        assertNull(result.origin)
        assertNull(result.destination)
        assertEquals(0f, result.confidenceScore, 0.001f)
        assertEquals(OfferCompleteness.INSUFICIENTE, result.completeness)
        assertEquals(ConfidenceLevel.BAJA, result.confidenceLevel)
    }

    @Test
    fun `11_preserves identical pickup and trip minutes without deduplication loss`() {
        val raw = """
            UberX
            $15.000 COP
            5 min
            1,4 km recogida
            Calle 72 # 10-20
            5 min
            3,6 km viaje
            Centro Comercial Gran Estación
        """.trimIndent()

        val result = parser.parse(raw, CaptureSource.ACCESSIBILITY, "com.ubercab.driver")

        assertEquals(5, result.pickupTimeMinutes)
        assertEquals(5, result.tripTimeMinutes)
        assertEquals(10, result.totalTimeMinutes)
        assertEquals(1.4, result.pickupDistanceKm!!, 0.01)
        assertEquals(3.6, result.tripDistanceKm!!, 0.01)
    }

    @Test
    fun `12_does not misclassify Spanish trip line containing preposition a as pickup distance`() {
        val raw = """
            inDrive
            Aceptar por $19.500 COP
            A 800 m de ti
            Viaje a Aeropuerto (8,5 km)
            18 min
        """.trimIndent()

        val result = parser.parse(raw, CaptureSource.ACCESSIBILITY, "sinet.startup.inDriver")

        assertEquals(0.8, result.pickupDistanceKm!!, 0.01)
        assertEquals(8.5, result.tripDistanceKm!!, 0.01)
        assertEquals(9.3, result.totalDistanceKm!!, 0.01)

        // Cuando solo viene una línea de viaje con "a ", NO debe clasificarse como recogida
        val onlyTripWithA = """
            UberX
            $16.000 COP
            Carrera a Terminal (7,2 km)
            15 min
        """.trimIndent()
        val tripOnlyResult = parser.parse(onlyTripWithA, CaptureSource.OCR, "com.ubercab.driver")
        assertNull(tripOnlyResult.pickupDistanceKm)
        assertEquals(7.2, tripOnlyResult.tripDistanceKm!!, 0.01)
    }

    @Test
    fun `13_parses real 5-row inDrive list independently without mixing distances or inventing trip`() {
        val realInDriveListText = """
            ~2,2 km
            COL$8,000
            Cl. 18a # 35-41
            Carlos
            4.92 ★
            1 min
            ~2,5 km
            COL$11,400
            Precio justo
            Cra. 11a # 46C-28
            Laura
            4.85 ★
            48 seg.
            COL$11,800
            COL$8,900
            ~4,2 km
            COL$10,400
        """.trimIndent()

        val result = parser.parseInDriveScreen(
            rawText = realInDriveListText,
            source = CaptureSource.ACCESSIBILITY
        )

        assertEquals(com.example.parser.InDriveScreenMode.LIST, result.screenMode)
        assertEquals(5, result.offers.size)

        // Fila 1: ~2,2 km + COL$8,000 + Cl. 18a # 35-41 + 1 min (antigüedad, NO duración viaje)
        val row1 = result.offers[0]
        assertEquals(8_000.0, row1.offeredFare!!, 0.01)
        assertEquals("COL$", row1.currencySymbol)
        assertEquals(2.2, row1.pickupDistanceKm!!, 0.01)
        assertNull(row1.tripDistanceKm)
        assertNull(row1.totalTimeMinutes)
        assertEquals("Cl. 18a # 35-41", row1.origin)
        assertEquals(60, row1.requestAgeSeconds)
        assertTrue(row1.isListPreview)

        // Fila 2: ~2,5 km + COL$11,400 + Precio justo + Cra. 11a # 46C-28 + 48 seg.
        val row2 = result.offers[1]
        assertEquals(11_400.0, row2.offeredFare!!, 0.01)
        assertEquals(2.5, row2.pickupDistanceKm!!, 0.01)
        assertNull(row2.tripDistanceKm)
        assertNull(row2.totalTimeMinutes)
        assertTrue(row2.isFairPriceTag)
        assertEquals("Cra. 11a # 46C-28", row2.origin)
        assertEquals(48, row2.requestAgeSeconds)

        // Fila 3: COL$11,800 (sin distancia visible -> null, nunca toma distancia de otra fila)
        val row3 = result.offers[2]
        assertEquals(11_800.0, row3.offeredFare!!, 0.01)
        assertNull(row3.pickupDistanceKm)
        assertNull(row3.tripDistanceKm)

        // Fila 4: COL$8,900 (sin distancia visible -> null)
        val row4 = result.offers[3]
        assertEquals(8_900.0, row4.offeredFare!!, 0.01)
        assertNull(row4.pickupDistanceKm)
        assertNull(row4.tripDistanceKm)

        // Fila 5: ~4,2 km + COL$10,400
        val row5 = result.offers[4]
        assertEquals(10_400.0, row5.offeredFare!!, 0.01)
        assertEquals(4.2, row5.pickupDistanceKm!!, 0.01)
        assertNull(row5.tripDistanceKm)
        assertNull(row5.totalTimeMinutes)
    }

    @Test
    fun `14_segments accessibility ScreenTextNodes by containerRowId and keeps rows isolated`() {
        val nodes = listOf(
            com.example.parser.ScreenTextNode("~2,2 km", 20, 100, 180, 140, order = 0, containerRowId = 1),
            com.example.parser.ScreenTextNode("COL$8,000", 20, 145, 250, 195, order = 1, containerRowId = 1),
            com.example.parser.ScreenTextNode("Cl. 18a # 35-41", 20, 200, 420, 240, order = 2, containerRowId = 1),
            com.example.parser.ScreenTextNode("1 min", 500, 200, 620, 240, order = 3, containerRowId = 1),
            com.example.parser.ScreenTextNode("~2,5 km", 20, 340, 180, 380, order = 4, containerRowId = 2),
            com.example.parser.ScreenTextNode("COL$11,400", 20, 385, 260, 435, order = 5, containerRowId = 2),
            com.example.parser.ScreenTextNode("Precio justo", 280, 385, 480, 435, order = 6, containerRowId = 2),
            com.example.parser.ScreenTextNode("Cra. 11a # 46C-28", 20, 440, 440, 480, order = 7, containerRowId = 2),
            com.example.parser.ScreenTextNode("1 min", 500, 440, 620, 480, order = 8, containerRowId = 2)
        )

        val rows = parser.segmentInDriveNodes(nodes)
        assertEquals(2, rows.size)

        val parsed = parser.parseInDriveSegmentedRows(rows, CaptureSource.ACCESSIBILITY)
        assertEquals(com.example.parser.InDriveScreenMode.LIST, parsed.screenMode)
        assertEquals(2, parsed.offers.size)
        assertEquals(8_000.0, parsed.offers[0].offeredFare!!, 0.01)
        assertEquals(2.2, parsed.offers[0].pickupDistanceKm!!, 0.01)
        assertEquals(60, parsed.offers[0].requestAgeSeconds)
        assertNull(parsed.offers[0].tripDistanceKm)

        assertEquals(11_400.0, parsed.offers[1].offeredFare!!, 0.01)
        assertEquals(2.5, parsed.offers[1].pickupDistanceKm!!, 0.01)
        assertEquals(60, parsed.offers[1].requestAgeSeconds)
        assertNull(parsed.offers[1].tripDistanceKm)
    }

    @Test
    fun `15_distinguishes inDrive DETAIL screen from LIST screen`() {
        val detailText = """
            inDrive
            Aceptar por COL$16,500
            3 min (~800 m) de ti
            12 min (4,6 km) recorrido
            Origen: Cl. 18a # 35-41
            Destino: Aeropuerto El Dorado
            Ofrece tu tarifa
            COL$18,000  COL$19,000
        """.trimIndent()

        val result = parser.parseInDriveScreen(detailText, CaptureSource.ACCESSIBILITY)

        assertEquals(com.example.parser.InDriveScreenMode.DETAIL, result.screenMode)
        assertEquals(1, result.offers.size)
        val offer = result.offers.first()
        assertFalse(offer.isListPreview)
        assertEquals(16_500.0, offer.offeredFare!!, 0.01)
        assertEquals(0.8, offer.pickupDistanceKm!!, 0.01)
        assertEquals(4.6, offer.tripDistanceKm!!, 0.01)
        assertEquals(15, offer.totalTimeMinutes)
    }

    @Test
    fun `16_parses inDrive DETAIL with badge map instead of trip line for time and distance`() {
        // Escenario real: en detalle, el badge del mapa dice "22 min / 11,5 km"
        // La tarjeta muestra: tarifa, ~2,2 km (recogida), "3 min" (antigüedad pasajero)
        val detailWithBadge = """
            inDrive
            Aceptar por COL$25,000
            Precio justo
            ~2,2 km
            3 min
            Del Centro Comercial Único 16-37
            a Libertadores (Comuna Oriente, Pereira, Risaralda)
            Pasajero: 4.91 ★
            (199)
            2 min
            22 min / 11,5 km
            Aceptar por COL$25,000
            Ofrece tu tarifa
            COL$26,150
            COL$27,500
            Cerrar
        """.trimIndent()

        val result = parser.parseInDriveScreen(detailWithBadge, CaptureSource.OCR)

        assertEquals(com.example.parser.InDriveScreenMode.DETAIL, result.screenMode)
        assertEquals(1, result.offers.size)
        val offer = result.offers.first()

        // Tarifa correcta
        assertEquals(25_000.0, offer.offeredFare!!, 0.01)
        assertEquals("COL$", offer.currencySymbol)

        // Recogida del badge de distancia aproximada
        assertEquals(2.2, offer.pickupDistanceKm!!, 0.01)

        // VÍAje del badge del mapa: 22 min / 11,5 km
        // IMPORTANTE: no confundir "3 min" o "2 min" (antigüedad pasajero) con tiempo de viaje
        assertEquals(22, offer.tripTimeMinutes)
        assertEquals(11.5, offer.tripDistanceKm!!, 0.01)

        // Recogida sin tiempo explícito (el badge solo da viaje, no recogida)
        assertNull(offer.pickupTimeMinutes)
        // El tiempo total es el tiempo del badge del mapa
        assertEquals(22, offer.estimatedMinutes)

        // Verificar que los tiempos de antigüedad NO se usaron
        // Con badge del mapa + tarifa + recogida + origen/destino, la completitud es COMPLETA
        assertEquals(OfferCompleteness.COMPLETA, offer.completeness)
        // Verificar que el badge del mapa fue detectado y usado
        assertTrue(offer.parserDiagnostics.contains("Badge mapa"))
    }
}
