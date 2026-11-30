package com.kltyton.interactiveanimation.api.compat;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.world.entity.Entity;

/**
 * Zero-reflection SPI for coordinating interactive scenes with combat overhaul mods
 * (such as Epic Fight, Better Combat, and TaCZ) without hard dependencies.
 */
public final class CombatBridgeRegistry {
    private static final List<Bridge> BRIDGES = new CopyOnWriteArrayList<>();

    private CombatBridgeRegistry() {}

    public record CombatState(boolean attacking, boolean staggered, boolean blocking,
                              boolean twoHanded, boolean aiming, double weaponReachBlocks,
                              String weaponCategory, String sourceMod) {
        public static final CombatState NONE = new CombatState(false, false, false, false, false, 3.0, "none", "");
    }

    public interface Bridge {
        String modId();

        default CombatState queryState(Entity entity) {
            return CombatState.NONE;
        }

        /**
         * Temporarily suspends conflicting external combat animations/inputs while an AnimCue scene owns the entity.
         *
         * @return an idempotent restore callback invoked automatically when the scene releases the entity
         */
        default Runnable suspendCombat(Entity entity) {
            return () -> {};
        }
    }

    public static void register(Bridge bridge) {
        Objects.requireNonNull(bridge, "bridge");
        if (BRIDGES.stream().noneMatch(b -> b.modId().equals(bridge.modId()))) {
            BRIDGES.add(bridge);
        }
    }

    public static List<Bridge> bridges() {
        return List.copyOf(BRIDGES);
    }

    public static CombatState queryState(Entity entity) {
        if (entity == null || BRIDGES.isEmpty()) return CombatState.NONE;
        for (Bridge b : BRIDGES) {
            CombatState state = b.queryState(entity);
            if (state != null && !state.equals(CombatState.NONE)) {
                return state;
            }
        }
        return CombatState.NONE;
    }

    public static Runnable suspendAll(Entity entity) {
        if (entity == null || BRIDGES.isEmpty()) return () -> {};
        List<Runnable> restores = new ArrayList<>(BRIDGES.size());
        for (Bridge b : BRIDGES) {
            Runnable r = b.suspendCombat(entity);
            if (r != null) restores.add(r);
        }
        return () -> {
            for (int i = restores.size() - 1; i >= 0; i--) {
                restores.get(i).run();
            }
        };
    }
}
