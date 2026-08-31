import sys
import os
from sqlalchemy import create_engine, text
from sqlalchemy.orm import sessionmaker

# Common connection strings to try
urls = [
    "postgresql://postgres:postgres@127.0.0.1:5432/saferoute",
    "postgresql://postgres:admin@127.0.0.1:5432/saferoute",
    "postgresql://postgres:root@127.0.0.1:5432/saferoute",
    "postgresql://postgres:password@127.0.0.1:5432/saferoute",
    "postgresql://postgres:saferoute@127.0.0.1:5432/saferoute"
]

engine = None
for url in urls:
    try:
        temp_engine = create_engine(url, connect_args={'connect_timeout': 2})
        with temp_engine.connect() as conn:
            conn.execute(text("SELECT 1"))
            print(f"CONNECTED with {url.replace('postgres:postgres', '***').replace('postgres:admin', '***').replace('postgres:root', '***').replace('postgres:password', '***').replace('postgres:saferoute', '***')}")
            engine = temp_engine
            break
    except Exception:
        continue

if not engine:
    print("Could not connect to database with any common credentials.")
    sys.exit(1)

# Add current directory to path so we can import local modules
sys.path.append(os.path.dirname(os.path.abspath(__file__)))

from models import RoadSegment, Streetlight
from engine.scorer import SafetyScorer

SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)
db = SessionLocal()

def run_real_test():
    scorer = SafetyScorer(db)

    # Pick 3 segments: one 'yes', one 'unknown', and maybe one 'no' or another 'unknown'
    segments = db.query(RoadSegment).filter(RoadSegment.lit.in_(['yes', 'unknown'])).limit(10).all()

    if not segments:
        print("No segments found in road_segments table. Is it empty?")
        return

    # Filter to get at least one of each
    seg_yes = next((s for s in segments if s.lit == 'yes'), None)
    seg_unknown = next((s for s in segments if s.lit == 'unknown'), None)

    test_segs = [s for s in [seg_yes, seg_unknown] if s is not None]
    if len(test_segs) < 2 and len(segments) > 0:
        test_segs = segments[:3]

    print(f"{'ID':<10} | {'Lit Tag':<10} | {'Raw Light':<10} | {'Normalized':<10}")
    print("-" * 50)

    for seg in test_segs:
        raw_val, _ = scorer.compute_lighting(seg)
        norm_val = scorer._normalize(raw_val, 'lighting')
        print(f"{seg.id:<10} | {seg.lit:<10} | {raw_val:<10.2f} | {norm_val:<10.4f}")

    db.close()

if __name__ == "__main__":
    run_real_test()
