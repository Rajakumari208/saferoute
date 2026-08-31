import os
import sys
import time
from concurrent.futures import ProcessPoolExecutor, as_completed

# Add current directory to path
backend_app_path = r"c:\SafeRoute\SafeRoute\backend\app"
sys.path.append(backend_app_path)
os.environ["DATABASE_URL"] = "postgresql://postgres:saferoute123@localhost:5432/saferoute"

from sqlalchemy import create_engine, text
from sqlalchemy.orm import sessionmaker

from engine.scorer import SafetyScorer

BATCH_SIZE = 500
NUM_WORKERS = 8

def process_batch(batch_idx, segment_ids):
    print(f"Starting batch {batch_idx} with {len(segment_ids)} segments...")
    sys.stdout.flush()
    # Create database connection specifically for this process
    engine = create_engine(os.environ["DATABASE_URL"])
    SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)
    db = SessionLocal()
    try:
        scorer = SafetyScorer(db)
        for sid in segment_ids:
            # Score for Day Profile (Hour 12)
            scorer.score_segment(sid, 12, commit=False)
            # Score for Night Profile (Hour 0)
            scorer.score_segment(sid, 0, commit=False)
        db.commit()
        print(f"Finished batch {batch_idx}.")
        sys.stdout.flush()
        return len(segment_ids) * 2
    except Exception as e:
        db.rollback()
        print(f"Error in batch {batch_idx}: {e}")
        sys.stdout.flush()
        return 0
    finally:
        db.close()
        engine.dispose()

def run_population():
    print("Starting concurrent full segment scoring population...")
    sys.stdout.flush()
    start_time = time.time()

    # Clear existing scores first
    engine = create_engine(os.environ["DATABASE_URL"])
    SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)
    db = SessionLocal()
    try:
        print("Ensuring segment_scores is clean...")
        sys.stdout.flush()
        db.execute(text("TRUNCATE TABLE segment_scores RESTART IDENTITY CASCADE;"))
        db.commit()
    except Exception as e:
        db.rollback()
        print(f"Truncation error: {e}")
        sys.stdout.flush()
    finally:
        db.close()

    db = SessionLocal()
    try:
        print("Fetching all segment IDs from road_segments...")
        sys.stdout.flush()
        segment_ids = [row[0] for row in db.execute(text("SELECT id FROM road_segments")).fetchall()]
        total_segments = len(segment_ids)
        print(f"Found {total_segments} segments.")
        sys.stdout.flush()
    finally:
        db.close()
        engine.dispose()

    # Chunk segment_ids into batches
    batches = [segment_ids[i:i + BATCH_SIZE] for i in range(0, len(segment_ids), BATCH_SIZE)]
    total_batches = len(batches)
    print(f"Split into {total_batches} batches of size {BATCH_SIZE}.")
    sys.stdout.flush()

    completed_scores = 0
    completed_segments = 0

    with ProcessPoolExecutor(max_workers=NUM_WORKERS) as executor:
        futures = {executor.submit(process_batch, idx, batch): batch for idx, batch in enumerate(batches)}
        
        for future in as_completed(futures):
            scores_generated = future.result()
            completed_scores += scores_generated
            completed_segments += len(futures[future])
            
            elapsed = time.time() - start_time
            percentage = (completed_segments / total_segments) * 100
            scores_per_sec = completed_scores / elapsed if elapsed > 0 else 0
            
            # Estimate remaining time
            remaining_segments = total_segments - completed_segments
            est_remaining_sec = (remaining_segments * 2) / scores_per_sec if scores_per_sec > 0 else 0
            
            print(f"Processed {completed_segments}/{total_segments} segments ({percentage:.1f}%). "
                  f"Scores: {completed_scores}. Speed: {scores_per_sec:.1f} scores/sec. "
                  f"Est. remaining: {est_remaining_sec/60:.1f} mins.")
            sys.stdout.flush()

    print(f"\nPopulation complete. Total scores generated: {completed_scores}")
    print(f"Total time: {(time.time() - start_time)/60:.2f} mins.")

if __name__ == "__main__":
    run_population()
