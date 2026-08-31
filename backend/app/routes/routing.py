import httpx
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session
from typing import List, Dict
from database import get_db
from schemas import (
    RouteCompareRequest, ComparisonResponse, RouteInfo, SegmentBreakdown,
    RouteCalculateRequest, CalculateResponse, RouteAnalyzeRequest, AnalyzeResponse,
    SegmentSafetyResponse, SafetyExplanation, SafetyFactor
)
from engine.scorer import SafetyScorer
from models import RoadSegment
from sqlalchemy import text, func
import json
from datetime import datetime

import logging
import math
logger = logging.getLogger(__name__)

def haversine_distance(lat1, lon1, lat2, lon2):
    R = 6371000  # meters
    phi1, phi2 = math.radians(lat1), math.radians(lat2)
    delta_phi = math.radians(lat2 - lat1)
    delta_lambda = math.radians(lon2 - lon1)
    a = math.sin(delta_phi / 2.0) ** 2 + math.cos(phi1) * math.cos(phi2) * math.sin(delta_lambda / 2.0) ** 2
    c = 2.0 * math.atan2(math.sqrt(a), math.sqrt(1.0 - a))
    return R * c

router = APIRouter(prefix="/routes", tags=["Routing"])

OSRM_URL = "http://router.project-osrm.org/route/v1/walking"
ROUTE_CACHE: Dict[str, dict] = {}

async def get_osrm_routes(origin, dest, timeout_sec: float = 4.0):
    url = f"{OSRM_URL}/{origin.lon},{origin.lat};{dest.lon},{dest.lat}?overview=full&geometries=geojson&alternatives=true"
    headers = {"User-Agent": "SafeRouteBackend/1.0"}
    try:
        async with httpx.AsyncClient(timeout=timeout_sec) as client:
            resp = await client.get(url, headers=headers)
            if resp.status_code == 200:
                routes = resp.json().get("routes", [])
                for r in routes:
                    r["is_fallback"] = False
                return routes
            else:
                logger.warning(f"OSRM returned status {resp.status_code}, activating straight-line fallback")
    except (httpx.TimeoutException, httpx.RequestError) as e:
        logger.warning(f"OSRM network error/timeout ({e}), activating straight-line fallback")
    except Exception as e:
        logger.error(f"Unexpected OSRM error ({e}), activating straight-line fallback")

    # Fast local straight-line fallback
    dist_m = haversine_distance(origin.lat, origin.lon, dest.lat, dest.lon)
    dur_s = dist_m / 1.4  # average walking speed ~1.4 m/s
    fallback_route = {
        "geometry": {
            "type": "LineString",
            "coordinates": [[origin.lon, origin.lat], [dest.lon, dest.lat]]
        },
        "distance": dist_m,
        "duration": dur_s,
        "is_fallback": True
    }
    return [fallback_route]

def snap_geometry_to_segments(db: Session, geojson_geom: dict) -> List[int]:
    geom_json = json.dumps(geojson_geom)
    query = text("""
        SELECT id FROM road_segments
        WHERE ST_DWithin(
            ST_Transform(geom, 3857),
            ST_Transform(ST_GeomFromGeoJSON(:geom_json), 3857),
            15 -- 15 meters tolerance
        )
        ORDER BY ST_Distance(geom, ST_GeomFromGeoJSON(:geom_json))
    """)
    result = db.execute(query, {"geom_json": geom_json})
    return [row[0] for row in result]

def get_segment_details(db: Session, segment_id: int) -> dict:
    seg = db.query(RoadSegment).filter(RoadSegment.id == segment_id).first()
    if seg:
        geom_geojson = db.scalar(func.ST_AsGeoJSON(seg.geom))
        geom_dict = json.loads(geom_geojson) if geom_geojson else {}
        return {
            "geometry": geom_dict,
            "distance_m": seg.length_m if seg.length_m else 100.0,
            "duration_s": (seg.length_m if seg.length_m else 100.0) / 1.4
        }
    return {
        "geometry": {},
        "distance_m": 100.0,
        "duration_s": 71.4
    }

def calculate_duration_utility(duration: float, all_durations: List[float]) -> float:
    if not all_durations:
        return 1.0
    min_d = min(all_durations)
    max_d = max(all_durations)
    if max_d == min_d:
        return 1.0
    return 1.0 - ((duration - min_d) / (max_d - min_d))

