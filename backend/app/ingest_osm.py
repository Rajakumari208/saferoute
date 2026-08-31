import httpx
import json
import time
import os
from sqlalchemy import text
from database import SessionLocal
from models import RoadSegment
from geoalchemy2.shape import from_shape
from shapely.geometry import LineString

# Chennai Bounding Box [min_lat, min_lon, max_lat, max_lon]
BBOX = "12.85,80.12,13.18,80.35"
OVERPASS_URL = "https://overpass-api.de/api/interpreter"

OVERPASS_QUERY = f"""
[out:json][timeout:180];
(
  way["highway"]({BBOX});
);
out body;
>;
out skel qt;
"""

def get_sidewalk_status(tags):
    sw = tags.get("sidewalk", "unknown")
    if sw in ("both", "left", "right", "yes"):
        return "yes"
    if sw == "no":
        return "no"
    if tags.get("sidewalk:left") or tags.get("sidewalk:right"):
        return "yes"
    return "unknown"

def run_ingestion():
    print(f"Starting OSM ingestion for Chennai BBox: {BBOX}...")

    headers = {
        "User-Agent": "SafeRouteProject/1.0",
        "Content-Type": "application/x-www-form-urlencoded"
    }

    try:
        with httpx.Client(timeout=300.0) as client:
            # Using POST with data payload is standard for Overpass
            response = client.post(OVERPASS_URL, data={"data": OVERPASS_QUERY}, headers=headers)
            if response.status_code != 200:
                print(f"Error fetching from Overpass: {response.status_code}")
                return
            data = response.json()
    except Exception as e:
        print(f"Network error: {e}")
        return

    elements = data.get("elements", [])
    nodes = {e["id"]: (e["lon"], e["lat"]) for e in elements if e["type"] == "node"}
    ways = [e for e in elements if e["type"] == "way"]

    print(f"Fetched {len(ways)} ways and {len(nodes)} nodes.")
    if not ways:
        print("No ways found. BBox might be empty or query is failing.")
        return

    db = SessionLocal()
    try:
        # Check connection first
        db.execute(text("SELECT 1"))

        print("Clearing existing road segments...")
        db.execute(text("TRUNCATE TABLE road_segments RESTART IDENTITY CASCADE;"))
        db.commit()

        count = 0
        for way in ways:
            tags = way.get("tags", {})
            way_nodes = way.get("nodes", [])

            if len(way_nodes) < 2:
                continue

            coords = [nodes[node_id] for node_id in way_nodes if node_id in nodes]
            if len(coords) < 2:
                continue

            line = LineString(coords)

            segment = RoadSegment(
                geom=from_shape(line, srid=4326),
                source_way_id=way["id"],
                length_m=0.0, # Will update with PostGIS
                lit=tags.get("lit", "unknown"),
                has_sidewalk=get_sidewalk_status(tags),
                isolation_score=0.0,
                night_light_radiance=0.0
            )

            db.add(segment)
            count += 1

            if count % 1000 == 0:
                db.commit()
                print(f"Inserted {count} segments...")

        db.commit()
        print(f"Ingestion complete. Total segments inserted: {count}")

        if count > 0:
            print("Updating accurate lengths and scores...")
            db.execute(text("UPDATE road_segments SET length_m = ST_Length(ST_Transform(geom, 3857));"))
            db.commit()
            print("Lengths updated.")

    except Exception as e:
        print(f"Database error: {e}")
        db.rollback()
    finally:
        db.close()

if __name__ == "__main__":
    run_ingestion()
