import os
import sys
# Add current directory to path so we can import local modules
sys.path.append(os.path.dirname(os.path.abspath(__file__)))

from database import SessionLocal
from models import CrimeIncident, Streetlight, POICrowdProxy, CommunityReport, RouteHistory, RoadSegment
from sqlalchemy import func

def check_counts():
    db = SessionLocal()
    tables = [
        ("Crime incidents", CrimeIncident),
        ("Streetlights", Streetlight),
        ("POI Crowd Proxy", POICrowdProxy),
        ("Community Reports", CommunityReport),
        ("Route History", RouteHistory),
        ("Road Segments", RoadSegment)
    ]

    print("-" * 30)
    for name, model in tables:
        try:
            count = db.query(func.count(model.id)).scalar()
            print(f"{name:20}: {count}")

            # Check if any real data exists (not just ID 1, 2, 3)
            # Or just check the first few records to see if they look like seed data
            if count > 0:
                first = db.query(model).first()
                print(f"  Sample: {first.__dict__}")
        except Exception as e:
            print(f"{name:20}: Error querying - {str(e)}")
    print("-" * 30)
    db.close()

if __name__ == "__main__":
    check_counts()