def rank_routes(routes: List[dict], preference: str) -> List[dict]:
    all_durations = [r["duration_s"] for r in routes]
    for r in routes:
        dur_utility = calculate_duration_utility(r["duration_s"], all_durations)
        safety = r["safety_score"]
        conf = r["safety_confidence"]

        if preference == "safety_first":
            utility = safety * 0.70 + conf * 0.15 + dur_utility * 0.15
        elif preference == "time_first":
            utility = dur_utility * 0.75 + safety * 0.20 + conf * 0.05
        else:  # balanced
            utility = safety * 0.45 + dur_utility * 0.45 + conf * 0.10

        r["rank_utility"] = utility

    routes.sort(key=lambda x: x["rank_utility"], reverse=True)
    return routes

def generate_explanation(route: dict, fastest_route: dict) -> dict:
    if not route.get("segments"):
        return {
            "positive_reasons": [],
            "negative_reasons": ["Safety data unavailable for this route corridor"],
            "tradeoff_message": "Geographic scope limit: No infrastructure data found for this area"
        }

    positives = []
    negatives = []
    time_diff = (route["duration_s"] - fastest_route["duration_s"]) / 60.0

    def avg_factor_norm(r, factor_name):
        norms = []
        for s in r.get("segments", []):
            f_data = s.get("factors", {}).get(factor_name, {})
            if f_data.get("freshness") != "UNAVAILABLE":
                norms.append(f_data.get("norm", 0.0))
        return sum(norms) / len(norms) if norms else 0.5

    route_lighting = avg_factor_norm(route, "lighting")
    fastest_lighting = avg_factor_norm(fastest_route, "lighting")
    if route_lighting > fastest_lighting + 0.1:
        positives.append("Better lighting presence along path")

    route_crime = avg_factor_norm(route, "crime")
    fastest_crime = avg_factor_norm(fastest_route, "crime")
    if route_crime < fastest_crime - 0.1:
        positives.append("Lower historical crime occurrence")

    route_crowd = avg_factor_norm(route, "crowd")
    fastest_crowd = avg_factor_norm(fastest_route, "crowd")
    if route_crowd > fastest_crowd + 0.1:
        positives.append("More active pedestrian crowd presence")

    for s in route.get("segments", []):
        if s.get("score", 1.0) < 0.4:
            negatives.append("Traverses caution zone segments")
            break

    if not positives:
        positives.append("Steady path security coverage")
    if not negatives and time_diff > 1.0:
        negatives.append("Requires extra travel detour time")

    tradeoff_msg = f"+{int(round(time_diff))} mins travel time detour tradeoff" if time_diff > 0.5 else "Optimal travel duration"

    return {
        "positive_reasons": positives,
        "negative_reasons": negatives,
        "tradeoff_message": tradeoff_msg
    }

@router.post("/calculate", response_model=CalculateResponse)
async def calculate_routes(request: RouteCalculateRequest, db: Session = Depends(get_db)):
    if not (-90.0 <= request.origin.lat <= 90.0) or not (-180.0 <= request.origin.lon <= 180.0) or \
       not (-90.0 <= request.destination.lat <= 90.0) or not (-180.0 <= request.destination.lon <= 180.0):
        raise HTTPException(status_code=400, detail="Invalid coordinates range")

    osrm_routes = await get_osrm_routes(request.origin, request.destination)
    scorer = SafetyScorer(db)
    hour = request.departure_time.hour if request.departure_time else datetime.now().hour

    candidates = []
    for i, r in enumerate(osrm_routes):
        segment_ids = snap_geometry_to_segments(db, r["geometry"])
        # No more hardcoded fallback to segment_id = 1

        safety_analysis = scorer.score_route(segment_ids, hour)

        segments_breakdown = []
        for s in safety_analysis["segments"]:
            details = get_segment_details(db, s["segment_id"])
            s["geometry"] = details["geometry"]
            s["distance_m"] = details["distance_m"]
            s["duration_s"] = details["duration_s"]
            segments_breakdown.append(s)

        route_id = f"route_{i}_{int(datetime.now().timestamp())}"
        route_data = {
            "id": route_id,
            "geometry": r["geometry"],
            "duration_s": float(r["duration"]),
            "distance_m": float(r["distance"]),
            "safety_score": float(safety_analysis["aggregate_score"]),
            "safety_confidence": float(safety_analysis["confidence"]),
            "danger_segments": int(safety_analysis["danger_segments_count"]),
            "is_fallback": bool(r.get("is_fallback", False)),
            "segments": segments_breakdown
        }
        candidates.append(route_data)

    if not candidates:
        raise HTTPException(status_code=404, detail="No valid candidate paths found")

    # Find the fastest route (first route returned by OSRM)
    fastest_route = candidates[0]

    # Generate explanations comparing candidates to the fastest route
    for c in candidates:
        c["explanation"] = generate_explanation(c, fastest_route)
        ROUTE_CACHE[c["id"]] = c

    ranked_candidates = rank_routes(candidates, request.preference)
    return {
        "routes": ranked_candidates,
        "preference": request.preference
    }

