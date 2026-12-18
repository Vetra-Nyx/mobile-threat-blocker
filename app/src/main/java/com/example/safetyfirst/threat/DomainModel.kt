package com.example.safetyfirst.threat

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp

/**
 * On-device logistic-regression classifier for domains, trained by ml/train.py.
 *
 * File layout (little-endian): "SFDM", featureVersion:i32, buckets:i32,
 * bias:f32, warnLogit:f32, blockLogit:f32, weights:f32[buckets].
 */
class DomainModel(
    private val weights: FloatArray,
    private val bias: Float,
    val warnLogit: Float,
    val blockLogit: Float,
) {
    /** Raw model output; higher means more likely malicious. */
    fun logit(domain: String): Double {
        var sum = bias.toDouble()
        for (i in DomainFeatures.indices(domain)) sum += weights[i].toDouble()
        return sum
    }

    /** 0..1 risk score, for display. */
    fun score(domain: String): Double = 1.0 / (1.0 + exp(-logit(domain)))

    fun classify(domain: String): Level {
        val l = logit(domain)
        return when {
            l >= blockLogit -> Level.HIGH
            l >= warnLogit -> Level.MEDIUM
            else -> Level.LOW
        }
    }

    enum class Level { LOW, MEDIUM, HIGH }

    companion object {
        fun load(input: InputStream): DomainModel {
            val bytes = input.use { it.readBytes() }
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4).also { buf.get(it) }
            require(String(magic, Charsets.US_ASCII) == "SFDM") { "Not a domain model file" }
            val version = buf.int
            require(version == DomainFeatures.FEATURE_VERSION) {
                "Model feature version $version does not match app (${DomainFeatures.FEATURE_VERSION})"
            }
            val buckets = buf.int
            require(buckets == DomainFeatures.NUM_BUCKETS) { "Unexpected bucket count $buckets" }
            val bias = buf.float
            val warn = buf.float
            val block = buf.float
            val weights = FloatArray(buckets)
            buf.asFloatBuffer().get(weights)
            return DomainModel(weights, bias, warn, block)
        }
    }
}
