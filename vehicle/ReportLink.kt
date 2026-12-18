package com.civic.discovery

// Set by the launcher. The standalone app remains offline.
object ReportLink {
    var send: ((String) -> String)? = null
    var gps: (() -> Float?)? = null
    var status = ""
}