@router.post("/analyze", response_model=AnalyzeResponse)
async def analyze_route(request: RouteAnalyzeRequest, db: Session = Depends(get_db)):
    scorer = SafetyScorer(db)
    hour = request.departure_time.hour if request.departure_time else datetime.now().hour

    segment_ids = snap_geometry_to_segments(db, request.geometry)

    safety_analysis = scorer.score_route(segment_ids, hour)

    segments_breakdown = []
    for s in safety_analysis["segments"]:
        details = get_segment_details(db, s["segment_id"])
        s["geometry"] = details["geometry"]
        s["distance_m"] = details["distance_m"]
        s["duration_s"] = details["duration_s"]
        segments_breakdown.append(s)

    dummy_fastest = {
        "duration_s": 100.0,
        "segments": segments_breakdown
    }
    current_route = {
        "duration_s": 100.0,
        "segments": segments_breakdown
    }
    explanation = generate_explanation(current_route, dummy_fastest)

    return {
        "safety_score": safety_analysis["aggregate_score"],
        "safety_confidence": safety_analysis["confidence"],
        "explanation": explanation,
        "segments": segments_breakdown
    }

@router.get("/{route_id}", response_model=RouteInfo)
async def get_route(route_id: str):
    if route_id not in ROUTE_CACHE:
        raise HTTPException(status_code=404, detail="Route not found")
    return ROUTE_CACHE[route_id]

@router.get("/{route_id}/safety", response_model=Dict)
async def get_route_safety(route_id: str):
    if route_id not in ROUTE_CACHE:
        raise HTTPException(status_code=404, detail="Route not found")
    r = ROUTE_CACHE[route_id]
    return {
        "route_id": route_id,
        "safety_score": r["safety_score"],
        "safety_confidence": r["safety_confidence"],
        "explanation": r["explanation"]
    }

@router.get("/segments/{segment_id}/safety", response_model=SegmentSafetyResponse)
async def get_segment_safety(segment_id: int, db: Session = Depends(get_db)):
    scorer = SafetyScorer(db)
    s_data = scorer.score_segment(segment_id, datetime.now().hour)
    return SegmentSafetyResponse(
        segment_id=segment_id,
        score=s_data["score"],
        factors=s_data["factors"]
    )

@router.post("/compare", response_model=ComparisonResponse)
async def compare_routes(request: RouteCompareRequest, db: Session = Depends(get_db)):
    # Legacy wrapper matching existing MapActivity JSON layouts
    calc_req = RouteCalculateRequest(
        origin=request.origin,
        destination=request.destination,
        preference="balanced",
        departure_time=request.departure_time
    )
    result = await calculate_routes(calc_req, db)
    routes = result["routes"]

    fastest = routes[-1]  # or find minimum duration
    for r in routes:
        if r["duration_s"] == min(x["duration_s"] for x in routes):
            fastest = r
            break

    safest = max(routes, key=lambda x: x["safety_score"])
    is_same = (fastest["id"] == safest["id"]) or (abs(fastest["safety_score"] - safest["safety_score"]) < 0.01)

    return {
        "fastest": fastest,
        "safest": safest if not is_same else None,
        "is_same_route": is_same,
        "message": "Found a safer alternative!" if not is_same else "Fastest route is already the safest."
    }
