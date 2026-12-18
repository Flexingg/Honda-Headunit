package com.civic.shared

import java.io.*
data class ListItem(val id:String,val name:String)
data class Reply(val note:String,val entries:List<ListItem> = emptyList(),val offset:Int = -1,val more:Boolean=false) {
    fun write(out: DataOutputStream) {
        out.writeUTF(note.take(140))
        out.writeInt(offset)
        out.writeBoolean(more)
        out.writeByte(minOf(entries.size,20))
        for (item in entries.take(20)) {
            out.writeUTF(item.id.take(40))
            out.writeUTF(item.name.take(90))
        }
    }
    companion object {
        fun read(src: DataInputStream): Reply {
            val note=src.readUTF().take(140)
            val offset=src.readInt()
            val more=src.readBoolean()
            val n=src.readUnsignedByte()
            if(n>20 || offset !in -1..100000) throw IOException()
            return Reply(note,List(n) { ListItem(src.readUTF().take(40),src.readUTF().take(90)) },offset,more)
        }
    }
}
