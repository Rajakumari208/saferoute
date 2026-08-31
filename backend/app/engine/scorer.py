import math
import logging
logger = logging.getLogger(__name__)
from datetime import datetime, timezone
from typing import List, Dict, Optional
from sqlalchemy.orm import Session
from sqlalchemy import func, text, cast, Integer
from models import RoadSegment, CrimeIncident, Streetlight, POICrowdProxy, SegmentScore, ConfigScoringWeights, ConfigNormalizationBounds, CommunityReport

class SafetyScorer:
    CRIME_DECAY_HALF_LIFE = 180  # Days
    DANGER_THRESHOLD = 0.4       # Scores below 40% are "danger zones"

    def __init__(self, db: Session):
        self.db = db
        self._load_config()

    def _load_config(self):
        weights = self.db.query(ConfigScoringWeights).all()
        self.weights = {r.profile_name: r for r in weights}

        bounds = self.db.query(ConfigNormalizationBounds).all()
        self.bounds = {r.factor_type: r for r in bounds}

    def _normalize(self, val: float, factor: str) -> float:
        b = self.bounds.get(factor)
        if not b: return 0.5
        if b.max_val == b.min_val: return 0.0
        norm = (val - b.min_val) / (b.max_val - b.min_val)
        return max(0.0, min(1.0, norm))

    def compute_lighting(self, segment: RoadSegment) -> tuple:
        # NOTE: This count component is currently inert (returns 0) until a streetlight
        # ingestion script is run to populate the streetlights table from OSM node data.
        count = self.db.query(func.count(Streetlight.id)).filter(
            func.ST_DWithin(
                func.ST_Transform(Streetlight.geom, 3857),
                func.ST_Transform(segment.geom, 3857),
                30
            )
        ).scalar()

        if segment.lit == 'yes':
            bonus = 2.0
        elif segment.lit == 'no':
            bonus = 0.0
        else:
            bonus = 1.0  # Neutral midpoint for 'unknown' or missing data

        raw_light = float(count + bonus)

        # Blend count with radiance
        radiance = segment.night_light_radiance if segment.night_light_radiance else 0.0
        if raw_light == 0.0:
            blended_light = radiance * 8.0
        elif raw_light < 3.0:
            blended_light = (raw_light * 0.4) + (radiance * 4.8)
        else:
            blended_light = (raw_light * 0.8) + (radiance * 2.0)

        # Check for dark spots community reports
        dark_spots = self.db.query(CommunityReport).filter(
            func.ST_DWithin(
                func.ST_Transform(CommunityReport.geom, 3857),
                func.ST_Transform(segment.geom, 3857),
                100
            ),
            CommunityReport.category == 'dark_spot'
        ).all()

        now = datetime.now(timezone.utc)
        dark_spot_penalty = 0.0
        latest_report_ts = None
        for ds in dark_spots:
            created_at = ds.created_at.replace(tzinfo=timezone.utc) if ds.created_at.tzinfo is None else ds.created_at
            if latest_report_ts is None or created_at > latest_report_ts:
                latest_report_ts = created_at
            days_since = (now - created_at).days
            decay = math.exp(-days_since * (math.log(2) / 30.0))
            dark_spot_penalty += (1.0 + ds.confirmation_count) * 2.5 * decay

        final_light = max(0.0, blended_light - dark_spot_penalty)

        is_real = (segment.lit in ('yes', 'no')) or (latest_report_ts is not None)
        return final_light, latest_report_ts, is_real

    def compute_crowd(self, segment: RoadSegment, hour: int) -> tuple:
        # Check if table is empty (one-time check per session via _load_config could be better,
        # but we'll do a count here for correctness).
        has_data = self.db.query(func.count(POICrowdProxy.id)).scalar() > 0

        if not has_data:
            return 2.0, False # Neutral raw value, is_real_data=False

        count = self.db.query(func.count(POICrowdProxy.id)).filter(
            func.ST_DWithin(
                func.ST_Transform(POICrowdProxy.geom, 3857),
                func.ST_Transform(segment.geom, 3857),
                150
            ),
            cast(POICrowdProxy.typically_open_hours['open'].astext, Integer) <= hour,
            cast(POICrowdProxy.typically_open_hours['close'].astext, Integer) >= hour
        ).scalar()
        return float(count), True

    def compute_crime(self, segment: RoadSegment) -> tuple:
        incidents = self.db.query(CrimeIncident).filter(
            func.ST_DWithin(
                func.ST_Transform(CrimeIncident.geom, 3857),
                func.ST_Transform(segment.geom, 3857),
                200
            )
        ).all()

        total_weight = 0.0
        now = datetime.now(timezone.utc)
        latest_incident_ts = None

        # Determine if we have real crime data in the DB
        has_crime_db = self.db.query(func.count(CrimeIncident.id)).scalar() > 0

        for incident in incidents:
            occurred_at = incident.occurred_at.replace(tzinfo=timezone.utc) if incident.occurred_at.tzinfo is None else incident.occurred_at
            if latest_incident_ts is None or occurred_at > latest_incident_ts:
                latest_incident_ts = occurred_at
            days_since = (now - occurred_at).days
            decay = math.exp(-days_since * (math.log(2) / self.CRIME_DECAY_HALF_LIFE))
            total_weight += incident.severity * decay

        community_incidents = self.db.query(CommunityReport).filter(
            func.ST_DWithin(
                func.ST_Transform(CommunityReport.geom, 3857),
                func.ST_Transform(segment.geom, 3857),
                200
            ),
            CommunityReport.category == 'incident'
        ).all()

        latest_report_ts = None
        for rep in community_incidents:
            created_at = rep.created_at.replace(tzinfo=timezone.utc) if rep.created_at.tzinfo is None else rep.created_at
            if latest_report_ts is None or created_at > latest_report_ts:
                latest_report_ts = created_at
            days_since = (now - created_at).days
            decay = math.exp(-days_since * (math.log(2) / 3.0))
            weight = 3.0 * (1.0 + rep.confirmation_count)
            total_weight += weight * decay

        # If no incidents found AND the main crime DB is empty, apply a neutral penalty
        is_real_data = True
        if total_weight == 0.0 and not has_crime_db and not community_incidents:
            total_weight = 5.0  # Neutral cautious baseline
            is_real_data = False

        return total_weight, latest_incident_ts, latest_report_ts, is_real_data

    def compute_road_structure(self, segment: RoadSegment) -> float:
        sw = segment.has_sidewalk
        if sw == 'yes' or sw is True:
            sidewalk_val = 1.0
        elif sw == 'no' or sw is False:
            sidewalk_val = 0.0
        else:
            sidewalk_val = 0.5

        isolation_val = segment.isolation_score if segment.isolation_score else 0.0
        isolation_norm = max(0.0, min(1.0, isolation_val / 250.0))

        road_struct = (sidewalk_val * 0.6) + ((1.0 - isolation_norm) * 0.4)

        is_real = sw in ('yes', 'no', True, False)
        return max(0.0, min(1.0, road_struct)), is_real

    def get_factor_meta(self, val: float, factor_type: str, latest_timestamp: Optional[datetime] = None, is_real: bool = True) -> dict:
        now = datetime.now(timezone.utc)
        if not is_real or (val == 0.0 and latest_timestamp is None and factor_type not in ("lighting", "road_structure")):
            return {
                "raw": val,
                "norm": self._normalize(val, factor_type) if factor_type in ("crime", "crowd") else 0.0,
                "source": "placeholder_neutral",
                "timestamp": now,
                "freshness": "UNAVAILABLE",
                "confidence": 0.0
            }

        if factor_type == "community_report":
            if not latest_timestamp:
                return {"raw": val, "norm": self._normalize(val, "crime"), "source": "community_reports", "timestamp": now, "freshness": "UNAVAILABLE", "confidence": 0.0}
            age_h = (now - latest_timestamp).total_seconds() / 3600.0
            if age_h <= 2.0:
                freshness = "LIVE"
                confidence = 0.95
            elif age_h <= 24.0:
                freshness = "RECENT"
                confidence = 0.85
            else:
                freshness = "HISTORICAL"
                confidence = 0.50
            return {
                "raw": val,
                "norm": self._normalize(val, "crime"),
                "source": "community_reports",
                "timestamp": latest_timestamp,
                "freshness": freshness,
                "confidence": confidence
            }

        elif factor_type == "crime":
            ts = latest_timestamp if latest_timestamp else now
            return {
                "raw": val,
                "norm": self._normalize(val, "crime"),
                "source": "police_crime_db",
                "timestamp": ts,
                "freshness": "HISTORICAL",
                "confidence": 0.70
            }

        elif factor_type in ("lighting", "crowd", "road_structure"):
            return {
                "raw": val,
                "norm": self._normalize(val, factor_type) if factor_type != "road_structure" else val,
                "source": "openstreetmap",
                "timestamp": now,
                "freshness": "CACHED",
                "confidence": 0.80
            }

        return {
            "raw": val,
            "norm": 0.0,
            "source": "unavailable",
            "timestamp": now,
            "freshness": "UNAVAILABLE",
            "confidence": 0.0
        }

    def score_segment(self, segment_id: int, hour: int, commit: bool = True) -> dict:
        segment = self.db.query(RoadSegment).get(segment_id)
        if not segment:
            # Fallback for mock/test segments
            segment = RoadSegment(id=segment_id, lit='unknown', has_sidewalk='unknown', length_m=100.0)

        profile = "night" if (hour >= 20 or hour <= 6) else "day"
        w = self.weights.get(profile)
        if not w:
            w = type('obj', (object,), {'w_lighting': 0.25, 'w_crowd': 0.35, 'w_crime': 0.2, 'w_road_structure': 0.2})()

        l_raw, l_report_ts, l_real = self.compute_lighting(segment)
        cw_raw, cw_real = self.compute_crowd(segment, hour)
        cr_raw, cr_inc_ts, cr_rep_ts, cr_real = self.compute_crime(segment)
        rs_raw, rs_real = self.compute_road_structure(segment)

        l_norm = self._normalize(l_raw, 'lighting')
        cw_norm = self._normalize(cw_raw, 'crowd')
        cr_norm = self._normalize(cr_raw, 'crime')
        rs_norm = rs_raw

        w_rs = getattr(w, 'w_road_structure', 0.2)
        final = (w.w_lighting * l_norm) + (w.w_crowd * cw_norm) + (w_rs * rs_norm) - (w.w_crime * cr_norm)
        final_clamped = max(0.0, min(1.0, (final + 1.0) / 2.0))

        # Upsert score entry to DB (Key: segment_id + weight_profile)
        from sqlalchemy.dialects.postgresql import insert as pg_insert
        
        insert_stmt = pg_insert(SegmentScore).values(
            segment_id=segment_id,
            weight_profile=profile,
            computed_at=datetime.now(timezone.utc),
            lighting_raw=l_raw,
            lighting_norm=l_norm,
            crowd_raw=cw_raw,
            crowd_norm=cw_norm,
            crime_raw=cr_raw,
            crime_norm=cr_norm,
            road_structure_raw=rs_raw,
            road_structure_norm=rs_norm,
            final_score=final_clamped
        )
        
        upsert_stmt = insert_stmt.on_conflict_do_update(
            index_elements=['segment_id', 'weight_profile'],
            set_={
                'computed_at': insert_stmt.excluded.computed_at,
                'lighting_raw': insert_stmt.excluded.lighting_raw,
                'lighting_norm': insert_stmt.excluded.lighting_norm,
                'crowd_raw': insert_stmt.excluded.crowd_raw,
                'crowd_norm': insert_stmt.excluded.crowd_norm,
                'crime_raw': insert_stmt.excluded.crime_raw,
                'crime_norm': insert_stmt.excluded.crime_norm,
                'road_structure_raw': insert_stmt.excluded.road_structure_raw,
                'road_structure_norm': insert_stmt.excluded.road_structure_norm,
                'final_score': insert_stmt.excluded.final_score
            }
        )
        
        self.db.execute(upsert_stmt)

        if segment.id: # Only update last_scored_at if segment exists in DB
            segment.last_scored_at = datetime.now(timezone.utc)

        if commit:
            try:
                self.db.commit()
            except Exception:
                self.db.rollback()

        # Build factor meta response
        lighting_meta = self.get_factor_meta(l_raw, "lighting", is_real=l_real)
        if l_report_ts:
            lighting_meta = self.get_factor_meta(l_raw, "community_report", l_report_ts)

        crime_meta = self.get_factor_meta(cr_raw, "crime", cr_inc_ts, is_real=cr_real)
        if cr_rep_ts:
            crime_meta = self.get_factor_meta(cr_raw, "community_report", cr_rep_ts)

        crowd_meta = self.get_factor_meta(cw_raw, "crowd", is_real=cw_real)
        road_meta = self.get_factor_meta(rs_raw, "road_structure", is_real=rs_real)

        factors = {
            "lighting": lighting_meta,
            "crime": crime_meta,
            "crowd": crowd_meta,
            "road_structure": road_meta
        }

        # Calculate weighted confidence
        weight_map = {
            "lighting": w.w_lighting,
            "crime": w.w_crime,
            "crowd": w.w_crowd,
            "road_structure": w_rs
        }

        real_weight_sum = sum(weight_map[f] for f, meta in factors.items() if meta["source"] != "placeholder_neutral")
        total_weight_possible = sum(weight_map.values())

        segment_confidence = real_weight_sum / total_weight_possible if total_weight_possible > 0 else 0.5

        return {
            "segment_id": segment_id,
            "score": round(final_clamped, 3),
            "confidence": round(segment_confidence, 3),
            "factors": factors
        }

    def score_route(self, segment_ids: List[int], hour: int) -> dict:
        if not segment_ids:
            return {
                "aggregate_score": 0.0,
                "confidence": 0.0,
                "profile": "night" if (hour >= 20 or hour <= 6) else "day",
                "danger_segments_count": 0,
                "segments": [],
                "data_available": False
            }

        unique_sids = list(set(segment_ids))

        # 1. Batch fetch RoadSegments
        segments_db = self.db.query(RoadSegment).filter(RoadSegment.id.in_(unique_sids)).all()
        seg_map = {s.id: s for s in segments_db}

        # 2. One-time check for crowd & crime DB tables
        has_crowd_db = self.db.query(func.count(POICrowdProxy.id)).scalar() > 0
        has_crime_db = self.db.query(func.count(CrimeIncident.id)).scalar() > 0

        # 3. Batch Streetlights count per segment
        sql_sl = text("""
            SELECT r.id AS segment_id, COUNT(s.id) AS cnt
            FROM road_segments r
            JOIN streetlights s ON ST_DWithin(ST_Transform(s.geom, 3857), ST_Transform(r.geom, 3857), 30)
            WHERE r.id = ANY(:sids)
            GROUP BY r.id
        """)
        sl_counts = {row[0]: row[1] for row in self.db.execute(sql_sl, {"sids": unique_sids}).fetchall()}

        # 4. Batch Dark Spot Community Reports per segment (100m tolerance)
        sql_ds = text("""
            SELECT r.id AS segment_id, c.created_at, c.confirmation_count
            FROM road_segments r
            JOIN community_reports c ON ST_DWithin(ST_Transform(c.geom, 3857), ST_Transform(r.geom, 3857), 100)
            WHERE r.id = ANY(:sids) AND c.category = 'dark_spot'
        """)
        dark_spots_by_seg = {}
        for row in self.db.execute(sql_ds, {"sids": unique_sids}).fetchall():
            sid, cr_at, conf_cnt = row[0], row[1], row[2]
            if sid not in dark_spots_by_seg: dark_spots_by_seg[sid] = []
            dark_spots_by_seg[sid].append((cr_at, conf_cnt))

        # 5. Batch POICrowdProxy counts per segment
        crowd_counts = {}
        if has_crowd_db:
            sql_cw = text("""
                SELECT r.id AS segment_id, COUNT(p.id) AS cnt
                FROM road_segments r
                JOIN poi_crowd_proxy p ON ST_DWithin(ST_Transform(p.geom, 3857), ST_Transform(r.geom, 3857), 150)
                WHERE r.id = ANY(:sids)
                  AND CAST(p.typically_open_hours->>'open' AS INTEGER) <= :hr
                  AND CAST(p.typically_open_hours->>'close' AS INTEGER) >= :hr
                GROUP BY r.id
            """)
            crowd_counts = {row[0]: row[1] for row in self.db.execute(sql_cw, {"sids": unique_sids, "hr": hour}).fetchall()}

        # 6. Batch CrimeIncident rows per segment
        crime_by_seg = {}
        if has_crime_db:
            sql_cr = text("""
                SELECT r.id AS segment_id, ci.occurred_at, ci.severity
                FROM road_segments r
                JOIN crime_incidents ci ON ST_DWithin(ST_Transform(ci.geom, 3857), ST_Transform(r.geom, 3857), 200)
                WHERE r.id = ANY(:sids)
            """)
            for row in self.db.execute(sql_cr, {"sids": unique_sids}).fetchall():
                sid, occ_at, sev = row[0], row[1], row[2]
                if sid not in crime_by_seg: crime_by_seg[sid] = []
                crime_by_seg[sid].append((occ_at, sev))

        # 7. Batch Incident Community Reports per segment (200m tolerance)
        inc_by_seg = {}
        sql_inc = text("""
            SELECT r.id AS segment_id, c.created_at, c.confirmation_count
            FROM road_segments r
            JOIN community_reports c ON ST_DWithin(ST_Transform(c.geom, 3857), ST_Transform(r.geom, 3857), 200)
            WHERE r.id = ANY(:sids) AND c.category = 'incident'
        """)
        for row in self.db.execute(sql_inc, {"sids": unique_sids}).fetchall():
            sid, cr_at, conf_cnt = row[0], row[1], row[2]
            if sid not in inc_by_seg: inc_by_seg[sid] = []
            inc_by_seg[sid].append((cr_at, conf_cnt))

        # Compute weights profile once
        profile = "night" if (hour >= 20 or hour <= 6) else "day"
        w = self.weights.get(profile)
        if not w:
            w = type('obj', (object,), {'w_lighting': 0.25, 'w_crowd': 0.35, 'w_crime': 0.2, 'w_road_structure': 0.2})()
        w_rs = getattr(w, 'w_road_structure', 0.2)

        now = datetime.now(timezone.utc)
        scores = []
        confidences = []
        breakdown = []
        upsert_items = []

        for sid in segment_ids:
            segment = seg_map.get(sid)
            if not segment:
                segment = RoadSegment(id=sid, lit='unknown', has_sidewalk='unknown', length_m=100.0)

            # --- Lighting ---
            sl_count = sl_counts.get(sid, 0)
            bonus = 2.0 if segment.lit == 'yes' else (0.0 if segment.lit == 'no' else 1.0)
            raw_light = float(sl_count + bonus)
            radiance = segment.night_light_radiance if segment.night_light_radiance else 0.0
            if raw_light == 0.0: blended_light = radiance * 8.0
            elif raw_light < 3.0: blended_light = (raw_light * 0.4) + (radiance * 4.8)
            else: blended_light = (raw_light * 0.8) + (radiance * 2.0)

            dark_spot_penalty = 0.0
            l_report_ts = None
            for cr_at, conf_cnt in dark_spots_by_seg.get(sid, []):
                created_at = cr_at.replace(tzinfo=timezone.utc) if cr_at.tzinfo is None else cr_at
                if l_report_ts is None or created_at > l_report_ts:
                    l_report_ts = created_at
                days_since = (now - created_at).days
                decay = math.exp(-days_since * (math.log(2) / 30.0))
                dark_spot_penalty += (1.0 + conf_cnt) * 2.5 * decay

            l_raw = max(0.0, blended_light - dark_spot_penalty)
            l_real = (segment.lit in ('yes', 'no')) or (l_report_ts is not None)

            # --- Crowd ---
            if not has_crowd_db:
                cw_raw, cw_real = 2.0, False
            else:
                cw_raw, cw_real = float(crowd_counts.get(sid, 0)), True

            # --- Crime ---
            cr_total_weight = 0.0
            cr_inc_ts = None
            for occ_at, sev in crime_by_seg.get(sid, []):
                occurred_at = occ_at.replace(tzinfo=timezone.utc) if occ_at.tzinfo is None else occ_at
                if cr_inc_ts is None or occurred_at > cr_inc_ts:
                    cr_inc_ts = occurred_at
                days_since = (now - occurred_at).days
                decay = math.exp(-days_since * (math.log(2) / self.CRIME_DECAY_HALF_LIFE))
                cr_total_weight += sev * decay

            cr_rep_ts = None
            comm_incidents = inc_by_seg.get(sid, [])
            for cr_at, conf_cnt in comm_incidents:
                created_at = cr_at.replace(tzinfo=timezone.utc) if cr_at.tzinfo is None else cr_at
                if cr_rep_ts is None or created_at > cr_rep_ts:
                    cr_rep_ts = created_at
                days_since = (now - created_at).days
                decay = math.exp(-days_since * (math.log(2) / 3.0))
                weight = 3.0 * (1.0 + conf_cnt)
                cr_total_weight += weight * decay

            cr_real = True
            if cr_total_weight == 0.0 and not has_crime_db and not comm_incidents:
                cr_total_weight = 5.0
                cr_real = False
            cr_raw = cr_total_weight

            # --- Road Structure ---
            sw = segment.has_sidewalk
            if sw == 'yes' or sw is True: sidewalk_val = 1.0
            elif sw == 'no' or sw is False: sidewalk_val = 0.0
            else: sidewalk_val = 0.5

            isolation_val = segment.isolation_score if segment.isolation_score else 0.0
            isolation_norm = max(0.0, min(1.0, isolation_val / 250.0))
            road_struct = (sidewalk_val * 0.6) + ((1.0 - isolation_norm) * 0.4)
            rs_raw = max(0.0, min(1.0, road_struct))
            rs_real = sw in ('yes', 'no', True, False)

            # Normalization
            l_norm = self._normalize(l_raw, 'lighting')
            cw_norm = self._normalize(cw_raw, 'crowd')
            cr_norm = self._normalize(cr_raw, 'crime')
            rs_norm = rs_raw

            final = (w.w_lighting * l_norm) + (w.w_crowd * cw_norm) + (w_rs * rs_norm) - (w.w_crime * cr_norm)
            final_clamped = max(0.0, min(1.0, (final + 1.0) / 2.0))

            # Factor Metadata
            lighting_meta = self.get_factor_meta(l_raw, "lighting", is_real=l_real)
            if l_report_ts:
                lighting_meta = self.get_factor_meta(l_raw, "community_report", l_report_ts)

            crime_meta = self.get_factor_meta(cr_raw, "crime", cr_inc_ts, is_real=cr_real)
            if cr_rep_ts:
                crime_meta = self.get_factor_meta(cr_raw, "community_report", cr_rep_ts)

            crowd_meta = self.get_factor_meta(cw_raw, "crowd", is_real=cw_real)
            road_meta = self.get_factor_meta(rs_raw, "road_structure", is_real=rs_real)

            factors = {
                "lighting": lighting_meta,
                "crime": crime_meta,
                "crowd": crowd_meta,
                "road_structure": road_meta
            }

            weight_map = {
                "lighting": w.w_lighting,
                "crime": w.w_crime,
                "crowd": w.w_crowd,
                "road_structure": w_rs
            }

            real_weight_sum = sum(weight_map[f] for f, meta in factors.items() if meta["source"] != "placeholder_neutral")
            total_weight_possible = sum(weight_map.values())
            segment_confidence = real_weight_sum / total_weight_possible if total_weight_possible > 0 else 0.5

            score_val = round(final_clamped, 3)
            conf_val = round(segment_confidence, 3)

            scores.append(score_val)
            confidences.append(conf_val)

            breakdown.append({
                "segment_id": sid,
                "score": score_val,
                "confidence": conf_val,
                "factors": factors
            })

            upsert_items.append({
                "segment_id": sid,
                "weight_profile": profile,
                "computed_at": now,
                "lighting_raw": l_raw,
                "lighting_norm": l_norm,
                "crowd_raw": cw_raw,
                "crowd_norm": cw_norm,
                "crime_raw": cr_raw,
                "crime_norm": cr_norm,
                "road_structure_raw": rs_raw,
                "road_structure_norm": rs_norm,
                "final_score": final_clamped
            })

        # Bulk upsert into segment_scores in a single atomic transaction
        if upsert_items:
            from sqlalchemy.dialects.postgresql import insert as pg_insert
            insert_stmt = pg_insert(SegmentScore).values(upsert_items)
            upsert_stmt = insert_stmt.on_conflict_do_update(
                index_elements=['segment_id', 'weight_profile'],
                set_={
                    'computed_at': insert_stmt.excluded.computed_at,
                    'lighting_raw': insert_stmt.excluded.lighting_raw,
                    'lighting_norm': insert_stmt.excluded.lighting_norm,
                    'crowd_raw': insert_stmt.excluded.crowd_raw,
                    'crowd_norm': insert_stmt.excluded.crowd_norm,
                    'crime_raw': insert_stmt.excluded.crime_raw,
                    'crime_norm': insert_stmt.excluded.crime_norm,
                    'road_structure_raw': insert_stmt.excluded.road_structure_raw,
                    'road_structure_norm': insert_stmt.excluded.road_structure_norm,
                    'final_score': insert_stmt.excluded.final_score
                }
            )
            try:
                self.db.execute(upsert_stmt)
                self.db.commit()
            except Exception as e:
                self.db.rollback()
                logger.error(f"Bulk segment scores upsert failed: {e}")

        min_score = min(scores)
        avg_score = sum(scores) / len(scores)
        aggregate_score = (min_score * 0.6) + (avg_score * 0.4)

        danger_pct = len([s for s in scores if s < self.DANGER_THRESHOLD]) / len(scores)
        if danger_pct > 0.2:
            aggregate_score *= 0.8

        route_confidence = sum(confidences) / len(confidences)

        return {
            "aggregate_score": round(aggregate_score, 3),
            "confidence": round(route_confidence, 3),
            "profile": profile,
            "danger_segments_count": len([s for s in scores if s < self.DANGER_THRESHOLD]),
            "segments": breakdown
        }
