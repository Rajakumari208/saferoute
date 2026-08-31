package com.example.saferoute;

import org.junit.Test;
import org.osmdroid.util.GeoPoint;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class RouteRepositoryTest {

    static class MockRoutingProvider implements RoutingProvider {
        private final boolean fail;

        public MockRoutingProvider(boolean fail) {
            this.fail = fail;
        }

        @Override
        public void calculateRoutes(GeoPoint origin, GeoPoint destination, RouteCallback callback) {
            if (fail) {
                callback.onFailure(new Exception("Network failure"));
            } else {
                List<List<GeoPoint>> routes = new ArrayList<>();
                List<GeoPoint> path = new ArrayList<>();
                path.add(origin);
                path.add(destination);
                routes.add(path);

                List<Double> distances = new ArrayList<>();
                distances.add(1200.0);

                List<Double> durations = new ArrayList<>();
                durations.add(600.0);

                callback.onSuccess(routes, distances, durations, new ArrayList<>(), "{\"status\":\"ok\"}");
            }
        }
    }

    @Test
    public void testFetchRoutesSuccess() {
        RouteRepository repo = new RouteRepository(new MockRoutingProvider(false));
        repo.calculateRoutes(new GeoPoint(0.0, 0.0), new GeoPoint(1.0, 1.0), new RoutingProvider.RouteCallback() {
            @Override
            public void onSuccess(List<List<GeoPoint>> routes, List<Double> distances, List<Double> durations, List<List<RouteStep>> steps, String rawResponse) {
                assertEquals(1, routes.size());
                assertEquals(1200.0, distances.get(0), 0.01);
                assertEquals(600.0, durations.get(0), 0.01);
            }

            @Override
            public void onFailure(Throwable t) {
                fail(t.getMessage());
            }
        });
    }

    @Test
    public void testFetchRoutesFailure() {
        RouteRepository repo = new RouteRepository(new MockRoutingProvider(true));
        repo.calculateRoutes(new GeoPoint(0.0, 0.0), new GeoPoint(1.0, 1.0), new RoutingProvider.RouteCallback() {
            @Override
            public void onSuccess(List<List<GeoPoint>> routes, List<Double> distances, List<Double> durations, List<List<RouteStep>> steps, String rawResponse) {
                fail("Should have failed");
            }

            @Override
            public void onFailure(Throwable t) {
                assertEquals("Network failure", t.getMessage());
            }
        });
    }
}
