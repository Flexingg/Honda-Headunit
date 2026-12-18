package com.civic.shared

import java.io.*
import java.security.MessageDigest
import java.util.UUID

/** Independent of the telemetry protocol so even a new Companion can update an old launcher. */
object UpdatePipe {
    val uuid: UUID = UUID.fromString("de85bc77-858c-4727-9469-ef3437be4461")
    const val LIMIT = 16*1024*1024
    private const val HEADER = 0x43555031
    private fun copy(src: InputStream,out: OutputStream,count: Int,progress: (Int)->Unit): ByteArray {
        if (count !in 1..LIMIT) throw IOException("Invalid APK size")
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(8192)
        var done = 0
        while (done < count) {
            val n = src.read(buf,0,minOf(count-done,buf.size))
            if (n<=0) throw EOFException()
            digest.update(buf,0,n)
            out.write(buf,0,n)
            done+=n
            progress(done*100/count)
        }
        return digest.digest()
    }
    fun send(src: InputStream,size: Int,out: DataOutputStream,progress: (Int)->Unit) {
        out.writeInt(HEADER)
        out.writeInt(size)
        out.write(copy(src,out,size,progress))
        out.flush()
    }
    fun receive(input: DataInputStream,out: OutputStream,progress: (Int)->Unit) {
        if (input.readInt()!=HEADER) throw IOException("Wrong transfer")
        val digest = copy(input,out,input.readInt(),progress)
        val hash = ByteArray(32)
        input.readFully(hash)
        if (!MessageDigest.isEqual(hash,digest)) throw IOException("Checksum mismatch")
    }
}
