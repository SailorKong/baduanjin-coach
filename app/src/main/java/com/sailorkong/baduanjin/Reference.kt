package com.sailorkong.baduanjin

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Reference
private constructor(private val frames: Array<Features>, private val fps: Int, val scale: Scale) {
    fun at(sourceMs: Long) =
        frames[(sourceMs * fps / 1000).coerceIn(0, frames.lastIndex.toLong()).toInt()]

    fun hold(ms: Long) = Features.median((-5..5).map { at(ms + it * 40L) })

    companion object {
        fun read(source: InputStream): Reference {
            val data = ByteBuffer.wrap(source.use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
            require(data.int == 0x31474e41) { "Invalid feature file" }
            val n = data.int
            val fps = data.int
            val size = data.int
            require(size == Metric.entries.size && fps == 25 && n in 18190..18220)
            val scale = Scale(data.float, data.float, data.float, data.float, data.float)
            val frames = Array(n) { Features(FloatArray(size) { data.float }) }
            return Reference(frames, fps, scale)
        }
    }
}
