package dev.crossbeat.wear

import org.json.JSONObject
import java.io.File

/** Loads protocol/testvectors/vectors.json (tests run from the module directory, wear/app). */
object TestVectors {
    val json: JSONObject by lazy {
        val candidates = listOf(
            File("../../protocol/testvectors/vectors.json"),
            File("../protocol/testvectors/vectors.json"),
            File("protocol/testvectors/vectors.json"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("vectors.json not found from ${File(".").absolutePath}")
        JSONObject(file.readText(Charsets.UTF_8))
    }
}

fun String.hexToBytes(): ByteArray {
    require(length % 2 == 0) { "odd hex length" }
    return ByteArray(length / 2) { i -> substring(2 * i, 2 * i + 2).toInt(16).toByte() }
}

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }

fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
