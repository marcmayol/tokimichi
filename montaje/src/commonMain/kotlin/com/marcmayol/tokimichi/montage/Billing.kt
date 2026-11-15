package com.marcmayol.tokimichi.montage

import kotlinx.serialization.Serializable

/**
 * El cobro: se paga cada película o álbum que se genera, y lo pagado se queda en la cuenta para
 * siempre. Los 3 reintentos de la IA van incluidos.
 *
 * DESACTIVADO mientras estamos en pruebas: [Billing.gate] deja pasar todo gratis. Para activarlo
 * hará falta una pasarela real ([PaymentGate]) y poner [Billing.ENABLED] a true.
 */
@Serializable
enum class Product { MOVIE, ALBUM }

@Serializable
data class Price(val product: Product, val cents: Int, val currency: String = "EUR")

sealed class PaymentDecision {
    /** Se puede fabricar. [receipt] queda guardado con el resultado. */
    data class Allowed(val receipt: String) : PaymentDecision()
    data class Refused(val reason: String) : PaymentDecision()
}

interface PaymentGate {
    /**
     * Comprueba el pago de un encargo. [jobHash] identifica el encargo: si se pide dos veces el
     * mismo, se cobra una sola.
     */
    suspend fun authorize(userId: String, product: Product, jobHash: String, receipt: String?): PaymentDecision
}

/** Mientras estamos en pruebas: todo gratis, con un recibo que lo dice. */
object FreeWhileTesting : PaymentGate {
    override suspend fun authorize(userId: String, product: Product, jobHash: String, receipt: String?) =
        PaymentDecision.Allowed("prueba-gratis:$jobHash")
}

object Billing {
    /** Apagado en pruebas. No encender sin una pasarela real detrás. */
    const val ENABLED = false

    /** Precios provisionales, sin decidir: solo para que el flujo tenga dónde mirar. */
    val prices = listOf(Price(Product.MOVIE, 0), Price(Product.ALBUM, 0))

    fun gate(real: PaymentGate? = null): PaymentGate =
        if (ENABLED) requireNotNull(real) { "El cobro está activado pero no hay pasarela" } else FreeWhileTesting
}

/**
 * Un encargo: lo que la app enviará al servidor en la fase 3. Va junto con experiencias.json
 * (solo esa experiencia) y los archivos de los momentos que no se han quitado.
 */
@Serializable
data class JobRequest(
    val experienceId: String,
    val product: Product,
    val styleId: String,
    val language: String,
    /** Momentos que el usuario no quiere en este producto. */
    val excluded: Set<String> = emptySet(),
    /** El justificante de la tienda; null mientras el cobro esté apagado. */
    val receipt: String? = null,
)
