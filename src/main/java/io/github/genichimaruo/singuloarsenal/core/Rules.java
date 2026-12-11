package io.github.genichimaruo.singuloarsenal.core;

/**
 * Every balance number in the mod and the pure arithmetic behind it. Nothing here touches Minecraft, so
 * {@code tools/check.py} compiles this file alone and regression-tests it without starting the game.
 */
public final class Rules {
    private Rules() {}

    // ---- Energy ------------------------------------------------------------------------------------------------

    public static final int MEISSNER_CAPACITY = 240_000;
    public static final int DEGENERACY_CAPACITY = 2_000_000;
    public static final int COLLAPSAR_CAPACITY = 16_000_000;
    public static final int QUENCH_CAPACITY = 240_000;
    public static final int CASIMIR_CAPACITY = 1_000_000;
    public static final int REAVER_CAPACITY = 8_000_000;
    public static final int CANNON_CAPACITY = 16_000_000;

    /** A sneak-use on a power source requests one eighth of the tank, so large tanks do not take hundreds of clicks. */
    public static int chargeRequest(int capacity) {
        return Math.max(20_000, capacity / 8);
    }

    public static int clamp(int value, int capacity) {
        return Math.max(0, Math.min(value, capacity));
    }

    public static int accepted(int stored, int capacity, int requested) {
        return Math.min(Math.max(0, requested), capacity - clamp(stored, capacity));
    }

    /** Collapsar-class gear accretes mass pellets at this yield. It is one-way: the FE can never be drawn back out. */
    public static final int PELLET_FE = 500_000;

    public static boolean canAccrete(int stored, int capacity) {
        return capacity - clamp(stored, capacity) >= PELLET_FE;
    }

    // ---- Meissner suit: a superconductor expels fields and holds its position in a pinned flux lattice -------------

    public static final int DEFLECT_FE = 1_500;
    public static final int DEFLECT_COOLDOWN = 4;
    public static final int LENZ_FE = 800;
    public static final double LENZ_PUSH = 0.9;
    public static final float MEISSNER_LEG_SPEED = 0.07F;
    /** Paid in half-second lumps so a hovering player is not re-sent their boots every tick. */
    public static final int PIN_FE_PER_10_TICKS = 300;
    /** Flux creep: the pin always sags. It also keeps the descent above vanilla's anti-flight floating threshold. */
    public static final double FLUX_CREEP = -0.05;
    public static final int SQUID_RANGE = 24;

    public static boolean shouldPin(boolean grounded, boolean sneaking, boolean restricted, double verticalSpeed, int energy) {
        return !grounded && sneaking && !restricted && verticalSpeed < FLUX_CREEP && energy > 0;
    }

    /** Share a persistent current across pieces: returns the level every piece settles to; the remainder stays put. */
    public static int balanced(int total, int pieces) {
        return pieces <= 0 ? 0 : Math.max(0, total) / pieces;
    }

    // ---- Degeneracy plate: pressure holds until the Chandrasekhar limit, and then everything goes at once ---------

    /** Final damage per hit above this is converted into pressure instead of reaching the wearer. */
    public static final float CHANDRASEKHAR_LIMIT = 8F;
    public static final int PRESSURE_FE_PER_HP = 4_000;
    public static final int PRESSURE_MAX = 60;
    public static final int COLLAPSE_LOCKOUT = 600;
    public static final double COLLAPSE_RADIUS = 6;
    public static final float COLLAPSE_DAMAGE = 12;
    public static final float COLLAPSE_DAMAGE_PER_PRESSURE = 0.25F;
    public static final int VENT_MINIMUM = 15;
    public static final float BRACE_FACTOR = 0.7F;
    public static final int SLAM_FE_PER_BLOCK = 500;
    public static final int FILTER_FE = 2_000;

    /** How much of this hit exceeds the limit, in whole points of pressure the suit can afford. */
    public static int pressureFrom(float finalDamage, int energy) {
        if (!Float.isFinite(finalDamage) || finalDamage <= CHANDRASEKHAR_LIMIT) return 0;
        int wanted = (int) Math.ceil(finalDamage - CHANDRASEKHAR_LIMIT);
        return Math.min(wanted, Math.max(0, energy) / PRESSURE_FE_PER_HP);
    }

    public static float slamDamage(float blocks) {
        return Float.isFinite(blocks) && blocks >= 4 ? Math.min(30, blocks) : 0;
    }

