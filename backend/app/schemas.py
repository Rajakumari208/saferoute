from pydantic import BaseModel
from typing import List, Optional, Dict
from datetime import datetime

class LatLon(BaseModel):
    lat: float
    lon: float

class RouteCompareRequest(BaseModel):
    origin: LatLon
    destination: LatLon
    departure_time: Optional[datetime] = None

class RouteCalculateRequest(BaseModel):
    origin: LatLon
    destination: LatLon
    preference: Optional[str] = "balanced"  # safety_first, balanced, time_first
    departure_time: Optional[datetime] = None

class RouteAnalyzeRequest(BaseModel):
    geometry: Dict
    departure_time: Optional[datetime] = None

class SafetyFactor(BaseModel):
    raw: float
    norm: float
    source: str
    timestamp: datetime
    freshness: str  # LIVE, RECENT, CACHED, HISTORICAL, UNAVAILABLE
    confidence: float

class SafetyExplanation(BaseModel):
    positive_reasons: List[str]
    negative_reasons: List[str]
    tradeoff_message: str

class SegmentBreakdown(BaseModel):
    segment_id: int
    score: float
    factors: Dict[str, SafetyFactor]
    geometry: Optional[Dict] = None
    distance_m: Optional[float] = None
    duration_s: Optional[float] = None

class RouteInfo(BaseModel):
    id: str
    geometry: Dict
    duration_s: float
    distance_m: float
    safety_score: float
    safety_confidence: float
    danger_segments: int
    is_fallback: Optional[bool] = False
    explanation: Optional[SafetyExplanation] = None
    segments: Optional[List[SegmentBreakdown]] = None

class ComparisonResponse(BaseModel):
    fastest: RouteInfo
    safest: Optional[RouteInfo] = None
    is_same_route: bool
    message: str

class CalculateResponse(BaseModel):
    routes: List[RouteInfo]
    preference: str

class AnalyzeResponse(BaseModel):
    safety_score: float
    safety_confidence: float
    explanation: SafetyExplanation
    segments: List[SegmentBreakdown]

class SegmentSafetyResponse(BaseModel):
    segment_id: int
    score: float
    factors: Dict[str, SafetyFactor]

class CommunityReportCreate(BaseModel):
    category: str
    description: str
    lat: float
    lon: float
    reporter_id: str

class CommunityReportResponse(BaseModel):
    id: str
    category: str
    description: str
    lat: float
    lon: float
    distance_m: Optional[float] = None
    timestamp: datetime
    confidence: float
    verification_state: str  # Submitted, Pending, Verified, Active, Aging, Expired
    confirmation_count: int
    dispute_count: int

class RouteImpactResponse(BaseModel):
    report_id: str
    current_route_id: str
    original_safety: float
    degraded_safety: float
    original_duration_s: float
    degraded_duration_s: float
    alternative_route: Optional[RouteInfo] = None
