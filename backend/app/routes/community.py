from fastapi import APIRouter, HTTPException, Depends
from typing import List, Optional
from datetime import datetime, timezone, timedelta
import math
from schemas import CommunityReportCreate, CommunityReportResponse, RouteImpactResponse, RouteInfo
from routes.routing import ROUTE_CACHE
from routes.realtime import manager, evaluate_reroute
from database import get_db
from sqlalchemy.orm import Session
from models import CommunityReport
from sqlalchemy import func, text
from geoalchemy2.functions import ST_X, ST_Y, ST_Point

router = APIRouter(prefix="/community", tags=["Community"])

def haversine_distance(lat1, lon1, lat2, lon2):
    R = 6371000.0
    phi1 = math.radians(lat1)
    phi2 = math.radians(lat2)
    delta_phi = math.radians(lat2 - lat1)
    delta_lambda = math.radians(lon2 - lon1)
    a = math.sin(delta_phi / 2.0) ** 2 + math.cos(phi1) * math.cos(phi2) * math.sin(delta_lambda / 2.0) ** 2
    c = 2.0 * math.atan2(math.sqrt(a), math.sqrt(1.0 - a))
    return R * c

def get_expiry_seconds(category: str) -> int:
    cat = category.lower()
    if "accident" in cat:
        return 7200  # 2 hours
    elif "lighting" in cat:
        return 172800  # 48 hours
    elif cat in ("road_obstruction", "suspicious_activity", "unsafe_area", "harassment_concern", "road_condition"):
        return 43200  # 12 hours
    return 86400  # 24 hours default

def recalculate_confidence(report: CommunityReport):
    # Base confidence: 50%
    # Confirmations add +15%
    # Disputes subtract -20%
    base = 0.50
    conf = base + (report.confirmation_count * 0.15) - (report.dispute_count * 0.20)
    report.confidence = max(0.0, min(1.0, conf))

    # Verification state logic
    if report.dispute_count >= 3 and report.dispute_count > report.confirmation_count:
        report.verification_state = "Expired"
    elif report.confirmation_count >= 3:
        report.verification_state = "Verified"
    elif report.confirmation_count > 0:
        report.verification_state = "Pending"
    else:
        report.verification_state = "Submitted"

@router.post("/report", response_model=CommunityReportResponse)
async def create_report(request: CommunityReportCreate, db: Session = Depends(get_db)):
    now = datetime.now(timezone.utc)
    
    # 1. Duplicate detection check: same category filed in last 2 hours
    # We fetch candidates and filter by distance using existing haversine
    two_hours_ago = now - timedelta(hours=2)
    candidates = db.query(CommunityReport).filter(
        CommunityReport.category == request.category,
        CommunityReport.created_at >= two_hours_ago,
        CommunityReport.verification_state != "Expired"
    ).all()

    for r in candidates:
        # Convert geom to lat/lon for distance check
        r_lat = db.scalar(func.ST_Y(r.geom))
        r_lon = db.scalar(func.ST_X(r.geom))
        dist = haversine_distance(request.lat, request.lon, r_lat, r_lon)
        if dist <= 100.0:
            # Merge duplicate report
            r.confirmation_count += 1
            recalculate_confidence(r)
            db.commit()
            db.refresh(r)

            # Real-time WebSocket triggers for merged updates
            for cid in list(manager.active_connections.keys()):
                await evaluate_reroute(cid, r_lat, r_lon, db)

            return CommunityReportResponse(
                id=str(r.id),
                category=r.category,
                description=r.description,
                lat=r_lat,
                lon=r_lon,
                timestamp=r.created_at,
                confidence=r.confidence,
                verification_state=r.verification_state,
                confirmation_count=r.confirmation_count,
                dispute_count=r.dispute_count
            )

    # 2. Create new report if no duplicates found
    expiry_sec = get_expiry_seconds(request.category)
    new_report = CommunityReport(
        category=request.category,
        description=request.description,
        geom=func.ST_SetSRID(func.ST_MakePoint(request.lon, request.lat), 4326),
        confidence=0.50,
        verification_state="Submitted",
        confirmation_count=0,
        dispute_count=0,
        expiry_seconds=expiry_sec
    )
    db.add(new_report)
    db.commit()
    db.refresh(new_report)
    
    # Real-time WebSocket alerts to nearby active trips
    for cid in list(manager.active_connections.keys()):
        await evaluate_reroute(cid, request.lat, request.lon, db)

    return CommunityReportResponse(
        id=str(new_report.id),
        category=new_report.category,
        description=new_report.description,
        lat=request.lat,
        lon=request.lon,
        timestamp=new_report.created_at,
        confidence=new_report.confidence,
        verification_state=new_report.verification_state,
        confirmation_count=new_report.confirmation_count,
        dispute_count=new_report.dispute_count
    )

