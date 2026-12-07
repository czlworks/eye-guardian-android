// SPDX-License-Identifier: Apache-2.0
package cn.eyeguard.distance;

import java.util.ArrayDeque;
import java.util.Arrays;

/** Pure decision logic: only consecutive verified face measurements can trigger protection. */
public final class DistanceEngine {
    public static final int MAX_MEASURED_CM = 1000;
    public enum Event { NONE, TRIGGER, RESTORE, FACE_LOST }
    private final ArrayDeque<Double> samples = new ArrayDeque<>();
    private long nearSince = -1, safeSince = -1, lastFace = -1, previousSample = -1;
    private long mutedUntil;
    private boolean active;
    private double filtered = Double.NaN;

    public Event update(long now, double cm, boolean verified, int limit, int margin, int delay, boolean autoRestore) {
        if (!verified || !Double.isFinite(cm) || cm < 5 || cm > MAX_MEASURED_CM) {
            nearSince = safeSince = -1;
            samples.clear(); filtered = Double.NaN;
            if (active && lastFace >= 0 && now - lastFace >= 3000) {
                active = false;
                return Event.FACE_LOST;
            }
            return Event.NONE;
        }
        if (previousSample >= 0 && now - previousSample > 900) {
            samples.clear(); nearSince = safeSince = -1;
        }
        previousSample = lastFace = now;
        samples.addLast(cm);
        if (samples.size() > 5) samples.removeFirst();
        double[] values = samples.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        filtered = values[values.length / 2];
        if (now < mutedUntil) { nearSince = safeSince = -1; return Event.NONE; }
        if (!active) {
            // The current sample must also be near; a stale median cannot cause a trigger.
            if (filtered < limit && cm < limit) {
                if (nearSince < 0) nearSince = now;
                if (samples.size() >= 3 && now - nearSince >= delay) {
                    active = true; nearSince = safeSince = -1;
                    return Event.TRIGGER;
                }
            } else nearSince = -1;
        } else if (autoRestore) {
            if (filtered >= limit + margin && cm >= limit + margin) {
                if (safeSince < 0) safeSince = now;
                if (now - safeSince >= 1000) {
                    active = false; nearSince = safeSince = -1;
                    return Event.RESTORE;
                }
            } else safeSince = -1;
        }
        return Event.NONE;
    }
    public void dismiss(long now, long snoozeMillis) {
        active = false; nearSince = safeSince = -1; samples.clear();
        filtered = Double.NaN; mutedUntil = now + snoozeMillis;
    }
    public boolean active() { return active; }
    public double distance() { return filtered; }
    public long mutedRemaining(long now) { return Math.max(0, mutedUntil - now); }
    public static double estimate(double referenceCm, double referenceSpan, double span) {
        if (referenceCm <= 0 || referenceSpan <= 0 || span <= 0) return Double.NaN;
        return referenceCm * referenceSpan / span;
    }
    public static double median(double[] samples) {
        double[] copy = samples.clone(); Arrays.sort(copy);
        if (copy.length == 0) return Double.NaN;
        return copy.length % 2 == 0 ? (copy[copy.length/2-1] + copy[copy.length/2])/2 : copy[copy.length/2];
    }
}
