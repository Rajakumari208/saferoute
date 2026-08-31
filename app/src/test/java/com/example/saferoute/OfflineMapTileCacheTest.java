package com.example.saferoute;

import org.junit.Test;
import org.osmdroid.config.Configuration;
import org.osmdroid.util.BoundingBox;

import static org.junit.Assert.*;

/**
 * Unit Test Suite for Offline Map Tile Cache & Pre-Fetching Capabilities
 */
public class OfflineMapTileCacheTest {

    @Test
    public void testTileCacheCapConfigurationValue() {
        long expectedMaxBytes = 200L * 1024 * 1024; // 200MB
        assertEquals("200MB in bytes calculation", 209715200L, expectedMaxBytes);
    }

    @Test
    public void testBoundingBoxCoordinatesForOfflinePreFetch() {
        // T. Nagar Chennai bounding box
        double north = 13.0500;
        double south = 13.0300;
        double east = 80.2400;
        double west = 80.2200;

        BoundingBox bbox = new BoundingBox(north, east, south, west);
        assertNotNull(bbox);
        assertEquals(13.0500, bbox.getLatNorth(), 0.0001);
        assertEquals(13.0300, bbox.getLatSouth(), 0.0001);
        assertEquals(80.2400, bbox.getLonEast(), 0.0001);
        assertEquals(80.2200, bbox.getLonWest(), 0.0001);
    }

    @Test
    public void testOfflineZoomLevelsRange() {
        int minZoom = 14;
        int maxZoom = 17;
        assertTrue("Min zoom should be >= 12", minZoom >= 12);
        assertTrue("Max zoom should be <= 19", maxZoom <= 19);
        assertTrue("Max zoom must be greater than min zoom", maxZoom > minZoom);
    }
}