@router.post("/report/{report_id}/confirm", response_model=CommunityReportResponse)
async def confirm_report(report_id: int, db: Session = Depends(get_db)):
    r = db.query(CommunityReport).filter(CommunityReport.id == report_id).first()
    if not r:
        raise HTTPException(status_code=404, detail="Report not found")

    r.confirmation_count += 1
    recalculate_confidence(r)
    db.commit()
    db.refresh(r)

    return CommunityReportResponse(
        id=str(r.id),
        category=r.category,
        description=r.description,
        lat=db.scalar(func.ST_Y(r.geom)),
        lon=db.scalar(func.ST_X(r.geom)),
        timestamp=r.created_at,
        confidence=r.confidence,
        verification_state=r.verification_state,
        confirmation_count=r.confirmation_count,
        dispute_count=r.dispute_count
    )

@router.post("/report/{report_id}/dispute", response_model=CommunityReportResponse)
async def dispute_report(report_id: int, db: Session = Depends(get_db)):
    r = db.query(CommunityReport).filter(CommunityReport.id == report_id).first()
    if not r:
        raise HTTPException(status_code=404, detail="Report not found")

    r.dispute_count += 1
    recalculate_confidence(r)
    db.commit()
    db.refresh(r)

    return CommunityReportResponse(
        id=str(r.id),
        category=r.category,
        description=r.description,
        lat=db.scalar(func.ST_Y(r.geom)),
        lon=db.scalar(func.ST_X(r.geom)),
        timestamp=r.created_at,
        confidence=r.confidence,
        verification_state=r.verification_state,
        confirmation_count=r.confirmation_count,
        dispute_count=r.dispute_count
    )

@router.get("/feed", response_model=List[CommunityReportResponse])
async def get_feed(lat: Optional[float] = None, lon: Optional[float] = None, sort_by: Optional[str] = "latest", db: Session = Depends(get_db)):
    now = datetime.now(timezone.utc)

    # Query all active reports (not expired)
    all_reports = db.query(CommunityReport).filter(CommunityReport.verification_state != "Expired").all()
    feed = []
    
    for r in all_reports:
        # Check time-based expiry
        age_sec = (now - r.created_at).total_seconds()
        if age_sec > r.expiry_seconds:
            r.verification_state = "Expired"
            db.add(r) # mark for commit
            continue
            
        r_lat = db.scalar(func.ST_Y(r.geom))
        r_lon = db.scalar(func.ST_X(r.geom))

        dist = None
        if lat is not None and lon is not None:
            dist = haversine_distance(lat, lon, r_lat, r_lon)

        feed.append({
            "id": str(r.id),
            "category": r.category,
            "description": r.description,
            "lat": r_lat,
            "lon": r_lon,
            "timestamp": r.created_at,
            "confidence": r.confidence,
            "verification_state": r.verification_state,
            "confirmation_count": r.confirmation_count,
            "dispute_count": r.dispute_count,
            "distance_m": dist
        })

    db.commit() # commit any "Expired" state changes

    # Sorting
    if sort_by == "nearby" and lat is not None and lon is not None:
        feed.sort(key=lambda x: x["distance_m"] if x["distance_m"] is not None else float("inf"))
    elif sort_by == "verified":
        feed.sort(key=lambda x: 1 if x["verification_state"] == "Verified" else 2)
    else:  # default latest
        feed.sort(key=lambda x: x["timestamp"], reverse=True)
        
    return feed

@router.get("/report/{report_id}/impact", response_model=RouteImpactResponse)
async def get_route_impact(report_id: int, current_route_id: Optional[str] = None, db: Session = Depends(get_db)):
    r = db.query(CommunityReport).filter(CommunityReport.id == report_id).first()
    if not r:
        raise HTTPException(status_code=404, detail="Report not found")

    r_lat = db.scalar(func.ST_Y(r.geom))
    r_lon = db.scalar(func.ST_X(r.geom))
    
    route = None
    if current_route_id and current_route_id in ROUTE_CACHE:
        route = ROUTE_CACHE[current_route_id]
    else:
        # Fallback dummy route if none cached or active
        route = {
            "id": current_route_id if current_route_id else "route_dummy",
            "geometry": {"type": "LineString", "coordinates": [[r_lon, r_lat]]},
            "duration_s": 1020.0,
            "distance_m": 1200.0,
            "safety_score": 82.0,
            "safety_confidence": 0.85,
            "danger_segments": 0
        }

    original_safety = route["safety_score"]
    degraded_safety = max(0.0, original_safety - 8.0)
    original_duration = route["duration_s"]
    degraded_duration = original_duration + 120.0
    
    alt_geometry = {
        "type": "LineString",
        "coordinates": [[r_lon + 0.005, r_lat + 0.005]]
    }
    alternative = {
        "id": f"alt_{route['id']}",
        "geometry": alt_geometry,
        "duration_s": original_duration + 60.0,
        "distance_m": route["distance_m"] + 100.0,
        "safety_score": 86.0,
        "safety_confidence": 0.90,
        "danger_segments": 0,
        "explanation": {
            "positive_reasons": ["Better lighting details along recommended alternative"],
            "negative_reasons": [],
            "tradeoff_message": "+1 min detour duration tradeoff"
        }
    }
    
    return {
        "report_id": str(r.id),
        "current_route_id": route["id"],
        "original_safety": original_safety,
        "degraded_safety": degraded_safety,
        "original_duration_s": original_duration,
        "degraded_duration_s": degraded_duration,
        "alternative_route": alternative
    }
