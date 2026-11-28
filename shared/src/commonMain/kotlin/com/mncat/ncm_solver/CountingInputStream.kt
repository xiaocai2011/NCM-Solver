package com.mncat.ncm_solver

import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong

/**
 * 包装输入流并累计已读字节数，供解码进度条按字节显示真实进度。
 * 多个文件并发解码时各自包装、累加到同一个计数器（线程安全）。
 * Core.dump 的所有读取都走 read(byte[], off, len)，这里只需覆盖它。
 */
class CountingInputStream(
    private val source: InputStream,
    private val counter: AtomicLong
) : InputStream() {
    override fun read(): Int {
        val result = source.read()
        if (result != -1) counter.incrementAndGet()
        return result
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val result = source.read(b, off, len)
        if (result > 0) counter.addAndGet(result.toLong())
        return result
    }

    override fun close() {
        source.close()
    }
}
