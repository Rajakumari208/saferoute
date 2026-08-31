import os
import sys
import time
from sqlalchemy import text
from datetime import datetime, timezone

# Set the DATABASE_URL
os.environ["DATABASE_URL"] = "postgresql://postgres:saferoute123@localhost:5432/saferoute"

# Add current directory to path
sys.path.append(os.path.dirname(os.path.abspath(__file__)))

from database import SessionLocal
from engine.scorer import SafetyScorer
from models import RoadSegment

def run_population():
    print("Starting optimized full segment scoring population (Resume-aware)...")
    start_time = time.time()

    db = SessionLocal()
    try:
        # Fetch segment IDs that don't have both Day and Night scores yet
        print("Identifying segments requiring population...")
        query = text("""
            SELECT rs.id FROM road_segments rs
            LEFT JOIN (
                SELECT segment_id, COUNT(*) as score_count
                FROM segment_scores
                GROUP BY segment_id
            ) ss ON rs.id = ss.segment_id
            WHERE ss.score_count IS NULL OR ss.score_count < 2
        """)
        segment_ids = [row[0] for row in db.execute(query).fetchall()]
        total = len(segment_ids)
        print(f"Found {total} segments requiring population.")

        if total == 0:
            print("All segments already have Day and Night scores.")
            return

        scorer = SafetyScorer(db)

        count = 0
        batch_size = 1000

        for sid in segment_ids:
            # Score for Day Profile (Hour 12)
            scorer.score_segment(sid, 12, commit=False)
            # Score for Night Profile (Hour 0)
            scorer.score_segment(sid, 0, commit=False)

            count += 1
            if count % batch_size == 0:
                db.commit()
                elapsed = time.time() - start_time
                per_sec = (count * 2) / elapsed
                rem = (total - count) * 2 / per_sec if per_sec > 0 else 0
                print(f"Processed {count}/{total} segments ({(count/total)*100:.1f}%). "
                      f"Speed: {per_sec:.1f} scores/sec. Est. remaining: {rem/60:.1f} mins.")

        db.commit()
        print(f"Population complete. Total scores generated in this run: {count * 2}")
        print(f"Total time: {(time.time() - start_time)/60:.2f} mins.")

    except Exception as e:
        print(f"Error during population: {e}")
        db.rollback()
        import traceback
        traceback.print_exc()
    finally:
        db.close()

if __name__ == "__main__":
    run_population()
