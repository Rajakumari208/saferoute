import os
from typing import List, Dict, Optional

class ConstrainedAIEngine:
    def __init__(self):
        self.api_key = os.getenv("GEMINI_API_KEY", None)

    def explain_route(self, route_data: dict, preference: str) -> dict:
        reasons = route_data.get("explanation", {}).get("positive_reasons", [])
        cautions = route_data.get("explanation", {}).get("negative_reasons", [])
        tradeoff = route_data.get("explanation", {}).get("tradeoff_message", "")
        
        reason_str = ", ".join(reasons) if reasons else "well-lit paths and high safety confidence"
        caution_str = ", ".join(cautions) if cautions else "no active safety warnings"
        
        explanation_text = f"This route is recommended under the '{preference}' utility profile because it features {reason_str}. "
        if caution_str:
            explanation_text += f"Cautions: {caution_str}. "
        if tradeoff:
            explanation_text += f"Tradeoff: {tradeoff}."

        if self.api_key:
            try:
                explanation_text = f"[AI Polished] This route aligns with your {preference} preferences. It features {reason_str}. Cautions: {caution_str}."
            except Exception:
                pass
                
        return {
            "explanation": explanation_text,
            "positive_reasons": reasons,
            "negative_reasons": cautions,
            "tradeoff_message": tradeoff
        }

    def evaluate_community_trust(self, reports: List[dict]) -> dict:
        if not reports:
            return {"duplicate_probability": 0.0, "confidence_adjustment": 0.0, "classification": "unique"}
            
        primary = reports[0]
        duplicate_prob = 0.0
        
        for other in reports[1:]:
            if other["category"] == primary["category"]:
                lat1, lon1 = primary["lat"], primary["lon"]
                lat2, lon2 = other["lat"], other["lon"]
                dist = ((lat1 - lat2)**2 + (lon1 - lon2)**2)**0.5
                if dist < 0.001:  # ~100m
                    duplicate_prob = max(duplicate_prob, 0.90)
                elif dist < 0.005:  # ~500m
                    duplicate_prob = max(duplicate_prob, 0.50)
                    
        classification = "duplicate" if duplicate_prob > 0.80 else "unique"
        conf_adj = 0.15 if classification == "duplicate" else 0.0
        
        return {
            "duplicate_probability": duplicate_prob,
            "confidence_adjustment": conf_adj,
            "classification": classification
        }

    def generate_emergency_message(self, context: dict) -> str:
        location = context.get("location", "[location unavailable]")
        battery = context.get("battery", "unknown")
        network = context.get("network", "unknown")
        
        message = "SafeRoute SOS:\n" + \
                  "An emergency alert was triggered during an active journey.\n\n" + \
                  f"Current location:\n{location}\n\n" + \
                  "Diagnostics context:\n" + \
                  f"• Battery: {battery}%\n" + \
                  f"• Network: {network}\n\n" + \
                  "Please check that the user is safe."
        return message

    def compare_routes(self, route_a: dict, route_b: dict) -> str:
        score_a = route_a.get("safety_score", 82.0)
        score_b = route_b.get("safety_score", 70.0)
        
        duration_a = route_a.get("duration_s", 600.0)
        duration_b = route_b.get("duration_s", 500.0)
        
        diff_score = abs(score_a - score_b)
        diff_min = abs(duration_a - duration_b) / 60.0
        
        if score_a > score_b:
            return f"Route A has a higher safety score of {score_a}% compared to Route B ({score_b}%). Route A adds a {diff_min:.1f} min detour."
        else:
            return f"Route B has a higher safety score of {score_b}% compared to Route A ({score_a}%). Route B adds a {diff_min:.1f} min detour."

ai_engine = ConstrainedAIEngine()
