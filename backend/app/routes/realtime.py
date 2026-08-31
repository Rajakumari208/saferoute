from fastapi import APIRouter, WebSocket, WebSocketDisconnect, Depends
from sqlalchemy.orm import Session
from typing import Dict, List
import json
import math
from database import SessionLocal
from models import RouteHistory
from sqlalchemy import text, func

router = APIRouter(prefix="/ws", tags=["Realtime"])

class ConnectionManager:
    def __init__(self):
        self.active_connections: Dict[str, WebSocket] = {}
        self.active_trips: Dict[str, dict] = {}

    async def connect(self, client_id: str, websocket: WebSocket):
        await websocket.accept()
        self.active_connections[client_id] = websocket

    def disconnect(self, client_id: str):
        if client_id in self.active_connections:
            del self.active_connections[client_id]
        if client_id in self.active_trips:
            del self.active_trips[client_id]

    async def send_personal_message(self, message: dict, client_id: str):
        websocket = self.active_connections.get(client_id)
        if websocket:
            await websocket.send_text(json.dumps(message))

    async def broadcast(self, message: dict):
        for connection in self.active_connections.values():
            await connection.send_text(json.dumps(message))

manager = ConnectionManager()

def is_point_near_route(lat: float, lon: float, route_geometry: dict, threshold_m: float = 500.0) -> bool:
    coords = route_geometry.get("coordinates", [])
    for c in coords:
        dist = haversine_distance(lat, lon, c[1], c[0])
        if dist <= threshold_m:
            return True
    return False

def haversine_distance(lat1, lon1, lat2, lon2):
    R = 6371000.0
    phi1 = math.radians(lat1)
    phi2 = math.radians(lat2)
    delta_phi = math.radians(lat2 - lat1)
    delta_lambda = math.radians(lon2 - lon1)
    a = math.sin(delta_phi / 2.0) ** 2 + math.cos(phi1) * math.cos(phi2) * math.sin(delta_lambda / 2.0) ** 2
    c = 2.0 * math.atan2(math.sqrt(a), math.sqrt(1.0 - a))
    return R * c

async def evaluate_reroute(client_id: str, report_lat: float, report_lon: float, db: Session):
    trip = manager.active_trips.get(client_id)
    if not trip:
        return

    route_geom = trip.get("route_geometry")
    if not route_geom:
        return

    if is_point_near_route(report_lat, report_lon, route_geom, 500.0):
        current_safety = trip.get("safety_score", 82.0)
        new_safety = max(0.0, current_safety - 15.0)
        alt_safety = 85.0
        
        alt_geometry = {
            "type": "LineString",
            "coordinates": [
                [trip["origin"]["lon"], trip["origin"]["lat"]],
                [report_lon + 0.01, report_lat + 0.01],
                [trip["destination"]["lon"], trip["destination"]["lat"]]
            ]
        }
        
        recommendation = {
            "type": "RerouteRecommended",
            "tripId": trip["tripId"],
            "current_safety": new_safety,
            "alternative_safety": alt_safety,
            "alternative_route": {
                "id": f"alt_route_{trip['tripId']}",
                "geometry": alt_geometry,
                "duration_s": trip.get("duration_s", 600.0) + 120.0,
                "distance_m": trip.get("distance_m", 1000.0) + 200.0,
                "safety_score": alt_safety,
                "safety_confidence": 0.85,
                "danger_segments": 0
            },
            "time_diff_min": 2.0
        }
        await manager.send_personal_message(recommendation, client_id)

@router.websocket("/trips/{client_id}")
async def websocket_endpoint(websocket: WebSocket, client_id: str):
    await manager.connect(client_id, websocket)
    db = SessionLocal()
    try:
        while True:
            data = await websocket.receive_text()
            message = json.loads(data)
            msg_type = message.get("type")

            if msg_type == "TripStarted":
                # Persist trip to history table
                geom_json = json.dumps(message.get("route_geometry"))
                origin = message.get("origin", {})
                dest = message.get("destination", {})

                # Fetch segments for future training
                seg_query = text("""
                    SELECT id FROM road_segments
                    WHERE ST_DWithin(
                        ST_Transform(geom, 3857),
                        ST_Transform(ST_GeomFromGeoJSON(:geom_json), 3857),
                        15
                    )
                    ORDER BY ST_Distance(geom, ST_GeomFromGeoJSON(:geom_json))
                """)
                seg_result = db.execute(seg_query, {"geom_json": geom_json})
                segment_ids = [row[0] for row in seg_result]

                new_trip = RouteHistory(
                    user_id=client_id,
                    trip_id=message.get("tripId"),
                    origin_geom=func.ST_SetSRID(func.ST_MakePoint(origin.get("lon"), origin.get("lat")), 4326),
                    destination_geom=func.ST_SetSRID(func.ST_MakePoint(dest.get("lon"), dest.get("lat")), 4326),
                    route_geometry=func.ST_GeomFromGeoJSON(geom_json),
                    safety_score=message.get("safety_score", 82.0),
                    traversed_segments=segment_ids,
                    outcome="PENDING"
                )
                db.add(new_trip)
                db.commit()
                db.refresh(new_trip)

                manager.active_trips[client_id] = {
                    "tripId": message.get("tripId"),
                    "db_id": new_trip.id,
                    "route_geometry": message.get("route_geometry"),
                    "origin": message.get("origin"),
                    "destination": message.get("destination"),
                    "safety_score": message.get("safety_score", 82.0),
                    "duration_s": message.get("duration_s", 600.0),
                    "distance_m": message.get("distance_m", 1000.0)
                }
            elif msg_type == "LocationUpdated":
                trip = manager.active_trips.get(client_id)
                if trip:
                    trip["current_location"] = message.get("current_location")
            elif msg_type == "CommunityReportCreated":
                report = message.get("report", {})
                lat = report.get("lat")
                lon = report.get("lon")
                if lat is not None and lon is not None:
                    for cid in list(manager.active_connections.keys()):
                        await evaluate_reroute(cid, lat, lon, db)
            elif msg_type == "TripEnded":
                trip = manager.active_trips.get(client_id)
                if trip:
                    # Determine outcome based on proximity to destination
                    outcome = "MANUAL_STOP"
                    curr = trip.get("current_location")
                    dest = trip.get("destination")
                    if curr and dest:
                        dist = haversine_distance(curr["lat"], curr["lon"], dest["lat"], dest["lon"])
                        if dist < 50.0:
                            outcome = "COMPLETED"

                    db.query(RouteHistory).filter(RouteHistory.id == trip["db_id"]).update({"outcome": outcome})
                    db.commit()
                    del manager.active_trips[client_id]

    except WebSocketDisconnect:
        trip = manager.active_trips.get(client_id)
        if trip and "db_id" in trip:
            db.query(RouteHistory).filter(RouteHistory.id == trip["db_id"], RouteHistory.outcome == "PENDING").update({"outcome": "ABANDONED"})
            db.commit()
        manager.disconnect(client_id)
    finally:
        db.close()
