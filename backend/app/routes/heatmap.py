import time
from fastapi import APIRouter, Depends, Query, HTTPException
from sqlalchemy.orm import Session
from sqlalchemy import text
from database import get_db
from typing import Dict, Any

router = APIRouter(prefix="/heatmap", tags=["Heatmap"])

HEATMAP_CACHE: Dict[str, Dict[str, Any]] = {}
CACHE_TTL = 900

def get_quantized_cache_key(bbox: str, hour: int) -> str:
    try:
        parts = [float(c) for c in bbox.split(",")]
        quantized = [round(c, 3) for c in parts]
        return f"heatmap_{'_'.join(map(str, quantized))}_h{hour}"
    except Exception:
        raise HTTPException(status_code=400, detail="Invalid BBox format")

@router.get("")
async def get_danger_heatmap(
    bbox: str = Query(..., description="minLon,minLat,maxLon,maxLat"),
    hour: int = Query(..., ge=0, le=23),
    db: Session = Depends(get_db)
):
    cache_key = get_quantized_cache_key(bbox, hour)
    now = time.time()

    if cache_key in HEATMAP_CACHE:
        entry = HEATMAP_CACHE[cache_key]
        if now < entry["expires"]:
            return entry["data"]

    try:
        min_lon, min_lat, max_lon, max_lat = map(float, bbox.split(","))
    except ValueError:
        raise HTTPException(status_code=400, detail="BBox must be four floats")

    query = text("""
        WITH grid AS (
            SELECT geom FROM ST_SquareGrid(0.001, ST_MakeEnvelope(:min_lon, :min_lat, :max_lon, :max_lat, 4326))
        ),
        cell_aggregation AS (
            SELECT
                g.geom,
                AVG(ss.crime_norm) as avg_crime,
                AVG(ss.lighting_norm) as avg_lighting,
                AVG(ss.crowd_norm) as avg_crowd,
                AVG(ss.road_structure_norm) as avg_road
            FROM grid g
            JOIN road_segments rs ON ST_Intersects(g.geom, rs.geom)
            JOIN segment_scores ss ON rs.id = ss.segment_id
            WHERE ss.weight_profile = :profile
            GROUP BY g.geom
        )
        SELECT jsonb_build_object(
            'type', 'FeatureCollection',
            'features', COALESCE(jsonb_agg(
                jsonb_build_object(
                    'type', 'Feature',
                    'geometry', ST_AsGeoJSON(geom)::jsonb,
                    'properties', jsonb_build_object(
                        'danger_value', ROUND(((avg_crime + (1.0 - avg_lighting)) / 2.0)::numeric, 3),
                        'avg_crime', ROUND(avg_crime::numeric, 3),
                        'avg_lighting', ROUND(avg_lighting::numeric, 3),
                        'avg_crowd', ROUND(avg_crowd::numeric, 3),
                        'avg_road', ROUND(avg_road::numeric, 3)
                    )
                )
            ), '[]'::jsonb)
        )
        FROM cell_aggregation
        WHERE (avg_crime + (1.0 - avg_lighting)) > 0.05;
    """)

    profile = "night" if (hour >= 20 or hour <= 6) else "day"

    result = db.execute(query, {
        "min_lon": min_lon, "min_lat": min_lat,
        "max_lon": max_lon, "max_lat": max_lat,
        "profile": profile
    }).scalar()

    if result is None:
        result = {"type": "FeatureCollection", "features": []}

    HEATMAP_CACHE[cache_key] = {
        "expires": now + CACHE_TTL,
        "data": result
    }

    return result
