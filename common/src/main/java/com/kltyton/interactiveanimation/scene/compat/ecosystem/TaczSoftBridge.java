package com.kltyton.interactiveanimation.scene.compat.ecosystem;

import com.kltyton.interactiveanimation.api.SocketRegistry;
import com.kltyton.interactiveanimation.api.compat.CombatBridgeRegistry;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Zero-reflection optional soft bridge for Timeless & Classics Zero (loaded only when mod "tacz" is present). */
final class TaczSoftBridge {
    private TaczSoftBridge() {}

    static void install() {
        CombatBridgeRegistry.register(new CombatBridgeRegistry.Bridge() {
            @Override
            public String modId() {
                return "tacz";
            }

            @Override
            public CombatBridgeRegistry.CombatState queryState(Entity entity) {
                try {
                    if (!(entity instanceof LivingEntity living)) return CombatBridgeRegistry.CombatState.NONE;
                    IGun gun = IGun.getIGunOrNull(living.getMainHandItem());
                    if (gun == null) return CombatBridgeRegistry.CombatState.NONE;
                    IGunOperator op = IGunOperator.fromLivingEntity(living);
                    boolean aiming = op != null && op.getSynIsAiming();
                    return new CombatBridgeRegistry.CombatState(false, false, false, true, aiming, 24.0, "firearm", "tacz");
                } catch (LinkageError | RuntimeException ignored) {
                    return CombatBridgeRegistry.CombatState.NONE;
                }
            }

            @Override
            public Runnable suspendCombat(Entity entity) {
                try {
                    if (entity instanceof LivingEntity living) {
                        IGunOperator op = IGunOperator.fromLivingEntity(living);
                        if (op != null) op.cancelReload();
                    }
                } catch (LinkageError | RuntimeException ignored) {}
                return () -> {};
            }
        });

        SocketRegistry.registerGlobalItem((holder, stack, socketId, handBase, partialTick) -> {
            try {
                if (IGun.getIGunOrNull(stack) == null) return null;
                return switch (socketId) {
                    case "grip", "weapon_grip" -> handBase.composeLocal(new Vec3(0.0, -0.02, 0.08), Vec3.ZERO);
                    case "foregrip", "offhand_grip" -> handBase.composeLocal(new Vec3(0.0, -0.03, 0.44), Vec3.ZERO);
                    case "magazine", "mag_well" -> handBase.composeLocal(new Vec3(0.0, -0.15, 0.26), Vec3.ZERO);
                    case "muzzle", "tip", "weapon_tip" -> handBase.composeLocal(new Vec3(0.0, 0.03, 0.85), Vec3.ZERO);
                    case "stock", "pommel" -> handBase.composeLocal(new Vec3(0.0, 0.01, -0.26), Vec3.ZERO);
                    default -> null;
                };
            } catch (LinkageError | RuntimeException ignored) {
                return null;
            }
        });
    }
}
