package com.example.safetyfirst.threat

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * The model is trained in Python and run in Kotlin. If the two disagree on how a
 * domain becomes features, the model silently gives garbage. ml/train.py writes
 * model_fixture.tsv (domain, feature indices, score); this test replays it.
 */
class DomainModelParityTest {
    private val model = File("src/main/assets/model/domain_model.bin").inputStream().use { DomainModel.load(it) }

    private val fixture = javaClass.classLoader!!.getResourceAsStream("model_fixture.tsv")!!
        .bufferedReader().readLines().filter { it.isNotBlank() }.map { it.split('\t') }

    @Test
    fun featureIndicesMatchPython() {
        for ((domain, indices, _) in fixture) {
            val expected = if (indices.isEmpty()) IntArray(0) else indices.split(',').map { it.toInt() }.toIntArray()
            assertArrayEquals("indices for $domain", expected, DomainFeatures.indices(domain))
        }
    }

    @Test
    fun scoresMatchPython() {
        for ((domain, _, logit) in fixture) {
            assertEquals("logit for $domain", logit.toDouble(), model.logit(domain), 1e-4)
        }
    }

    @Test
    fun thresholdsAreOrdered() {
        assert(model.blockLogit > model.warnLogit) { "block threshold must be stricter than warn" }
    }
}
