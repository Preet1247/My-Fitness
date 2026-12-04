package org.openband.companion.core.bluetooth.discovery

import java.util.UUID

/** How sure the identifier is. Order matters: higher ordinal = more certain. */
enum class Confidence {
    /** Nothing Xiaomi-related in the advertisement. */
    NONE,
    /** Xiaomi service data or manufacturer data only; could be any Xiaomi product (sensor, phone accessory). */
    POSSIBLE,
    /** Name matches a known band model, or the Xiaomi wearable service is advertised; one signal only. */
    LIKELY,
    /** A known model name and an independent Xiaomi BLE signal agree. */
    CONFIRMED,
}

/** Which independent signals matched; shown in the UI and diagnostics so identification is explainable. */
enum class Signal(val label: String) {
    NAME_PATTERN("model name"),
    PRODUCT_ID("Xiaomi product id"),
    SERVICE_UUID_FE95("Xiaomi service 0xFE95 advertised"),
    SERVICE_DATA_FE95("Xiaomi service data 0xFE95"),
    XIAOMI_MANUFACTURER("Xiaomi manufacturer data"),
}

data class Identification(
    val model: BandModel?,
    val confidence: Confidence,
    val signals: Set<Signal>,
    /** Decoded 0xFE95 service-data frame, if the device sent one. */
    val beacon: MiBeacon? = null,
) {
    /** Shown in the main "Nearby bands" list with an Add button. */
    val isCandidate: Boolean get() = confidence >= Confidence.LIKELY
    /** Xiaomi-related but not a known band: listed as "unrecognised" with an explanation. */
    val isUnrecognisedXiaomi: Boolean get() = model == null && confidence >= Confidence.POSSIBLE

    companion object { val NONE = Identification(null, Confidence.NONE, emptySet()) }
}

/**
 * Identifies bands from advertisements using several independent signals instead of the name alone, so a band that
 * advertises without the 0xFE95 UUID list (the 0.4 scan filter's blind spot) or with a localised/variant name is still found.
 * Model knowledge lives in [BandCatalog]; adding a model never requires changes here.
 */
class BandIdentifier(private val catalog: List<BandModel> = BandCatalog.models) {
    fun identify(ad: Advertisement): Identification {
        val signals = mutableSetOf<Signal>()
        if (ad.serviceUuids.any { it == XIAOMI_SERVICE }) signals += Signal.SERVICE_UUID_FE95
        if (ad.serviceData.keys.any { it == XIAOMI_SERVICE }) signals += Signal.SERVICE_DATA_FE95
        if (ad.manufacturerData.keys.any { it in XIAOMI_COMPANY_IDS }) signals += Signal.XIAOMI_MANUFACTURER

        val beacon = ad.serviceData[XIAOMI_SERVICE]?.let(MiBeacon::parse)
        // Mi Fitness identifies bands by product id (DEVICE_DISCOVERY.md); that is the strongest single signal.
        val byProduct = beacon?.let { b -> catalog.firstOrNull { b.productId in it.productIds } }
        if (byProduct != null) signals += Signal.PRODUCT_ID

        val name = ad.name?.trim().orEmpty()
        val byName = if (name.isEmpty()) null else catalog.firstOrNull { m -> m.matchesName(name) }
        if (byName != null) signals += Signal.NAME_PATTERN
        // A specific product-id match wins over a generic name match.
        val model = byProduct ?: byName

        val xiaomiSignal = signals.any { it != Signal.NAME_PATTERN && it != Signal.PRODUCT_ID }
        val confidence = when {
            byProduct != null -> Confidence.CONFIRMED
            model != null && xiaomiSignal -> Confidence.CONFIRMED
            model != null -> Confidence.LIKELY
            // Pre-0.5 behaviour kept: the wearable service in the UUID list is treated as a band of unknown model.
            Signal.SERVICE_UUID_FE95 in signals -> Confidence.LIKELY
            xiaomiSignal -> Confidence.POSSIBLE
            else -> Confidence.NONE
        }
        return if (confidence == Confidence.NONE) Identification.NONE else Identification(model, confidence, signals, beacon)
    }

    companion object {
        /** Mi/Xiaomi BLE service 0xFE95 (SIG-assigned to Xiaomi). VERIFIED in Mi Fitness, BLE_PROTOCOL.md section 2. */
        val XIAOMI_SERVICE: UUID = UUID.fromString("0000fe95-0000-1000-8000-00805f9b34fb")

        /**
         * Bluetooth SIG company identifier 0x038F, Xiaomi (public SIG assigned-numbers list, INFERRED from memory).
         * Mi Fitness does NOT use it for bands (DEVICE_DISCOVERY.md 2.7); kept only as a weak supporting signal.
         */
        val XIAOMI_COMPANY_IDS: Set<Int> = setOf(0x038F)
    }
}
