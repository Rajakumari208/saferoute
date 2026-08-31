package com.example.saferoute;

import java.util.List;

public interface CommunityProvider {
    interface QueryCallback {
        void onSuccess(List<CommunityReport> reports, boolean isStale);
        void onFailure(Throwable t);
    }
    interface ActionCallback {
        void onSuccess();
        void onFailure(Throwable t);
    }
    void fetchReports(QueryCallback callback);
    void fetchCircleReports(QueryCallback callback);
    void submitReport(CommunityReport report, ActionCallback callback);
    void confirmReport(String reportId, String userId, ActionCallback callback);
    void disputeReport(String reportId, ActionCallback callback);
}
