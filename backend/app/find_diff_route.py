import os
import sys
import asyncio
from sqlalchemy.orm import Session

# Set the DATABASE_URL
os.environ["DATABASE_URL"] = "postgresql://postgres:saferoute123@localhost:5432/saferoute"
sys.path.append(os.path.dirname(os.path.abspath(__file__)))

from database import SessionLocal
from routes.routing import calculate_routes, RouteCalculateRequest

async def main():
    db = SessionLocal()
    # Try a few coordinates around Adyar
    test_points = [
        {"origin": {"lat": 13.000, "lon": 80.200}, "destination": {"lat": 13.100, "lon": 80.250}},
    ]
    
    for p in test_points:
        req = RouteCalculateRequest(
            origin=p["origin"],
            destination=p["destination"],
            preference="balanced"
        )
        try:
            res = await calculate_routes(req, db)
            routes = res["routes"]
            print(f"Origin: {p['origin']}, Dest: {p['destination']}, Num routes: {len(routes)}")
            if not routes: continue
            
            fastest = min(routes, key=lambda x: x["duration_s"])
            safest = max(routes, key=lambda x: x["safety_score"])
            
            score_gap = safest["safety_score"] - fastest["safety_score"]
            is_same = (fastest["id"] == safest["id"]) or (abs(score_gap) < 0.01)
            
            print(f"  Fastest Score: {fastest['safety_score']:.3f}, Safest Score: {safest['safety_score']:.3f}")
            print(f"  Gap: {score_gap:.3f}, Is Same: {is_same}")
            
            if not is_same:
                print("  >>> FOUND DIFFERENT ROUTES!")
        except Exception as e:
            print(f"Error for {p}: {e}")
            
    db.close()

if __name__ == "__main__":
    asyncio.run(main())
