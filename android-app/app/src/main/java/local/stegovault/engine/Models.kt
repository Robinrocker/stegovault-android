package local.stegovault.engine

import org.json.JSONObject

const val ERR_NO_HEADER = "NO_STEGO_HEADER"
const val ERR_WRONG_PASSPHRASE = "WRONG_PASSPHRASE_OR_CORRUPTED"
const val ERR_INVALID_IMAGE = "INVALID_IMAGE"
const val ERR_BAD_RESPONSE = "BAD_ENGINE_RESPONSE"

data class CarrierInfo(
    val ok: Boolean,
    val width: Int = 0,
    val height: Int = 0,
    val maxPayloadBytes: Long = 0,
    val hasStegoHeader: Boolean = false,
    val headerVersion: Int = 0,
    val embeddedBytes: Long = 0,
    val error: String = "",
)

data class ExtractResult(
    val ok: Boolean,
    val secretText: String = "",
    val payloadBytes: Long = 0,
    val bitsPerChannel: Int = 0,
    val elapsedMs: Double = 0.0,
    val error: String = "",
)

data class Fidelity(
    val ok: Boolean,
    val psnrDb: Double = 0.0,
    val maxChannelDiff: Int = 0,
    val modifiedChannelsPct: Double = 0.0,
)

/** 引擎返回的 JSON 解析；任何格式问题都归一为 ok=false，不抛异常。 */
object EngineJson {
    fun carrier(json: String): CarrierInfo = runCatching {
        val o = JSONObject(json)
        CarrierInfo(
            ok = o.getBoolean("ok"),
            width = o.optInt("width"),
            height = o.optInt("height"),
            maxPayloadBytes = o.optLong("maxPayloadBytes"),
            hasStegoHeader = o.optBoolean("hasStegoHeader"),
            headerVersion = o.optInt("headerVersion"),
            embeddedBytes = o.optLong("embeddedBytes"),
            error = o.optString("error"),
        )
    }.getOrElse { CarrierInfo(ok = false, error = ERR_BAD_RESPONSE) }

    fun extract(json: String): ExtractResult = runCatching {
        val o = JSONObject(json)
        ExtractResult(
            ok = o.getBoolean("ok"),
            secretText = o.optString("secretText"),
            payloadBytes = o.optLong("payloadBytes"),
            bitsPerChannel = o.optInt("bitsPerChannel"),
            elapsedMs = o.optDouble("elapsedMs", 0.0),
            error = o.optString("error"),
        )
    }.getOrElse { ExtractResult(ok = false, error = ERR_BAD_RESPONSE) }

    fun fidelity(json: String): Fidelity = runCatching {
        val o = JSONObject(json)
        Fidelity(
            ok = o.getBoolean("ok"),
            psnrDb = o.optDouble("psnrDb", 0.0),
            maxChannelDiff = o.optInt("maxChannelDiff"),
            modifiedChannelsPct = o.optDouble("modifiedChannelsPct", 0.0),
        )
    }.getOrElse { Fidelity(ok = false) }
}
