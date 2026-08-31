import time
import datetime
from typing import List, Dict, Tuple
from pydantic import BaseModel

class SegmentMLFeatures(BaseModel):
    segment_id: str
    latitude: float
    longitude: float
    timestamp: float
    hour: int
    day_of_week: int
    lighting: float
    incident_count: int
    incident_severity: float
    pedestrian_activity: float
    road_quality: float
    crossing_safety: float
    weather: float
    traffic: float
    community_report_count: int
    community_confidence: float
    safe_haven_count: int
    historical_score: float
    recent_score: float
    route_duration: float
    route_distance: float
    observed_outcome: float  # 0.0 for safe, 1.0 for incident/alert triggered

class MLPredictionRecord(BaseModel):
    prediction: float  # Predicted risk score
    confidence: float  # Confidence interval or probability
    feature_contribution: Dict[str, float]  # SHAP/feature importance values
    timestamp: float
    model_version: str

class MLDataPipeline:
    def __init__(self):
        self.model_version = "v1.0.0-draft"

    def extract_features(self, segment: dict, weather_data: dict, traffic_data: dict, community_reports: List[dict]) -> SegmentMLFeatures:
        t = time.time()
        dt = datetime.datetime.fromtimestamp(t, tz=datetime.timezone.utc)
        
        comm_count = len(community_reports)
        avg_conf = sum(r.get("confidence", 0.5) for r in community_reports) / max(comm_count, 1)
        
        coords = segment.get("geometry", {}).get("coordinates", [[0.0, 0.0]])
        lat = coords[0][1] if len(coords) > 0 else 0.0
        lon = coords[0][0] if len(coords) > 0 else 0.0
        
        return SegmentMLFeatures(
            segment_id=segment.get("segment_id", "unknown"),
            latitude=lat,
            longitude=lon,
            timestamp=t,
            hour=dt.hour,
            day_of_week=dt.weekday(),
            lighting=segment.get("lighting", 1.0),
            incident_count=segment.get("incidents", 0),
            incident_severity=segment.get("incident_severity", 0.0),
            pedestrian_activity=segment.get("pedestrians", 1.0),
            road_quality=segment.get("road_quality", 1.0),
            crossing_safety=segment.get("crossing_safety", 1.0),
            weather=weather_data.get("score", 1.0),
            traffic=traffic_data.get("score", 1.0),
            community_report_count=comm_count,
            community_confidence=avg_conf,
            safe_haven_count=segment.get("safe_havens", 0),
            historical_score=segment.get("historical", 80.0),
            recent_score=segment.get("recent", 80.0),
            route_duration=segment.get("duration", 0.0),
            route_distance=segment.get("distance", 0.0),
            observed_outcome=0.0
        )

    def split_data_chronologically(self, records: List[SegmentMLFeatures]) -> Tuple[List[SegmentMLFeatures], List[SegmentMLFeatures], List[SegmentMLFeatures]]:
        sorted_records = sorted(records, key=lambda r: r.timestamp)
        n = len(sorted_records)
        if n == 0:
            return [], [], []
            
        train_idx = int(n * 0.8)
        val_idx = int(n * 0.9)
        
        train = sorted_records[:train_idx]
        val = sorted_records[train_idx:val_idx]
        test = sorted_records[val_idx:]
        
        return train, val, test

    def log_prediction(self, prediction: float, confidence: float, contributions: Dict[str, float]) -> MLPredictionRecord:
        return MLPredictionRecord(
            prediction=prediction,
            confidence=confidence,
            feature_contribution=contributions,
            timestamp=time.time(),
            model_version=self.model_version
        )

pipeline_engine = MLDataPipeline()
