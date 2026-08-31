import json
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session
from database import get_db
from models import RoadSegment
from engine.scorer import SafetyScorer
from sqlalchemy import func

router = APIRouter(prefix="/packs", tags=["Safety Packs"])

@router.get("/export")
def export_safety_pack(bbox: str, db: Session = Depends(get_db)):
    try:
        parts = bbox.split(',')
        if len(parts) != 4:
            raise ValueError()
        min_lon, min_lat, max_lon, max_lat = map(float, parts)
    except Exception:
        raise HTTPException(status_code=400, detail="Invalid bbox format. Must be min_lon,min_lat,max_lon,max_lat")

    # Bounding Box envelope in 4326
    bbox_envelope = func.ST_MakeEnvelope(min_lon, min_lat, max_lon, max_lat, 4326)
    
    segments = db.query(RoadSegment).filter(
        func.ST_Intersects(RoadSegment.geom, bbox_envelope)
    ).all()

    scorer = SafetyScorer(db)
    pack_data = []

    for seg in segments:
        try:
            # Score segment for day (hour=12) and night (hour=0)
            day_score = scorer.score_segment(seg.id, 12)
            night_score = scorer.score_segment(seg.id, 0)

            # Retrieve geometry coordinates via ST_AsGeoJSON
            geom_json = db.scalar(func.ST_AsGeoJSON(seg.geom))
            geom_dict = json.loads(geom_json)
            coordinates = geom_dict.get("coordinates", [])

            pack_data.append({
                "id": seg.id,
                "coords": coordinates,
                "has_sidewalk": seg.has_sidewalk,
                "isolation_score": seg.isolation_score,
                "night_light_radiance": seg.night_light_radiance,
                "day": {
                    "score": day_score.final_score,
                    "lighting": day_score.lighting_norm,
                    "crowd": day_score.crowd_norm,
                    "crime": day_score.crime_norm,
                    "road_structure": day_score.road_structure_norm
                },
                "night": {
                    "score": night_score.final_score,
                    "lighting": night_score.lighting_norm,
                    "crowd": night_score.crowd_norm,
                    "crime": night_score.crime_norm,
                    "road_structure": night_score.road_structure_norm
                }
            })
        except Exception:
            continue

    return pack_data
