package com.example.saferoute;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import java.util.Locale;

/**
 * Helper to handle Text-to-Speech narration for navigation steps.
 */
public class RouteNarrator implements TextToSpeech.OnInitListener {

    private static final String TAG = "RouteNarrator";
    private TextToSpeech tts;
    private boolean isReady = false;
    private boolean isEnabled = true;
    private int lastSpokenStepIndex = -1;
    private Context appContext;

    public RouteNarrator(Context context) {
        if (context != null) {
            this.appContext = context.getApplicationContext();
        }
        tts = new TextToSpeech(context, this);
        refreshEnabledState();
    }

    public void refreshEnabledState() {
        if (appContext != null) {
            boolean prefEnabled = appContext.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE)
                    .getBoolean("ttsAlertsEnabled", true);
            this.isEnabled = prefEnabled;
        }
    }

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            Locale defaultLocale = Locale.getDefault();
            int result = tts.isLanguageAvailable(defaultLocale);
            if (result == TextToSpeech.LANG_AVAILABLE || result == TextToSpeech.LANG_COUNTRY_AVAILABLE || result == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE) {
                tts.setLanguage(defaultLocale);
            } else {
                tts.setLanguage(Locale.US);
            }
            isReady = true;
        } else {
            Log.e(TAG, "TextToSpeech init failed with status: " + status);
        }
    }

    public void setEnabled(boolean enabled) {
        this.isEnabled = enabled;
        if (!enabled && tts != null) {
            tts.stop();
        }
    }

    public boolean isEnabled() {
        refreshEnabledState();
        return isEnabled;
    }

    public void resetStepIndex() {
        this.lastSpokenStepIndex = -1;
    }

    public void speakStep(String instruction, int stepIndex) {
        refreshEnabledState();
        if (!isEnabled || !isReady || instruction == null || instruction.isEmpty()) {
            return;
        }
        if (stepIndex == lastSpokenStepIndex) {
            // Already spoken for this step boundary; do not repeat while stationary
            return;
        }
        lastSpokenStepIndex = stepIndex;
        tts.speak(instruction, TextToSpeech.QUEUE_FLUSH, null, null);
    }

    public void speak(String text) {
        refreshEnabledState();
        if (isReady && isEnabled && text != null && !text.isEmpty()) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, null);
        }
    }

    public void speakForce(String text) {
        if (isReady && text != null && !text.isEmpty()) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, null);
        }
    }

    public void interruptForEmergency() {
        if (tts != null) {
            tts.stop();
        }
    }

    public void stop() {
        if (tts != null) {
            tts.stop();
        }
    }

    public String getConciseAction(String instruction) {
        if (instruction == null || instruction.isEmpty()) return "Continue straight";
        String inst = instruction.trim().toLowerCase();
        
        // Remove common fillers
        inst = inst.replaceAll("\\b(please|kindly|now|then|after that|now proceed to|go ahead and)\\b", "");
        
        if (inst.contains("left")) {
            return "Turn left";
        } else if (inst.contains("right")) {
            return "Turn right";
        } else if (inst.contains("straight") || inst.contains("continue")) {
            return "Continue straight";
        } else if (inst.contains("arrive") || inst.contains("destination")) {
            return "You have arrived";
        } else if (inst.contains("recalculate") || inst.contains("deviation") || inst.contains("left the route")) {
            return "You have left the route, recalculating";
        }
        
        // Capitalize first letter
        if (inst.length() > 0) {
            return Character.toUpperCase(inst.charAt(0)) + inst.substring(1);
        }
        return "Continue straight";
    }

    public void shutdown() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
    }
}