    public static double slamRadius(float blocks) {
        return Math.min(7, 2 + Math.max(0, blocks) / 4);
    }

    public static float collapseDamage(int pressure) {
        return COLLAPSE_DAMAGE + Math.max(0, pressure) * COLLAPSE_DAMAGE_PER_PRESSURE;
    }

    // ---- Collapsar armor: nuclear-pasta lining with the same three phases as Singulo's accumulator -----------------

    public static final int LOAD_MAX = 100;
    public static final int PHASE_GNOCCHI = 0;
    public static final int PHASE_SPAGHETTI = 1;
    public static final int PHASE_LASAGNA = 2;
    public static final float GNOCCHI_SPEED = 0.15F;
    public static final float SPAGHETTI_REACH = 1F;
    public static final float SPAGHETTI_KNOCKBACK = 0.5F;
    public static final float LASAGNA_SPEED = -0.10F;
    public static final float LASAGNA_FACTOR = 0.7F;
    public static final int JET_BURST_FE = 200_000;
    public static final int JET_BURST_LOAD = 25;
    public static final int JET_BURST_COOLDOWN = 30;
    public static final double JET_BURST_SPEED = 2.1;
    public static final double JET_BURST_REAR_RANGE = 10;
    public static final float JET_BURST_DAMAGE = 24;
    public static final int CLEANSE_FE = 10_000;
    /** A full suit pays for damage instead of the wearer taking it. Deliberately ruinous: a full set holds 320 points. */
    public static final int SHIELD_FE_PER_HP = 200_000;
    public static final int HORIZON_FE = 8_000_000;
    public static final int HORIZON_TICKS = 60;
    public static final int HORIZON_COOLDOWN = 12_000;
    public static final float HORIZON_HEALTH_FRACTION = 0.4F;
    public static final double HORIZON_RADIUS = 9;
    public static final float HORIZON_DAMAGE = 60;

    /** How much of {@code damage} {@code fe} can pay for. */
    public static float shieldable(float damage, long fe) {
        return !Float.isFinite(damage) || damage <= 0 ? 0 : Math.min(damage, Math.max(0, fe) / (float) SHIELD_FE_PER_HP);
    }

    public static int phaseOf(int load) {
        int value = clamp(load, LOAD_MAX);
        return value <= 33 ? PHASE_GNOCCHI : value <= 66 ? PHASE_SPAGHETTI : PHASE_LASAGNA;
    }

    /** Two points per point of health actually lost, at most fifteen from one hit: no single blow forces lasagna. */
    public static int loadFromDamage(float damage) {
        return Float.isFinite(damage) && damage > 0 ? Math.min(15, (int) Math.ceil(damage * 2)) : 0;
    }

    public static boolean horizonCatches(float finalDamage, float health, boolean bypassesEverything, int energy, boolean ready) {
        return Float.isFinite(finalDamage) && finalDamage >= health && !bypassesEverything && ready && energy >= HORIZON_FE;
    }

    // ---- Quench saber ------------------------------------------------------------------------------------------

    public static final int QUENCH_MAX_CURRENT = 5;
    public static final int QUENCH_DECAY_TICKS = 120;
    public static final int QUENCH_FE = 8_000;
    public static final float QUENCH_DAMAGE = 10;
    public static final double QUENCH_RADIUS = 4.5;
    public static final int QUENCH_COOLDOWN = 60;

    /** Current after a landed hit; returns {@code QUENCH_MAX_CURRENT} exactly when this hit quenches. */
    public static int currentAfterHit(int current) {
        return Math.min(QUENCH_MAX_CURRENT, clamp(current, QUENCH_MAX_CURRENT) + 1);
    }

    // ---- Casimir blade -----------------------------------------------------------------------------------------

    public static final float CASIMIR_ARMOR_KEPT = 0.65F;
    public static final float CASIMIR_ARMED_BONUS = 1.5F;
    public static final int CASIMIR_CLOSE_TICKS = 16;
    public static final int CASIMIR_ARMED_TICKS = 120;
    public static final int CASIMIR_COOLDOWN = 160;
    public static final int CASIMIR_FE = 40_000;

    // ---- Tidal reaver ------------------------------------------------------------------------------------------

