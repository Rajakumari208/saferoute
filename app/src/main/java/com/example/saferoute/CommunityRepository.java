package com.example.saferoute;

import java.util.List;

public class CommunityRepository {
    private final CommunityProvider communityProvider;

    public CommunityRepository(CommunityProvider communityProvider) {
        this.communityProvider = communityProvider;
    }

    public void fetchReports(CommunityProvider.QueryCallback callback) {
        communityProvider.fetchReports(callback);
    }

    public void fetchCircleReports(CommunityProvider.QueryCallback callback) {
        communityProvider.fetchCircleReports(callback);
    }

    public void submitReport(CommunityReport report, CommunityProvider.ActionCallback callback) {
        communityProvider.submitReport(report, callback);
    }

    public void confirmReport(String reportId, String userId, CommunityProvider.ActionCallback callback) {
        communityProvider.confirmReport(reportId, userId, callback);
    }

    public void disputeReport(String reportId, CommunityProvider.ActionCallback callback) {
        communityProvider.disputeReport(reportId, callback);
    }
}
