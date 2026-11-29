package dev.ryanhcode.createkraken.client;

public final class TentacleHitboxDebug {
    private static boolean enabled;

    private TentacleHitboxDebug() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static boolean toggle() {
        enabled = !enabled;
        return enabled;
    }
}
