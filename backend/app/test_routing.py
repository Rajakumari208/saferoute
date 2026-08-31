import sys
import os
from unittest.mock import MagicMock

# Adjust path to import app modules correctly
sys.path.append(os.path.dirname(os.path.abspath(__file__)))

# Prevent database connection or tables creation on import
import models
models.Base = MagicMock()

import database
database.run_migrations_and_seed = MagicMock()
database.SessionLocal = MagicMock()

import pytest
from fastapi.testclient import TestClient
from main import app
from database import get_db
from models import ConfigScoringWeights, ConfigNormalizationBounds, RoadSegment

# Mock database dependency
def override_get_db():
    db = MagicMock()
    
    mock_weights_day = MagicMock()
    mock_weights_day.profile_name = "day"
    mock_weights_day.w_lighting = 0.25
    mock_weights_day.w_crowd = 0.35
    mock_weights_day.w_crime = 0.20
    mock_weights_day.w_road_structure = 0.20

    mock_weights_night = MagicMock()
    mock_weights_night.profile_name = "night"
    mock_weights_night.w_lighting = 0.40
    mock_weights_night.w_crowd = 0.15
    mock_weights_night.w_crime = 0.25
    mock_weights_night.w_road_structure = 0.20

    mock_bound_lighting = MagicMock()
    mock_bound_lighting.factor_type = "lighting"
    mock_bound_lighting.min_val = 0.0
    mock_bound_lighting.max_val = 10.0

    mock_bound_crowd = MagicMock()
    mock_bound_crowd.factor_type = "crowd"
    mock_bound_crowd.min_val = 0.0
    mock_bound_crowd.max_val = 10.0

    mock_bound_crime = MagicMock()
    mock_bound_crime.factor_type = "crime"
    mock_bound_crime.min_val = 0.0
    mock_bound_crime.max_val = 20.0

    def mock_query(model):
        q = MagicMock()
        q.filter.return_value = q
        q.order_by.return_value = q
        if model is ConfigScoringWeights:
            q.all.return_value = [mock_weights_day, mock_weights_night]
        elif model is ConfigNormalizationBounds:
            q.all.return_value = [mock_bound_lighting, mock_bound_crowd, mock_bound_crime]
        elif model is RoadSegment:
            mock_seg = MagicMock()
            mock_seg.id = 1
            mock_seg.lit = "yes"
            mock_seg.has_sidewalk = "yes"
            mock_seg.isolation_score = 10.0
            mock_seg.night_light_radiance = 5.0
            mock_seg.length_m = 500.0
            q.get.return_value = mock_seg
        else:
            q.all.return_value = []
            q.scalar.return_value = 0.0
            q.first.return_value = None
        return q

    db.query.side_effect = mock_query
    yield db

app.dependency_overrides[get_db] = override_get_db

# Mock external OSRM client response
async def mock_get_osrm_routes(origin, dest):
    return [
        {
            "geometry": {
                "type": "LineString",
                "coordinates": [[-122.4194, 37.7749], [-122.4200, 37.7755]]
            },
            "duration": 500.0,
            "distance": 800.0
        },
        {
            "geometry": {
                "type": "LineString",
                "coordinates": [[-122.4194, 37.7749], [-122.4210, 37.7760]]
            },
            "duration": 600.0,
            "distance": 1000.0
        }
    ]

# Override snapping and segment details to be independent of PostGIS
import routes.routing
routes.routing.get_osrm_routes = mock_get_osrm_routes
routes.routing.snap_geometry_to_segments = lambda db, geom: [1]
routes.routing.get_segment_details = lambda db, seg_id: {
    "geometry": {
        "type": "LineString",
        "coordinates": [[-122.4194, 37.7749], [-122.4200, 37.7755]]
    },
    "distance_m": 800.0,
    "duration_s": 500.0
}

client = TestClient(app)

def test_calculate_routes_safety_first():
    response = client.post(
        "/routes/calculate",
        json={
            "origin": {"lat": 37.7749, "lon": -122.4194},
            "destination": {"lat": 37.7755, "lon": -122.4200},
            "preference": "safety_first"
        }
    )
    assert response.status_code == 200
    data = response.json()
    assert "routes" in data
    assert len(data["routes"]) == 2
    assert data["preference"] == "safety_first"
    
    # Check fields
    r0 = data["routes"][0]
    assert "safety_score" in r0
    assert "safety_confidence" in r0
    assert "explanation" in r0
    assert "segments" in r0

