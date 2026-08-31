import os
import sys
from sqlalchemy import text
from datetime import datetime

# Set the DATABASE_URL
os.environ["DATABASE_URL"] = "postgresql://postgres:saferoute123@localhost:5432/saferoute"

# Add current directory to path
sys.path.append(os.path.dirname(os.path.abspath(__file__)))

from database import SessionLocal
from engine.scorer import SafetyScorer

def test_upsert():
    db = SessionLocal()
    try:
        scorer = SafetyScorer(db)
        segment_id = 40
        hour = 12 # 'day' profile

        print(f"Testing upsert for segment_id={segment_id}, hour={hour}...")

        # 1. Row count before
        count_before = db.execute(text("SELECT count(*) FROM segment_scores")).scalar()
        print(f"Row count before: {count_before}")

        # 2. First call
        print("First call to score_segment...")
        scorer.score_segment(segment_id, hour)
        count_after_first = db.execute(text("SELECT count(*) FROM segment_scores")).scalar()
        print(f"Row count after first call: {count_after_first}")

        # 3. Second call
        print("Second call to score_segment (same segment and hour)...")
        scorer.score_segment(segment_id, hour)
        count_after_second = db.execute(text("SELECT count(*) FROM segment_scores")).scalar()
        print(f"Row count after second call: {count_after_second}")

        if count_after_first == 1 and count_after_second == 1:
            print("SUCCESS: Upsert working correctly. Only 1 row exists.")
        else:
            print(f"FAILURE: Unexpected row count. (First: {count_after_first}, Second: {count_after_second})")

    except Exception as e:
        print(f"Error during verification: {e}")
        import traceback
        traceback.print_exc()
    finally:
        db.close()

if __name__ == "__main__":
    test_upsert()
