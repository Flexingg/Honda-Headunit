package com.civic.shared

object ReleasePair {
    const val REPO="Flexingg/Honda-Headunit"
    const val PHONE="civic-companion.apk"
    const val CAR="civic-launcher.apk"
    private const val MAGIC=0x4356433100000000L
    fun announcement(code:Int)=MAGIC or code.toLong()
    fun reported(value:Long):Int?=value.toInt().takeIf { it>0 && announcement(it)==value }
    fun version(tag:String):Int?=tag.removePrefix("civic-").toIntOrNull()?.takeIf { it>0 && tag=="civic-$it" }
    fun validAsset(code:Int,name:String,url:String,digest:String):Boolean =
        name in listOf(PHONE,CAR) &&
        url=="https://github.com/$REPO/releases/download/civic-$code/$name" &&
        digest.matches(Regex("sha256:[a-f0-9]{64}"))
    fun label(installed:Int?,latest:Int)=when {
        installed==null -> "Check on Honda"
        installed<latest -> "Update available"
        installed==latest -> "Up to date"
        else -> "Installed build is newer"
    }
}
