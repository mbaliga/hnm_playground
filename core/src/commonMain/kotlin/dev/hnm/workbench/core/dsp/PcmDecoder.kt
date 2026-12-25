package dev.hnm.workbench.core.dsp

/** The raw sample layouts that platform audio decoders hand back. All are little-endian. */
enum class PcmEncoding(val bytes: Int) { UINT8(1), INT16(2), INT24(3), INT32(4), FLOAT32(4) }

/** Interleaved PCM bytes to a mono float signal in -1..1. */
object PcmDecoder {
    fun toMono(data: ByteArray, encoding: PcmEncoding, channels: Int): FloatArray {
        require(channels in 1..32) { "Unsupported channel count" }
        val frameBytes = encoding.bytes * channels
        return FloatArray(data.size / frameBytes) { frame ->
            var sum = 0.0
            for (c in 0 until channels) sum += sample(data, frame * frameBytes + c * encoding.bytes, encoding)
            (sum / channels).coerceIn(-1.0, 1.0).toFloat()
        }
    }

    private fun sample(d: ByteArray, at: Int, encoding: PcmEncoding): Double {
        fun u(i: Int) = d[at + i].toInt() and 0xFF
        return when (encoding) {
            PcmEncoding.UINT8 -> (u(0) - 128) / 128.0
            PcmEncoding.INT16 -> ((d[at + 1].toInt() shl 8) or u(0)) / 32_768.0
            PcmEncoding.INT24 -> ((d[at + 2].toInt() shl 16) or (u(1) shl 8) or u(0)) / 8_388_608.0
            PcmEncoding.INT32 -> ((d[at + 3].toInt() shl 24) or (u(2) shl 16) or (u(1) shl 8) or u(0)) / 2_147_483_648.0
            PcmEncoding.FLOAT32 -> {
                val v = Float.fromBits((d[at + 3].toInt() shl 24) or (u(2) shl 16) or (u(1) shl 8) or u(0))
                if (v.isNaN()) 0.0 else v.toDouble()
            }
        }
    }
}