    public static final int STRESS_MAX = 5;
    public static final int STRESS_TICKS = 120;
    public static final float STRESS_DAMAGE_STEP = 0.08F;
    public static final int REAVER_MIN_HOLD = 10;
    public static final int REAVER_MAX_HOLD = 60;
    public static final int REAVER_COOLDOWN = 100;
    public static final int REAVER_FE_PER_10_TICKS = 150_000;
    public static final double REAVER_RANGE = 12;
    public static final double REAVER_FOCUS = 5.5;
    public static final double REAVER_PULL = 0.34;
    /** Bodies stop this far from the focus: nothing is pulled through the hole itself. */
    public static final double REAVER_STOP = 1.2;
    public static final double REAVER_HEAVY_PULL = 0.08;
    public static final float REAVER_HEAVY_HEALTH = 200;
    public static final float SHEAR_BASE = 16;
    public static final float SHEAR_PER_STRESS = 10;

    public static int stressAfterHit(int stress) {
        return Math.min(STRESS_MAX, clamp(stress, STRESS_MAX) + 1);
    }

    public static float stressMultiplier(int stress) {
        return 1 + clamp(stress, STRESS_MAX) * STRESS_DAMAGE_STEP;
    }

    public static float shearDamage(int stress) {
        return SHEAR_BASE + clamp(stress, STRESS_MAX) * SHEAR_PER_STRESS;
    }

    /** Render-only: how far a body is drawn out. Compressed sideways so the volume stays constant. */
    public static float stretchFor(float stress, float shearFade) {
        return 1 + Math.max(0, Math.min(STRESS_MAX, stress)) * 0.09F + Math.max(0, shearFade) * 1.1F;
    }

    /** A stretched body eases back to its own shape over this long once the stress lets go. */
    public static final int STRETCH_RELAX_TICKS = 50;

    /** 1 up to the moment of release, then a smooth fall to 0 over {@code ticks}. */
    public static float relaxing(float age, int ticks) {
        return 1 - ramp(age, 0, ticks);
    }

    // ---- Accretion jet cannon -------------------------------------------------------------------------------------

    /** How long one shot burns. The jet is at full length from its first tick. */
    public static final int CANNON_SHOT_TICKS = 40;
    public static final int CANNON_SHOT_GAP = 6;
    public static final int CANNON_MAGAZINE = 4;
    public static final int CANNON_PULSE = 5;
    public static final float CANNON_DAMAGE = 14;
    public static final float CANNON_ARMOR_KEPT = 0.4F;
    public static final double CANNON_RANGE = 80;
    /** Added to target hitboxes along the beam, so what looks hit is hit. */
    public static final double CANNON_HIT_WIDTH = 0.45;
    public static final int CANNON_SHOT_FE = 1_000_000;
    public static final int CANNON_COOLDOWN = 160;
    public static final int CANNON_SHORT_COOLDOWN = 20;
    /** How far past the first surface the shot can drill in breaking mode; the meltdown goes off where it gives out. */
    public static final double CANNON_BORE_DEPTH = 20;
    /** Half-width of the tunnel the shot drills in breaking mode. */
    public static final double CANNON_BORE_RADIUS = 1.75;
    /** The rings spool up for this long before the shot goes off. */
    public static final int CANNON_CHARGE_TICKS = 28;
    /** Singulo's beam charge at its own low pitch. It runs longer than the spool-up and is cut off the instant the shot goes off. */
    public static final float CANNON_CHARGE_PITCH = 1F;
    /** The Jet Forge's coil-and-drone spool under it, for weight. Slowed so its burst falls after the shot has already cut it off. */
    public static final float CANNON_CHARGE_BODY_PITCH = 0.8F;
    public static final float CANNON_BLAST_DAMAGE = 60;
    public static final double CANNON_BLAST_RADIUS = 7;
    public static final double CANNON_BLAST_RADIUS_PER_EXTRA = 1.5;

    public static double blastRadius(int modules) {
        return CANNON_BLAST_RADIUS + CANNON_BLAST_RADIUS_PER_EXTRA * Math.max(0, modules - 1);
    }

    /** Full damage at the centre, 40% at the edge. */
    public static float blastFalloff(double distance, double radius) {
        return (float) (1 - 0.6 * Math.max(0, Math.min(1, distance / radius)));
    }

    // ---- Assembly railgun -----------------------------------------------------------------------------------------
    // Timings, reach and damage are Singulo's gunner android's own, so the gun behaves the same in either pair of hands.

