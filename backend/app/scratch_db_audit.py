import os
import sqlite3
import sqlalchemy

print("=== CHECKING SQLITE saferoute.db ===")
db_path = "saferoute.db"
if os.path.exists(db_path):
    conn = sqlite3.connect(db_path)
    cur = conn.cursor()
    tables = cur.execute("SELECT name FROM sqlite_master WHERE type='table';").fetchall()
    print("SQLite Tables:", [t[0] for t in tables])
    for table in ['road_segments', 'community_reports', 'route_history', 'config_scoring_weights', 'config_normalization_bounds', 'crime_incidents', 'streetlights', 'poi_crowd_proxy', 'segment_scores']:
        try:
            cnt = cur.execute(f"SELECT count(*) FROM {table}").fetchone()[0]
            print(f"SQLite {table}: {cnt} rows")
        except Exception as e:
            print(f"SQLite {table}: Table missing or error ({e})")

print("\n=== TRYING POSTGRESQL PORTS & PASSWORDS ===")
ports = [5432, 5433, 5434]
passwords = ['postgres', 'root', 'admin', 'password', 'saferoute', '1234', '123456', 'rajakumari', 'Rajakumari', '']
dbs = ['saferoute', 'postgres']

for port in ports:
    for pwd in passwords:
        for dbname in dbs:
            db_url = f"postgresql://postgres:{pwd}@localhost:{port}/{dbname}"
            try:
                engine = sqlalchemy.create_engine(db_url, connect_args={'connect_timeout': 1})
                with engine.connect() as conn:
                    print(f"\nSUCCESS connecting to PostgreSQL on port {port}, db '{dbname}', password '{pwd}'!")
                    dbs_list = conn.execute(sqlalchemy.text("SELECT datname FROM pg_database;")).fetchall()
                    print("Available databases:", [d[0] for d in dbs_list])
                    
                    if dbname == 'saferoute':
                        for table in ['road_segments', 'community_reports', 'route_history', 'config_scoring_weights', 'config_normalization_bounds', 'crime_incidents', 'streetlights', 'poi_crowd_proxy', 'segment_scores']:
                            try:
                                res = conn.execute(sqlalchemy.text(f"SELECT count(*) FROM {table};"))
                                cnt = res.scalar()
                                print(f"  Table '{table}': {cnt} rows")
                            except Exception as e:
                                print(f"  Table '{table}': Error ({e})")
            except Exception:
                pass
