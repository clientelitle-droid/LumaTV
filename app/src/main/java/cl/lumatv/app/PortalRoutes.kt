package cl.lumatv.app

import java.net.URI

/**
 * Endpoint inventory verified against the supplied RUCO TV APK.
 *
 * This deliberately contains route names only. Request payloads, signing,
 * device activation and token derivation must be implemented only after
 * their complete protocol has been independently verified.
 */
object RucoPortalRoutes {
    const val BASE_URL = "https://eajmnp.hcgv1dt8.com/api/portalCore"

    const val SN_TOKEN = "/v3/snToken"
    const val ACTIVATE = "/v8/active"
    const val LIVE_DATA = "/v6/getLiveData"
    const val START_LIVE = "/v4/startPlayLive"
    const val SLB_INFO = "/v15/getSlbInfo"
    const val COLUMN_CONTENTS = "/v3/getColumnContents"

    fun uri(path: String): URI {
        require(path.startsWith("/") && !path.startsWith("//")) {
            "PortalCore path must be an absolute API path"
        }
        return URI.create(BASE_URL + path)
    }
}

/**
 * XuperTV GM is a different APK/API revision. Keep its observed route
 * versions separate from RUCO so they cannot be accidentally interchanged.
 * Its active host is not assumed here; it must come from an authorized
 * configuration source.
 */
object XuperGmPortalRoutes {
    const val SN_TOKEN = "/v3/snToken"
    const val ACTIVATE = "/v8/active"
    const val LIVE_DATA = "/v7/getLiveData"
    const val START_LIVE = "/v5/startPlayLive"
    const val SLB_INFO_V15 = "/v15/getSlbInfo"
}
