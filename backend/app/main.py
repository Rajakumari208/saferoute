from fastapi import FastAPI
from routes import routing, heatmap, packs, realtime, community
import models
from database import engine, SessionLocal, run_migrations_and_seed

models.Base.metadata.create_all(bind=engine)
db = SessionLocal()
try:
    run_migrations_and_seed(db)
finally:
    db.close()

app = FastAPI(title="SafeRoute Backend", version="1.0.0")

app.include_router(routing.router)
app.include_router(heatmap.router)
app.include_router(packs.router)
app.include_router(realtime.router)
app.include_router(community.router)

@app.get("/")
async def root():
    return {"message": "SafeRoute API is operational"}
