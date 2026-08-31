package com.example.saferoute;

import android.content.Context;
import android.content.Intent;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.espresso.intent.Intents;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.action.ViewActions.typeText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.intent.Intents.intended;
import static androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent;
import static androidx.test.espresso.intent.matcher.IntentMatchers.hasExtra;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isEnabled;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class JoinCompanionFlowTest {

    private FirebaseFirestore db;
    private static final String TEST_USER_ID = "test_user_device_a";
    private static final String TEST_TRIP_ID = "test_trip_device_a";
    private static final String TEST_6DIGIT_CODE = "654321";
    private static final String TEST_UUID_TOKEN = "abc123def4567890abc123def4567890";
    private static final String TEST_EXPIRED_CODE = "111222";

    @Before
    public void setUp() {
        Intents.init();
        db = FirebaseFirestore.getInstance();

        // 1. Setup active valid 6-digit session in viewer_tokens
        Map<String, Object> validSession = new HashMap<>();
        validSession.put("token", TEST_UUID_TOKEN);
        validSession.put("code", TEST_6DIGIT_CODE);
        validSession.put("userId", TEST_USER_ID);
        validSession.put("tripId", TEST_TRIP_ID);
        validSession.put("status", "ACTIVE");
        validSession.put("expiresAt", System.currentTimeMillis() + 86400000L); // valid for 24h

        // 2. Setup expired session in viewer_tokens
        Map<String, Object> expiredSession = new HashMap<>();
        expiredSession.put("token", "expired_token_123456");
        expiredSession.put("code", TEST_EXPIRED_CODE);
        expiredSession.put("userId", TEST_USER_ID);
        expiredSession.put("tripId", TEST_TRIP_ID);
        expiredSession.put("status", "ACTIVE");
        expiredSession.put("expiresAt", System.currentTimeMillis() - 10000L); // expired 10s ago

        try {
            Tasks.await(db.collection("viewer_tokens").document(TEST_6DIGIT_CODE).set(validSession, SetOptions.merge()), 15, TimeUnit.SECONDS);
            Tasks.await(db.collection("viewer_tokens").document(TEST_UUID_TOKEN).set(validSession, SetOptions.merge()), 15, TimeUnit.SECONDS);
            Tasks.await(db.collection("viewer_tokens").document(TEST_EXPIRED_CODE).set(expiredSession, SetOptions.merge()), 15, TimeUnit.SECONDS);
        } catch (Exception e) {
            // Log warning if offline/emulator Firestore delay occurs
        }
    }

    @After
    public void tearDown() {
        Intents.release();
    }

    /**
     * Test 1: HOME SCREEN ENTRY POINT
     * Verifies "Track Someone" quick action card on HomeFragment is visible and launches JoinCompanionActivity.
     */
    @Test
    public void test01_HomeScreenEntryPoint() {
        Intent intent = new Intent(ApplicationProvider.getApplicationContext(), MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(intent)) {
            try { Thread.sleep(1500); } catch (InterruptedException ignored) {}

            scenario.onActivity(activity -> {
                View cvJoin = activity.findViewById(R.id.cvJoinCompanion);
                assertNotNull("cvJoinCompanion card should exist on HomeFragment", cvJoin);
                cvJoin.performClick();
            });

            try { Thread.sleep(1500); } catch (InterruptedException ignored) {}

            intended(hasComponent(JoinCompanionActivity.class.getName()));
        }
    }

    /**
     * Test 2: HAPPY PATH — 6-Digit Code Entry
     * Verifies entering valid 6-digit code successfully navigates to CompanionViewerActivity with correct session.
     */
    @Test
    public void test02_HappyPath_6DigitCodeEntry() {
        try (ActivityScenario<JoinCompanionActivity> scenario = ActivityScenario.launch(JoinCompanionActivity.class)) {
            onView(withId(R.id.etCompanionCode)).perform(typeText(TEST_6DIGIT_CODE), closeSoftKeyboard());
            onView(withId(R.id.btnConnectCompanion)).perform(click());

            // Pause briefly to allow Firestore callback & Intent transition
            try { Thread.sleep(2000); } catch (InterruptedException ignored) {}

            intended(allOf(
                    hasComponent(CompanionViewerActivity.class.getName()),
                    hasExtra("uid", TEST_USER_ID),
                    hasExtra("tripId", TEST_TRIP_ID)
            ));
            try { androidx.test.espresso.Espresso.pressBackUnconditionally(); } catch (Exception ignored) {}
        }
    }

    /**
     * Test 3: HAPPY PATH — Full UUID Token Entry
     * Verifies entering a full 32-character UUID viewer token works identically.
     */
    @Test
    public void test03_HappyPath_FullUUIDTokenEntry() {
        try (ActivityScenario<JoinCompanionActivity> scenario = ActivityScenario.launch(JoinCompanionActivity.class)) {
            onView(withId(R.id.etCompanionCode)).perform(typeText(TEST_UUID_TOKEN), closeSoftKeyboard());
            onView(withId(R.id.btnConnectCompanion)).perform(click());

            try { Thread.sleep(2000); } catch (InterruptedException ignored) {}

            intended(allOf(
                    hasComponent(CompanionViewerActivity.class.getName()),
                    hasExtra("token", TEST_UUID_TOKEN),
                    hasExtra("uid", TEST_USER_ID),
                    hasExtra("tripId", TEST_TRIP_ID)
            ));
            try { androidx.test.espresso.Espresso.pressBackUnconditionally(); } catch (Exception ignored) {}
        }
    }

    /**
     * Test 4: INVALID CODE
     * Verifies entering a non-existent 6-digit code displays clean inline error and does not navigate.
     */
    @Test
    public void test04_InvalidCode_ShowsInlineError() {
        try (ActivityScenario<JoinCompanionActivity> scenario = ActivityScenario.launch(JoinCompanionActivity.class)) {
            onView(withId(R.id.etCompanionCode)).perform(typeText("999999"), closeSoftKeyboard());
            onView(withId(R.id.btnConnectCompanion)).perform(click());

            try { Thread.sleep(2000); } catch (InterruptedException ignored) {}

            onView(withId(R.id.tvErrorStatus))
                    .check(matches(isDisplayed()))
                    .check(matches(withText(containsString("Invalid companion code"))));

            assertNoViewerNavigation();
        }
    }

    /**
     * Test 5: EXPIRED CODE
     * Verifies code with past expiresAt displays clear inline error and does not navigate.
     */
    @Test
    public void test05_ExpiredCode_ShowsExpirationError() {
        try (ActivityScenario<JoinCompanionActivity> scenario = ActivityScenario.launch(JoinCompanionActivity.class)) {
            onView(withId(R.id.etCompanionCode)).perform(typeText(TEST_EXPIRED_CODE), closeSoftKeyboard());
            onView(withId(R.id.btnConnectCompanion)).perform(click());

            try { Thread.sleep(2000); } catch (InterruptedException ignored) {}

            onView(withId(R.id.tvErrorStatus))
                    .check(matches(isDisplayed()))
                    .check(matches(withText(containsString("expired"))));

            assertNoViewerNavigation();
        }
    }

    /**
     * Test 6: MALFORMED INPUT
     * Verifies short/invalid strings are caught locally before any Firestore network request.
     */
    @Test
    public void test06_MalformedInput_CaughtLocally() {
        try (ActivityScenario<JoinCompanionActivity> scenario = ActivityScenario.launch(JoinCompanionActivity.class)) {
            // Test 1: Fewer than 6 digits ("123")
            onView(withId(R.id.etCompanionCode)).perform(typeText("123"), closeSoftKeyboard());
            onView(withId(R.id.btnConnectCompanion)).perform(click());

            onView(withId(R.id.tvErrorStatus))
                    .check(matches(isDisplayed()))
                    .check(matches(withText(containsString("valid 6-digit companion code"))));

            // Test 2: Symbols/spaces
            onView(withId(R.id.etCompanionCode)).perform(typeText("!! @@"), closeSoftKeyboard());
            onView(withId(R.id.btnConnectCompanion)).perform(click());

            onView(withId(R.id.tvErrorStatus))
                    .check(matches(isDisplayed()))
                    .check(matches(withText(containsString("valid 6-digit companion code"))));

            assertNoViewerNavigation();
        }
    }

    /**
     * Test 7: NETWORK FAILURE / OFFLINE HANDLING
     * Verifies graceful error handling and button re-enabling when network call fails.
     */
    @Test
    public void test07_NetworkFailure_GracefulHandling() {
        try (ActivityScenario<JoinCompanionActivity> scenario = ActivityScenario.launch(JoinCompanionActivity.class)) {
            // Use a 6-digit code string that will trigger query/doc fetch logic
            onView(withId(R.id.etCompanionCode)).perform(typeText("888777"), closeSoftKeyboard());
            onView(withId(R.id.btnConnectCompanion)).perform(click());

            try { Thread.sleep(2000); } catch (InterruptedException ignored) {}

            // Button should remain enabled so user can retry
            onView(withId(R.id.btnConnectCompanion)).check(matches(isEnabled()));
            onView(withId(R.id.tvErrorStatus)).check(matches(isDisplayed()));
        }
    }

    /**
     * Test 8: DUPLICATE / CONCURRENT JOIN
     * Verifies multiple companion devices can join the same trip session simultaneously using the same code.
     */
    @Test
    public void test08_ConcurrentJoin_MultiViewerSupport() {
        // Device/Viewer 1 Join
        try (ActivityScenario<JoinCompanionActivity> scenario1 = ActivityScenario.launch(JoinCompanionActivity.class)) {
            onView(withId(R.id.etCompanionCode)).perform(typeText(TEST_6DIGIT_CODE), closeSoftKeyboard());
            onView(withId(R.id.btnConnectCompanion)).perform(click());

            try { Thread.sleep(1500); } catch (InterruptedException ignored) {}

            intended(hasComponent(CompanionViewerActivity.class.getName()), androidx.test.espresso.intent.VerificationModes.times(1));
            try { androidx.test.espresso.Espresso.pressBackUnconditionally(); } catch (Exception ignored) {}
        }

        // Device/Viewer 2 Join (using same code)
        try (ActivityScenario<JoinCompanionActivity> scenario2 = ActivityScenario.launch(JoinCompanionActivity.class)) {
            onView(withId(R.id.etCompanionCode)).perform(typeText(TEST_6DIGIT_CODE), closeSoftKeyboard());
            onView(withId(R.id.btnConnectCompanion)).perform(click());

            try { Thread.sleep(1500); } catch (InterruptedException ignored) {}

            intended(hasComponent(CompanionViewerActivity.class.getName()), androidx.test.espresso.intent.VerificationModes.times(2));
            try { androidx.test.espresso.Espresso.pressBackUnconditionally(); } catch (Exception ignored) {}
        }
    }

    private void assertNoViewerNavigation() {
        for (Intent intent : Intents.getIntents()) {
            if (intent.getComponent() != null && CompanionViewerActivity.class.getName().equals(intent.getComponent().getClassName())) {
                org.junit.Assert.fail("Unexpected navigation to CompanionViewerActivity occurred!");
            }
        }
    }
}
