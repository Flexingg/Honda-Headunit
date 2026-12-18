package com.civic.discovery
import java.io.*
import org.junit.Assert.*
import org.junit.Test
import com.civic.shared.UpdatePipe

class UpdateTest {
    private val apk = ByteArray(1800021) { it.toByte() }
    private fun packet() = ByteArrayOutputStream().apply {
        UpdatePipe.send(apk.inputStream(),apk.size,DataOutputStream(this)) {}
    }.toByteArray()
    private fun read(bytes: ByteArray) = ByteArrayOutputStream().apply {
        UpdatePipe.receive(DataInputStream(bytes.inputStream()),this) {}
    }.toByteArray()
    @Test fun full() = assertArrayEquals(apk,read(packet()))
    @Test(expected=IOException::class) fun corrupt() { read(packet().apply { this[300]=1 }) }
    @Test(expected=IOException::class) fun truncate() { read(packet().copyOf(2000)) }
    @Test(expected=IOException::class) fun size() { read(packet().apply { this[4]=127 }) }
}