    public static final int RAIL_CAPACITY = 2_000_000;
    public static final int RAIL_SHOT_FE = 100_000;
    /** The parts fly from the back to the hands for this long after the gun is drawn; it cannot charge before. */
    public static final int RAIL_ASSEMBLE = 16;
    /** Hold use this long and the shot goes off by itself. Releasing early cancels it. */
    public static final int RAIL_CHARGE = 26;
    /** The three coils light, stock side first, at these ticks of the charge. */
    public static final int[] RAIL_STAGES = {6, 12, 19};
    /** The last stretch of the charge, where the sight blinks white. */
    public static final int RAIL_LOCK = 9;
    public static final int RAIL_FIRE = 12;
    public static final int RAIL_STOW = 12;
    /** How long the shot's light stays visible. */
    public static final int RAIL_BEAM_TICKS = 8;
    public static final double RAIL_RANGE = 32;
    /** Added to target hitboxes along the shot. */
    public static final double RAIL_RADIUS = 0.55;
    public static final float RAIL_DAMAGE = 20;
    public static final int RAIL_COOLDOWN = 100;

    /** 0 to 1 over the charge, or 0 when not charging. */
    public static float railCharge(float ticks) {
        return ticks <= 0 ? 0 : Math.min(1, ticks / RAIL_CHARGE);
    }

    // ---- Modules and the Module Integrator ---------------------------------------------------------------------------------

    public static final int INTEGRATOR_CAPACITY = 400_000;
    public static final int INTEGRATE_TICKS = 100;
    public static final int INTEGRATE_FE_PER_TICK = 2_000;
    public static final float CAPACITOR_BONUS = 0.5F;
    public static final double PLATING_ARMOR = 2;
    public static final double PLATING_TOUGHNESS = 1;
    public static final double THRUSTER_JUMP = 0.1;
    public static final double THRUSTER_STEP = 0.5;
    public static final float COOLANT_FACTOR = 0.75F;
    public static final float AMPLIFIER_BONUS = 0.15F;
    public static final int BITS_PER_MODULE = 2;
    /** Width of the fan of bits behind the wearer. */
    public static final double BIT_FAN_DEGREES = 110;
    public static final double BIT_RANGE = 16;
    public static final float BIT_DAMAGE = 5;
    public static final int BIT_FE = 1_500;

    public static final int METRIC_FE_PER_10_TICKS = 4_000;

    /** Sockets grow with what the gear cost to make: one at stage 2, three at stage 4, five at stage 5. */
    public static int moduleSlots(int stage) {
        return stage >= 5 ? 5 : stage >= 4 ? 3 : stage >= 2 ? 1 : 0;
    }

    public static int capacityWith(int base, int capacitors) {
        return (int) Math.min(Integer.MAX_VALUE, (long) base + (long) (base * (double) CAPACITOR_BONUS) * Math.max(0, capacitors));
    }

    public static int cooled(int ticks, int coolants) {
        return Math.max(1, Math.round(ticks * (float) Math.pow(COOLANT_FACTOR, Math.max(0, coolants))));
    }

    public static float amplified(int amplifiers) {
        return 1 + AMPLIFIER_BONUS * Math.max(0, amplifiers);
    }

    // ---- Reload choreography: each curve is 0 at rest and runs over reload progress 0..1 --------------------------------------

    private static float ramp(float p, float from, float to) {
        float k = Math.max(0, Math.min(1, (p - from) / (to - from)));
        return k * k * (3 - 2 * k);
    }

    /** Weapon turned over to reach the magazine. */
    public static float reloadTilt(float p) {
        return ramp(p, 0.06F, 0.22F) * (1 - ramp(p, 0.84F, 0.98F));
    }

    /** Heat vents raised, right after firing. */
    public static float reloadVent(float p) {
        return ramp(p, 0, 0.08F) * (1 - ramp(p, 0.76F, 0.86F));
    }

    /** How far the magazine has left its well. */
    public static float reloadMagazine(float p) {
        return p < 0.48F ? ramp(p, 0.14F, 0.3F) : 1 - ramp(p, 0.48F, 0.68F);
    }

    /** Between dropping the old magazine and bringing up the new one there is none attached. */
    public static boolean reloadMagazineGone(float p) {
        return p > 0.3F && p < 0.48F;
    }

    /** Support hand down at the magazine well. */
    public static float reloadReach(float p) {
        return ramp(p, 0.1F, 0.24F) * (1 - ramp(p, 0.66F, 0.76F));
    }

