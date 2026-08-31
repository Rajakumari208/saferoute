package com.example.saferoute;

import org.junit.Before;
import org.junit.Test;
import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;

import static org.junit.Assert.*;

public class ChennaiZoneCrimeProviderTest {

    private ChennaiZoneCrimeProvider provider;

    @Before
    public void setUp() {
        provider = ChennaiZoneCrimeProvider.getInstance();
    }

    @Test
    public void testSouthChennaiZoneResolution() {
        // T. Nagar / Adyar (13.0405° N, 80.2337° E)
        GeoPoint tNagarPoint = new GeoPoint(13.0405, 80.2337);
        ChennaiZoneCrimeProvider.ZoneMatchResult match = provider.matchZone(tNagarPoint);

        assertNotNull(match);
        assertEquals("chennai_south", match.zone.id);
        assertEquals(78.0, match.baselineScore, 0.01);

        Double baseline = provider.getZoneCrimeBaseline(tNagarPoint);
        assertNotNull(baseline);
        assertEquals(78.0, baseline, 0.01);
    }

    @Test
    public void testNorthChennaiZoneResolution() {
        // Royapuram / Tondiarpet (13.1137° N, 80.2882° E)
        GeoPoint royapuramPoint = new GeoPoint(13.1137, 80.2882);
        ChennaiZoneCrimeProvider.ZoneMatchResult match = provider.matchZone(royapuramPoint);

        assertNotNull(match);
        assertEquals("chennai_north", match.zone.id);
        assertEquals(58.0, match.baselineScore, 0.01);
    }

    @Test
    public void testTambaramZoneResolution() {
        // Tambaram (12.9249° N, 80.1278° E)
        GeoPoint tambaramPoint = new GeoPoint(12.9249, 80.1278);
        ChennaiZoneCrimeProvider.ZoneMatchResult match = provider.matchZone(tambaramPoint);

        assertNotNull(match);
        assertEquals("tambaram", match.zone.id);
        assertEquals(82.0, match.baselineScore, 0.01);
    }

    @Test
    public void testOutsideChennaiGracefulFallback() {
        // New Delhi (28.6139° N, 77.2090° E)
        GeoPoint delhiPoint = new GeoPoint(28.6139, 77.2090);
        Double delhiBaseline = provider.getZoneCrimeBaseline(delhiPoint);

        assertNull(delhiBaseline);

        // Compute score outside Chennai -> CrimeScore must fall back to 70.0
        SafetyScoreEngine.SegmentSafetyResult result = SafetyScoreEngine.getInstance().computePointScore(
                delhiPoint, new ArrayList<>(), new ArrayList<>(), new ArrayList<>()
        );
        assertNotNull(result);
        assertEquals(70.0, result.crimeScore, 0.01);
    }
}
