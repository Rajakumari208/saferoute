package com.example.saferoute;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class CommunityRepositoryTest {

    static class MockCommunityProvider implements CommunityProvider {
        private final List<CommunityReport> reports = new ArrayList<>();
        private final boolean fail;

        public MockCommunityProvider(boolean fail) {
            this.fail = fail;
        }

        @Override
        public void fetchReports(QueryCallback callback) {
            if (fail) {
                callback.onFailure(new Exception("Database error"));
            } else {
                callback.onSuccess(reports, false);
            }
        }

        @Override
        public void fetchCircleReports(QueryCallback callback) {
            if (fail) {
                callback.onFailure(new Exception("Database error"));
            } else {
                callback.onSuccess(reports, false);
            }
        }

        @Override
        public void submitReport(CommunityReport report, ActionCallback callback) {
            if (fail) {
                callback.onFailure(new Exception("Write failed"));
            } else {
                reports.add(report);
                callback.onSuccess();
            }
        }

        @Override
        public void confirmReport(String reportId, String userId, ActionCallback callback) {
            if (fail) {
                callback.onFailure(new Exception("Transaction failed"));
            } else {
                for (CommunityReport r : reports) {
                    if (r.getReportId().equals(reportId)) {
                        r.setConfirmedCount(r.getConfirmedCount() + 1);
                        if (r.getConfirmedByUids() == null) {
                            r.setConfirmedByUids(new ArrayList<>());
                        }
                        r.getConfirmedByUids().add(userId);
                    }
                }
                callback.onSuccess();
            }
        }

        @Override
        public void disputeReport(String reportId, ActionCallback callback) {
            if (fail) {
                callback.onFailure(new Exception("Dispute failed"));
            } else {
                callback.onSuccess();
            }
        }
    }

    @Test
    public void testSubmitAndFetchReport() {
        MockCommunityProvider provider = new MockCommunityProvider(false);
        CommunityRepository repo = new CommunityRepository(provider);

        CommunityReport report = new CommunityReport("rep-1", "user-1", null, "hazard", "Blocked sidewalk", null);
        repo.submitReport(report, new CommunityProvider.ActionCallback() {
            @Override
            public void onSuccess() {
                // pass
            }

            @Override
            public void onFailure(Throwable t) {
                fail(t.getMessage());
            }
        });

        repo.fetchReports(new CommunityProvider.QueryCallback() {
            @Override
            public void onSuccess(List<CommunityReport> reports, boolean isStale) {
                assertEquals(1, reports.size());
                assertEquals("Blocked sidewalk", reports.get(0).getDescription());
            }

            @Override
            public void onFailure(Throwable t) {
                fail(t.getMessage());
            }
        });
    }

    @Test
    public void testConfirmReport() {
        MockCommunityProvider provider = new MockCommunityProvider(false);
        CommunityRepository repo = new CommunityRepository(provider);

        CommunityReport report = new CommunityReport("rep-1", "user-1", null, "incident", "Lighting issue", null);
        provider.reports.add(report);

        repo.confirmReport("rep-1", "user-2", new CommunityProvider.ActionCallback() {
            @Override
            public void onSuccess() {
                // pass
            }

            @Override
            public void onFailure(Throwable t) {
                fail(t.getMessage());
            }
        });

        assertEquals(1, report.getConfirmedCount());
        assertTrue(report.getConfirmedByUids().contains("user-2"));
    }
}
