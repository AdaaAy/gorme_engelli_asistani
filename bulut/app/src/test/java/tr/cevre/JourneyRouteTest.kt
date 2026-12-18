package tr.cevre

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test

class JourneyRouteTest {
    @Test fun decodesEncodedGooglePolyline() {
        val points = decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, points.size)
        assertEquals(38.5, points.first().latitude, 0.00001)
        assertEquals(-120.2, points.first().longitude, 0.00001)
        assertEquals(43.252, points.last().latitude, 0.00001)
    }

    @Test fun progressionRequiresIndependentFixesAndSuspendsOffRoute() {
        val a = LatLng(38.0, 27.0)
        val b = LatLng(38.0006, 27.0)
        val c = LatLng(38.0012, 27.0)
        val route = JourneyRoute(listOf(a, b, c), listOf(
            RouteStep("İlerle", listOf(a, b), false),
            RouteStep("Sola dön", listOf(b, c), false)
        ), 134, 100)
        assertEquals(R.string.route_off_route, RouteProgress(route).update(c, 1).status)
        val progress = RouteProgress(route)
        assertEquals("", progress.update(a, 1).instruction)
        assertEquals("", progress.update(a, 1).instruction)
        assertEquals("İlerle", progress.update(a, 2).instruction)
        assertEquals("İlerle", progress.update(b, 3).instruction)
        assertEquals("İlerle", progress.update(b, 3).instruction)
        assertEquals("Sola dön", progress.update(b, 4).instruction)
        assertEquals(R.string.route_off_route, progress.update(LatLng(38.1, 27.1), 5).status)
        assertEquals("", progress.update(b, 6).instruction)
        assertEquals("Sola dön", progress.update(b, 7).instruction)
        assertFalse(progress.update(c, 8).finished)
        assertTrue(progress.update(c, 9).finished)
    }
}
