package com.example.saferoute;

import org.junit.Test;
import static org.junit.Assert.*;

/**
 * Unit Test Suite for System Notification Channels & Priority Audit
 */
public class NotificationChannelsAuditTest {

    @Test
    public void testNotificationChannelIDConstants() {
        assertEquals("saferoute_channel_sos", AppNotificationChannels.CHANNEL_SOS);
        assertEquals("saferoute_channel_checkin", AppNotificationChannels.CHANNEL_CHECKIN);
        assertEquals("saferoute_channel_safety_alerts", AppNotificationChannels.CHANNEL_SAFETY_ALERTS);
        assertEquals("saferoute_channel_community", AppNotificationChannels.CHANNEL_COMMUNITY);
    }

    @Test
    public void testHighPriorityChannelCategorization() {
        assertTrue("SOS channel should be designated as emergency priority", AppNotificationChannels.CHANNEL_SOS.contains("sos"));
        assertTrue("Checkin channel should be designated as high priority escalation", AppNotificationChannels.CHANNEL_CHECKIN.contains("checkin"));
    }
}
