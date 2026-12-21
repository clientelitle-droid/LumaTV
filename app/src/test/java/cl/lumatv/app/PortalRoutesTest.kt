package cl.lumatv.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PortalRoutesTest {
    @Test
    fun rucoRoutesUseObservedVersions() {
        assertEquals("/v6/getLiveData", RucoPortalRoutes.LIVE_DATA)
        assertEquals("/v4/startPlayLive", RucoPortalRoutes.START_LIVE)
        assertEquals("/v15/getSlbInfo", RucoPortalRoutes.SLB_INFO)
    }

    @Test
    fun xuperGmRoutesRemainSeparate() {
        assertEquals("/v7/getLiveData", XuperGmPortalRoutes.LIVE_DATA)
        assertEquals("/v5/startPlayLive", XuperGmPortalRoutes.START_LIVE)
    }

    @Test
    fun rucoUriUsesConfiguredPortalHost() {
        assertEquals(
            "https://eajmnp.hcgv1dt8.com/api/portalCore/v3/snToken",
            RucoPortalRoutes.uri(RucoPortalRoutes.SN_TOKEN).toString()
        )
    }
}
