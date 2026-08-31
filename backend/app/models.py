from sqlalchemy import Column, Integer, String, Float, DateTime, ForeignKey, BigInteger, func, UniqueConstraint
from sqlalchemy.dialects.postgresql import JSONB
from geoalchemy2 import Geometry
from sqlalchemy.orm import relationship, declarative_base

Base = declarative_base()

class RoadSegment(Base):
    __tablename__ = "road_segments"

    id = Column(Integer, primary_key=True, index=True)
    geom = Column(Geometry(geometry_type="LINESTRING", srid=4326, spatial_index=True))
    source_way_id = Column(BigInteger, index=True)
    length_m = Column(Float)
    lit = Column(String, default="unknown")
    has_sidewalk = Column(String, default="unknown")
    isolation_score = Column(Float, default=0.0)
    night_light_radiance = Column(Float, default=0.0)
    last_scored_at = Column(DateTime(timezone=True))

    scores = relationship("SegmentScore", back_populates="segment")

class CrimeIncident(Base):
    __tablename__ = "crime_incidents"

    id = Column(Integer, primary_key=True, index=True)
    geom = Column(Geometry(geometry_type="POINT", srid=4326, spatial_index=True))
    incident_type = Column(String, index=True)
    severity = Column(Integer)
    occurred_at = Column(DateTime(timezone=True), index=True)
    source = Column(String)
    imported_at = Column(DateTime(timezone=True), server_default=func.now())

class Streetlight(Base):
    __tablename__ = "streetlights"

    id = Column(Integer, primary_key=True, index=True)
    geom = Column(Geometry(geometry_type="POINT", srid=4326, spatial_index=True))
    source = Column(String)

class POICrowdProxy(Base):
    __tablename__ = "poi_crowd_proxy"

    id = Column(Integer, primary_key=True, index=True)
    geom = Column(Geometry(geometry_type="POINT", srid=4326, spatial_index=True))
    category = Column(String, index=True)
    typically_open_hours = Column(JSONB)
    source = Column(String)

class CommunityReport(Base):
    __tablename__ = "community_reports"

    id = Column(Integer, primary_key=True, index=True)
    geom = Column(Geometry(geometry_type="POINT", srid=4326, spatial_index=True))
    category = Column(String)
    description = Column(String)
    confidence = Column(Float, default=0.5)
    verification_state = Column(String, default="Submitted")
    confirmation_count = Column(Integer, default=0)
    dispute_count = Column(Integer, default=0)
    expiry_seconds = Column(Integer, default=86400)
    created_at = Column(DateTime(timezone=True), server_default=func.now())

class SegmentScore(Base):
    __tablename__ = "segment_scores"
    __table_args__ = (UniqueConstraint('segment_id', 'weight_profile', name='uq_segment_weight_profile'),)

    id = Column(Integer, primary_key=True)
    segment_id = Column(Integer, ForeignKey("road_segments.id", ondelete="CASCADE"), index=True)
    computed_at = Column(DateTime(timezone=True), server_default=func.now())

    lighting_raw = Column(Float)
    crowd_raw = Column(Float)
    crime_raw = Column(Float)
    road_structure_raw = Column(Float)

    lighting_norm = Column(Float)
    crowd_norm = Column(Float)
    crime_norm = Column(Float)
    road_structure_norm = Column(Float)

    weight_profile = Column(String)
    final_score = Column(Float, index=True)

    segment = relationship("RoadSegment", back_populates="scores")

class ConfigScoringWeights(Base):
    __tablename__ = "config_scoring_weights"
    profile_name = Column(String, primary_key=True)
    w_lighting = Column(Float, nullable=False)
    w_crowd = Column(Float, nullable=False)
    w_crime = Column(Float, nullable=False)
    w_road_structure = Column(Float, default=0.2)

class ConfigNormalizationBounds(Base):
    __tablename__ = "config_normalization_bounds"
    factor_type = Column(String, primary_key=True)
    min_val = Column(Float, default=0.0)
    max_val = Column(Float, nullable=False)

class RouteHistory(Base):
    __tablename__ = "route_history"

    id = Column(Integer, primary_key=True, index=True)
    user_id = Column(String, index=True)
    trip_id = Column(String, index=True)
    origin_geom = Column(Geometry(geometry_type="POINT", srid=4326))
    destination_geom = Column(Geometry(geometry_type="POINT", srid=4326))
    route_geometry = Column(Geometry(geometry_type="LINESTRING", srid=4326))
    safety_score = Column(Float)
    traversed_segments = Column(JSONB)  # Array of road_segment IDs
    outcome = Column(String)            # PENDING, COMPLETED, ABANDONED, MANUAL_STOP
    created_at = Column(DateTime(timezone=True), server_default=func.now())