    /** Charging handle pulled back and released. */
    public static float reloadCock(float p) {
        return ramp(p, 0.72F, 0.8F) * (1 - ramp(p, 0.82F, 0.9F));
    }

    /** The one kick of a shot going off: 1 as it fires, gone within half a second. */
    public static float cannonKick(float age) {
        if (age < 0 || age >= 10) return 0;
        float left = 1 - age / 10;
        return left * left;
    }

    /** The jet flashes wide as it lights, settles within a few ticks, and pinches off over the last few. */
    public static float cannonRadius(float age) {
        if (age < 0) return 0;
        float settle = Math.min(1, age / 4);
        float tail = Math.max(0, Math.min(1, (CANNON_SHOT_TICKS - age) / 8));
        return (0.8F + (0.44F - 0.8F) * settle) * tail;
    }

    /** 0 for a broad turbulent jet, 1 for a tight white beam. */
    public static float cannonFocus(float age) {
        return Math.max(0, Math.min(1, age / 3));
    }

    // ---- Mining tools -------------------------------------------------------------------------------------------------------

    public static final int PICK_CAPACITY = 240_000;
    public static final int TIER4_TOOL_CAPACITY = 2_000_000;
    public static final int DRILL_CAPACITY = 16_000_000;
    public static final int PICK_FE = 150;
    public static final int BREAKER_FE = 1_000;
    public static final int SAW_FE = 800;
    public static final int DRILL_FE = 2_500;
    public static final int SCAN_FE = 20_000;
    public static final int SCAN_RADIUS = 16;
    public static final int SCAN_MAX = 256;
    public static final int SCAN_COOLDOWN = 60;
    /** Sensitivity steps, as on Singulo's neutrino scanner. */
    public static final int SCAN_MAX_TIER = 3;
    /** How long the scan's markers stay up. */
    public static final int SCAN_TICKS = 200;
    public static final int TREE_LIMIT = 256;
    public static final int VEIN_LIMIT = 64;
    public static final int DRILL_SINGLE = 0, DRILL_AREA = 1, DRILL_VEIN = 2;
    public static final float OVERCLOCK_BONUS = 0.4F;

    public static float overclocked(int modules) {
        return 1 + OVERCLOCK_BONUS * Math.max(0, modules);
    }

    /** Pellets one canister holds: sixty-four stacks. */
    public static final int CANISTER_CAPACITY = 4_096;

    // ---- Utility modules ---------------------------------------------------------------------------------------------------

    /** Per item smelted on the way out of the block. */
    public static final int SMELT_FE = 400;
    /** What one induction coil moves out of the chestpiece each second. */
    public static final int INDUCTION_FE_PER_SECOND = 20_000;
    /** Per item or orb the collector brings in. */
    public static final int COLLECT_FE = 20;
    public static final int COLLECT_INTERVAL = 4;
    public static final double COLLECT_RADIUS = 6, COLLECT_RADIUS_STEP = 3, COLLECT_RADIUS_MAX = 16;

    public static double collectRadius(int modules) {
        return modules <= 0 ? 0 : Math.min(COLLECT_RADIUS_MAX, COLLECT_RADIUS + COLLECT_RADIUS_STEP * (modules - 1));
    }

    /** How much one second of induction may move: no more than the coils carry, the chestpiece holds, or the item has room for. */
    public static int induced(int available, int room, int coils) {
        return (int) Math.max(0, Math.min(Math.min(available, room), (long) INDUCTION_FE_PER_SECOND * Math.max(0, coils)));
    }

    // ---- Readouts ----------------------------------------------------------------------------------------------------------

    private static final String[] ENERGY_UNITS = {"k", "M", "G", "T", "P"};

    /** 999, 12.3k, 4.5M: three significant digits, as Singulo shows energy. */
    public static String compactEnergy(long fe) {
        double value = Math.abs((double) fe);
        if (value < 1000) return Long.toString(fe);
        int unit = -1;
        while (value >= 999.5 && unit < ENERGY_UNITS.length - 1) {
            value /= 1000;
            unit++;
        }
        String number = String.format(java.util.Locale.ROOT, value < 9.995 ? "%.2f" : value < 99.95 ? "%.1f" : "%.0f", value);
        if (number.contains(".")) number = number.replaceAll("0+$", "").replaceAll("\\.$", "");
        return (fe < 0 ? "-" : "") + number + ENERGY_UNITS[unit];
    }
}
