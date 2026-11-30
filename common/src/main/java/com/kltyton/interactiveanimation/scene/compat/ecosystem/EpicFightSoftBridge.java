package com.kltyton.interactiveanimation.scene.compat.ecosystem;

import com.kltyton.interactiveanimation.api.compat.CombatBridgeRegistry;
import net.minecraft.world.entity.Entity;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;

/** Zero-reflection optional soft bridge for Epic Fight (loaded only when mod "epicfight" is present). */
final class EpicFightSoftBridge {
    private EpicFightSoftBridge() {}

    static void install() {
        CombatBridgeRegistry.register(new CombatBridgeRegistry.Bridge() {
            @Override
            public String modId() {
                return "epicfight";
            }

            @Override
            public CombatBridgeRegistry.CombatState queryState(Entity entity) {
                try {
                    LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(entity, LivingEntityPatch.class);
                    if (patch == null) return CombatBridgeRegistry.CombatState.NONE;
                    EntityState st = patch.getEntityState();
                    if (st == null) return CombatBridgeRegistry.CombatState.NONE;
                    boolean battleMode = patch instanceof PlayerPatch<?> playerPatch && playerPatch.isEpicFightMode();
                    boolean stunned = st.hurt() || st.knockDown() || patch.isStunned();
                    return new CombatBridgeRegistry.CombatState(
                            st.attacking(), stunned, false,
                            battleMode, false, 3.0, "epicfight", "epicfight");
                } catch (LinkageError | RuntimeException ignored) {
                    return CombatBridgeRegistry.CombatState.NONE;
                }
            }
        });
    }
}
