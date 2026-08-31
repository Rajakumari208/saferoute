package com.example.saferoute;

import android.os.CountDownTimer;

/**
 * Helper to manage the Safe Arrival countdown.
 * Communicates with SOSService to trigger escalation if the user doesn't check in.
 */
public class SafeArrivalTimer {

    public interface TimerListener {
        void onTimerTick(long millisUntilFinished);
        void onTimerFinished();
    }

    private CountDownTimer timer;
    private long remainingMillis;
    private final TimerListener listener;

    public SafeArrivalTimer(long durationMillis, TimerListener listener) {
        this.listener = listener;
        this.remainingMillis = durationMillis;
    }

    public void start() {
        if (timer != null) timer.cancel();
        timer = new CountDownTimer(remainingMillis, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                remainingMillis = millisUntilFinished;
                if (listener != null) listener.onTimerTick(millisUntilFinished);
            }

            @Override
            public void onFinish() {
                if (listener != null) listener.onTimerFinished();
            }
        }.start();
    }

    public void cancel() {
        if (timer != null) timer.cancel();
    }

    public void extend(long extraMillis) {
        remainingMillis += extraMillis;
        start();
    }
}