def test_calculate_routes_time_first():
    response = client.post(
        "/routes/calculate",
        json={
            "origin": {"lat": 37.7749, "lon": -122.4194},
            "destination": {"lat": 37.7755, "lon": -122.4200},
            "preference": "time_first"
        }
    )
    assert response.status_code == 200
    data = response.json()
    assert data["preference"] == "time_first"

def test_analyze_route():
    response = client.post(
        "/routes/analyze",
        json={
            "geometry": {
                "type": "LineString",
                "coordinates": [[-122.4194, 37.7749], [-122.4200, 37.7755]]
            }
        }
    )
    assert response.status_code == 200
    data = response.json()
    assert "safety_score" in data
    assert "safety_confidence" in data
    assert "explanation" in data
    assert "segments" in data

def test_get_segment_safety():
    response = client.get("/routes/segments/1/safety")
    assert response.status_code == 200
    data = response.json()
    assert data["segment_id"] == 1
    assert "score" in data
    assert "factors" in data
    assert "lighting" in data["factors"]
    assert data["factors"]["lighting"]["freshness"] == "CACHED"
    assert data["factors"]["traffic"]["freshness"] == "UNAVAILABLE"

def test_websocket_rerouting():
    with client.websocket_connect("/ws/trips/test_client") as websocket:
        # 1. Send TripStarted event
        websocket.send_json({
            "type": "TripStarted",
            "tripId": "trip_123",
            "route_geometry": {
                "type": "LineString",
                "coordinates": [[-122.4194, 37.7749], [-122.4200, 37.7755]]
            },
            "origin": {"lat": 37.7749, "lon": -122.4194},
            "destination": {"lat": 37.7755, "lon": -122.4200},
            "safety_score": 82.0,
            "duration_s": 500.0,
            "distance_m": 800.0
        })
        
        # 2. Send CommunityReportCreated event (which occurs near the route)
        websocket.send_json({
            "type": "CommunityReportCreated",
            "report": {
                "lat": 37.7750,
                "lon": -122.4195,
                "type": "incident"
            }
        })
        
        # 3. Receive recommendation message
        resp = websocket.receive_json()
        assert resp["type"] == "RerouteRecommended"
        assert resp["tripId"] == "trip_123"
        assert resp["alternative_safety"] == 85.0
        assert "alternative_route" in resp

def test_create_and_merge_reports():
    # 1. Post a new safety report
    response = client.post(
        "/community/report",
        json={
            "category": "accident",
            "description": "Car crash on main street",
            "lat": 37.7749,
            "lon": -122.4194,
            "reporter_id": "user_abc"
        }
    )
    assert response.status_code == 200
    data = response.json()
    assert data["category"] == "accident"
    assert data["verification_state"] == "Submitted"
    assert abs(data["confidence"] - 0.5) < 0.01
    report_id = data["id"]

    # 2. Post a duplicate report nearby (50m away)
    response_dup = client.post(
        "/community/report",
        json={
            "category": "accident",
            "description": "Accident block",
            "lat": 37.7750,
            "lon": -122.4195,
            "reporter_id": "user_def"
        }
    )
    assert response_dup.status_code == 200
    data_dup = response_dup.json()
    assert data_dup["id"] == report_id
    assert data_dup["confirmation_count"] == 1
    assert abs(data_dup["confidence"] - 0.65) < 0.01
    assert data_dup["verification_state"] == "Pending"

def test_confirm_and_dispute_flows():
    # 1. Create a fresh report
    response = client.post(
        "/community/report",
        json={
            "category": "lighting_problem",
            "description": "Dark alleyway",
            "lat": 40.7128,
            "lon": -74.0060,
            "reporter_id": "user_1"
        }
    )
    data = response.json()
    r_id = data["id"]
    
    # 2. Confirm to promote to Verified
    client.post(f"/community/report/{r_id}/confirm")
    client.post(f"/community/report/{r_id}/confirm")
    resp_conf = client.post(f"/community/report/{r_id}/confirm")
    data_conf = resp_conf.json()
    assert data_conf["verification_state"] == "Verified"
    assert data_conf["confirmation_count"] == 3
    assert abs(data_conf["confidence"] - 0.95) < 0.01

    # 3. Dispute to drop confidence
    resp_disp = client.post(f"/community/report/{r_id}/dispute")
    data_disp = resp_disp.json()
    assert data_disp["dispute_count"] == 1
    assert abs(data_disp["confidence"] - 0.75) < 0.01

