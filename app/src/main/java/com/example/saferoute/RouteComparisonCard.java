package com.example.saferoute;

import java.util.List;

public class RouteComparisonCard {
    public String title;
    public String modeName;
    public int score;
    public double distance;
    public double duration;
    public List<String> reasons;
    public int routeIndex;
    public boolean isFallbackRoute;
    public String routeExplanation;

    public RouteComparisonCard(String title, String modeName, int score, double distance, double duration, List<String> reasons, int routeIndex) {
        this(title, modeName, score, distance, duration, reasons, routeIndex, false, null);
    }

    public RouteComparisonCard(String title, String modeName, int score, double distance, double duration, List<String> reasons, int routeIndex, boolean isFallbackRoute, String routeExplanation) {
        this.title = isFallbackRoute ? "🟡 Basic routing — safety data unavailable" : title;
        this.modeName = modeName;
        this.score = isFallbackRoute ? -1 : score;
        this.distance = distance;
        this.duration = duration;
        this.reasons = reasons;
        this.routeIndex = routeIndex;
        this.isFallbackRoute = isFallbackRoute;
        this.routeExplanation = routeExplanation;
    }
}
