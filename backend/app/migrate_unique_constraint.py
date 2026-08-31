import os
import sys
from sqlalchemy import text

# Set the DATABASE_URL
os.environ["DATABASE_URL"] = "postgresql://postgres:saferoute123@localhost:5432/saferoute"

# Add current directory to path
sys.path.append(os.path.dirname(os.path.abspath(__file__)))

from database import engine

def run_migration():
    print("Starting migration: Truncating segment_scores and adding UniqueConstraint...")

    with engine.connect() as conn:
        # 1. Truncate table to remove potential duplicates and start fresh
        print("Truncating segment_scores...")
        conn.execute(text("TRUNCATE TABLE segment_scores RESTART IDENTITY CASCADE;"))
        conn.commit()

        # 2. Apply UniqueConstraint
        print("Adding UNIQUE constraint uq_segment_weight_profile...")
        try:
            conn.execute(text("""
                ALTER TABLE segment_scores
                ADD CONSTRAINT uq_segment_weight_profile
                UNIQUE (segment_id, weight_profile);
            """))
            conn.commit()
            print("Migration successful: Constraint added.")
        except Exception as e:
            print(f"Migration failed or constraint already exists: {e}")
            conn.rollback()

if __name__ == "__main__":
    run_migration()