def test_route_impact_evaluation():
    # 1. Create report
    response = client.post(
        "/community/report",
        json={
            "category": "unsafe_area",
            "description": "High crime zone warning",
            "lat": 34.0522,
            "lon": -118.2437,
            "reporter_id": "user_2"
        }
    )
    r_id = response.json()["id"]

    # 2. Query impact
    response_impact = client.get(f"/community/report/{r_id}/impact")
    assert response_impact.status_code == 200
    data_imp = response_impact.json()
    assert data_imp["original_safety"] == 82.0
    assert data_imp["degraded_safety"] == 74.0
    assert "alternative_route" in data_imp

def test_ai_route_explanation():
    from engine.ai import ai_engine
    route_data = {
        "explanation": {
            "positive_reasons": ["Well-lit streets", "Low crime indicators"],
            "negative_reasons": [],
            "tradeoff_message": "+3 min detour duration"
        }
    }
    explanation = ai_engine.explain_route(route_data, "safety_first")
    assert "safety_first" in explanation["explanation"]
    assert "Well-lit streets" in explanation["explanation"]
    assert "+3 min detour" in explanation["explanation"]

def test_ai_community_trust():
    from engine.ai import ai_engine
    reports = [
        {"category": "accident", "lat": 37.7749, "lon": -122.4194},
        {"category": "accident", "lat": 37.7750, "lon": -122.4195}  # Duplicate ~15m away
    ]
    trust = ai_engine.evaluate_community_trust(reports)
    assert trust["duplicate_probability"] == 0.90
    assert trust["classification"] == "duplicate"
    assert trust["confidence_adjustment"] == 0.15

def test_ai_emergency_message_context():
    from engine.ai import ai_engine
    context = {
        "location": "37.7749, -122.4194",
        "battery": "85",
        "network": "LTE"
    }
    msg = ai_engine.generate_emergency_message(context)
    assert "SafeRoute SOS:" in msg
    assert "37.7749, -122.4194" in msg
    assert "85%" in msg
    assert "LTE" in msg

def test_ai_compare_routes():
    from engine.ai import ai_engine
    route_a = {"safety_score": 85.0, "duration_s": 600.0}
    route_b = {"safety_score": 70.0, "duration_s": 500.0}
    comparison = ai_engine.compare_routes(route_a, route_b)
    assert "higher safety score" in comparison
    assert "Route A" in comparison
    assert "85" in comparison

def test_ml_feature_extraction():
    from engine.pipeline import pipeline_engine
    segment = {
        "segment_id": "seg_123",
        "geometry": {"coordinates": [[-122.4194, 37.7749]]},
        "lighting": 0.8,
        "incidents": 2,
        "incident_severity": 0.4
    }
    weather = {"score": 0.9}
    traffic = {"score": 0.95}
    reports = [
        {"category": "accident", "confidence": 0.8},
        {"category": "lighting_problem", "confidence": 0.6}
    ]
    features = pipeline_engine.extract_features(segment, weather, traffic, reports)
    assert features.segment_id == "seg_123"
    assert features.latitude == 37.7749
    assert features.longitude == -122.4194
    assert features.lighting == 0.8
    assert features.incident_count == 2
    assert features.weather == 0.9
    assert features.traffic == 0.95
    assert features.community_report_count == 2
    assert abs(features.community_confidence - 0.7) < 0.01

def test_ml_chronological_split():
    from engine.pipeline import pipeline_engine, SegmentMLFeatures
    records = []
    for i in range(10):
        records.append(SegmentMLFeatures(
            segment_id=f"seg_{i}", latitude=0.0, longitude=0.0, timestamp=float(i),
            hour=0, day_of_week=0, lighting=1.0, incident_count=0, incident_severity=0.0,
            pedestrian_activity=1.0, road_quality=1.0, crossing_safety=1.0, weather=1.0,
            traffic=1.0, community_report_count=0, community_confidence=0.0, safe_haven_count=0,
            historical_score=80.0, recent_score=80.0, route_duration=0.0, route_distance=0.0,
            observed_outcome=0.0
        ))
    train, val, test = pipeline_engine.split_data_chronologically(records)
    assert len(train) == 8
    assert len(val) == 1
    assert len(test) == 1
    assert train[0].timestamp == 0.0
    assert val[0].timestamp == 8.0
    assert test[0].timestamp == 9.0

def test_ml_explainability_log():
    from engine.pipeline import pipeline_engine
    log = pipeline_engine.log_prediction(0.75, 0.92, {"lighting": 0.4, "crime": -0.2})
    assert log.prediction == 0.75
    assert log.confidence == 0.92
    assert log.feature_contribution["lighting"] == 0.4
    assert log.model_version == "v1.0.0-draft"
