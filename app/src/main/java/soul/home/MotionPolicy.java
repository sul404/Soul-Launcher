package soul.home;

/** Distance in pixels, velocity in pixels/second, time in milliseconds. */
final class MotionPolicy {
    private MotionPolicy() {}

    static int scale(int millis, int speed) {
        if (millis <= 0) return 0;
        return Math.round(millis * (speed == 0 ? .72f : speed == 2 ? 1.28f : 1f));
    }

    static int travel(float pixels, int width, float speed, boolean returning) {
        if (width <= 0 || pixels <= 0) return 0;
        float distance = Math.min(1f, pixels / width);
        float nominal = (returning ? 92 : 122) + (returning ? 130 : 195) * (float)Math.sqrt(distance);
        // A fling can shorten the glide. A slow release never forces a long tail.
        float pagesPerSecond = Math.max(0, speed) / width;
        return Math.round(Math.max(85f, nominal / (1f + Math.min(5f, pagesPerSecond) * .13f)));
    }

    static boolean commit(float delta, float speed, int slop, float density, int width, boolean page) {
        float distance = Math.abs(delta);
        if (distance <= Math.max(slop, 8 * density)) return false;
        boolean fast = Math.abs(speed) >= 680 * density;
        if (fast && delta * speed < 0) return false;
        // Only an actual page is allowed a short fling. Boundary shortcuts and
        // panels need deliberate travel even if the finger is moving fast.
        if (page && fast && distance >= Math.max(slop * 1.5f, 18 * density)) return true;
        float threshold = page ? Math.max(42 * density, Math.min(width * .18f, 82 * density)) : 42 * density;
        return distance >= Math.max(slop * 2, threshold);
    }

    static int hold(int system, int option) {
        // Respect an extended system touch-and-hold delay.
        if (system > 550 || option == 1) return system;
        return option == 0 ? Math.min(system, 320) : Math.max(system, 650);
    }

    static float edge(float drag, int width) {
        float limit = Math.max(1, width * .105f);
        return drag * .26f / (1f + .26f * Math.abs(drag) / limit);
    }
}
