package com.example.airmouse;

import android.os.Build;
import android.os.Trace;


public final class TraceMarks {
    private TraceMarks() {}

    public static void begin(String name) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
            Trace.beginSection(name);
        }
    }

    public static void end() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
            Trace.endSection();
        }
    }

    // Zero-length slice used to mark a discrete event (click/scroll) on the timeline.
    public static void event(String name) {
        begin(name);
        end();
    }

    // Numeric track (Perfetto counter). Used for sample intervals, cursor delta
    // magnitude and sensor-to-UDP latency so they can be queried from one trace.
    public static void counter(String name, long value) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Trace.setCounter(name, value);
        }
    }
}
