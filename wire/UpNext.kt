package com.civic.shared

import java.io.*

data class Upcoming(val title: String, val artist: String)
data class UpNext(val note: String, val rows: List<Upcoming> = emptyList()) {
    fun write(out: DataOutputStream) {
        out.writeUTF(note.take(140))
        out.writeByte(minOf(rows.size,LIMIT))
        for (row in rows.take(LIMIT)) {
            out.writeUTF(row.title.take(90))
            out.writeUTF(row.artist.take(80))
        }
    }
    companion object {
        const val LIMIT = 10
        fun read(input: DataInputStream): UpNext {
            val note = input.readUTF()
            val size = input.readUnsignedByte()
            if (size > LIMIT || note.length > 140) throw IOException("Invalid queue")
            return UpNext(note,List(size) {
                val title = input.readUTF()
                val artist = input.readUTF()
                if (title.length > 90 || artist.length > 80) throw IOException("Invalid track")
                Upcoming(title,artist)
            })
        }

        // Android queues can contain history. Never guess which items are upcoming.
        fun afterCurrent(items: List<Pair<Long,Upcoming>>, active: Long, title: String, artist: String): List<Upcoming> {
            val index = if (active != -1L) items.indexOfFirst { it.first == active }
            else items.indices.singleOrNull {
                val item = items[it].second
                title.isNotBlank() && title.equals(item.title,true) &&
                    (artist.isBlank() || item.artist.isBlank() || artist.equals(item.artist,true))
            } ?: -1
            if (index < 0) return emptyList()
            return items.asSequence().drop(index+1).map { it.second }.filter { it.title.isNotBlank() }.take(LIMIT).toList()
        }
    }
}
