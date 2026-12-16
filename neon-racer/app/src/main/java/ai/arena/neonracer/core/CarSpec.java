package ai.arena.neonracer.core;

/** Three selectable player cars with distinct handling profiles. */
public final class CarSpec {

    public final String name;
    public final int colorBody;
    public final int colorAccent;
    public final float topSpeedMult;
    public final float accelMult;
    public final float handlingMult;
    /** Bank points required to unlock (0 = free). */
    public final int unlockCost;

    private CarSpec(String name, int colorBody, int colorAccent,
                    float topSpeedMult, float accelMult, float handlingMult, int unlockCost) {
        this.name = name;
        this.colorBody = colorBody;
        this.colorAccent = colorAccent;
        this.topSpeedMult = topSpeedMult;
        this.accelMult = accelMult;
        this.handlingMult = handlingMult;
        this.unlockCost = unlockCost;
    }

    public static final CarSpec[] ALL = {
            new CarSpec("STREET GHOST", 0xFF29B6F6, 0xFF00E5FF, 1.00f, 1.00f, 1.00f, 0),
            new CarSpec("NEON VIPER", 0xFFAB47BC, 0xFFFF4081, 1.10f, 1.08f, 0.96f, 8000),
            new CarSpec("PHANTOM GT", 0xFF26A69A, 0xFF76FF03, 1.20f, 1.18f, 0.92f, 22000),
    };

    public static CarSpec get(int idx) {
        if (idx < 0 || idx >= ALL.length) {
            return ALL[0];
        }
        return ALL[idx];
    }
}
