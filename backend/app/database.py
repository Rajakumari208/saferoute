import os
from sqlalchemy import create_engine
from sqlalchemy.ext.declarative import declarative_base
from sqlalchemy.orm import sessionmaker

SQLALCHEMY_DATABASE_URL = os.getenv("DATABASE_URL", "postgresql://postgres:postgres@localhost:5432/saferoute")

engine = create_engine(SQLALCHEMY_DATABASE_URL)
SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)

Base = declarative_base()

def get_db():
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()

def run_migrations_and_seed(db_session):
    from sqlalchemy import text

    # 1. Run ALTER TABLE migrations
    migration_columns = [
        ("road_segments", "has_sidewalk", "VARCHAR DEFAULT 'unknown'"),
        ("road_segments", "isolation_score", "FLOAT DEFAULT 0.0"),
        ("road_segments", "night_light_radiance", "FLOAT DEFAULT 0.0"),
        ("segment_scores", "road_structure_raw", "FLOAT DEFAULT 0.0"),
        ("segment_scores", "road_structure_norm", "FLOAT DEFAULT 0.0"),
        ("config_scoring_weights", "w_road_structure", "FLOAT DEFAULT 0.2"),
        ("community_reports", "category", "VARCHAR"),
        ("community_reports", "description", "VARCHAR"),
        ("community_reports", "confidence", "FLOAT DEFAULT 0.5"),
        ("community_reports", "verification_state", "VARCHAR DEFAULT 'Submitted'"),
        ("community_reports", "confirmation_count", "INTEGER DEFAULT 0"),
        ("community_reports", "dispute_count", "INTEGER DEFAULT 0"),
        ("community_reports", "expiry_seconds", "INTEGER DEFAULT 86400")
    ]
    
    for table, col, col_type in migration_columns:
        try:
            db_session.execute(text(f"ALTER TABLE {table} ADD COLUMN {col} {col_type};"))
            db_session.commit()
        except Exception:
            db_session.rollback()

    # 2. Seed scoring weights
    try:
        count = db_session.execute(text("SELECT count(*) FROM config_scoring_weights;")).scalar()
        if count == 0:
            db_session.execute(text("INSERT INTO config_scoring_weights (profile_name, w_lighting, w_crowd, w_crime, w_road_structure) VALUES ('day', 0.25, 0.35, 0.20, 0.20);"))
            db_session.execute(text("INSERT INTO config_scoring_weights (profile_name, w_lighting, w_crowd, w_crime, w_road_structure) VALUES ('night', 0.40, 0.15, 0.25, 0.20);"))
            db_session.commit()
    except Exception:
        db_session.rollback()

    # 3. Seed normalization bounds
    try:
        count = db_session.execute(text("SELECT count(*) FROM config_normalization_bounds;")).scalar()
        if count == 0:
            db_session.execute(text("INSERT INTO config_normalization_bounds (factor_type, min_val, max_val) VALUES ('lighting', 0.0, 10.0);"))
            db_session.execute(text("INSERT INTO config_normalization_bounds (factor_type, min_val, max_val) VALUES ('crowd', 0.0, 10.0);"))
            db_session.execute(text("INSERT INTO config_normalization_bounds (factor_type, min_val, max_val) VALUES ('crime', 0.0, 20.0);"))
            db_session.execute(text("INSERT INTO config_normalization_bounds (factor_type, min_val, max_val) VALUES ('road_structure', 0.0, 1.0);"))
            db_session.commit()
    except Exception:
        db_session.rollback()

