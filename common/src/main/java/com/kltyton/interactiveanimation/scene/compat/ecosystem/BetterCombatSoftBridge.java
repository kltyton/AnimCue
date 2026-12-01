package com.kltyton.interactiveanimation.scene.compat.ecosystem;

import com.kltyton.interactiveanimation.api.SocketRegistry;
import com.kltyton.interactiveanimation.api.compat.CombatBridgeRegistry;
import com.kltyton.interactiveanimation.client.compat.ecosystem.BetterCombatClientBridge;
import com.kltyton.interactiveanimation.scene.compat.EntityStateCompat;
import net.bettercombat.api.WeaponAttributes;
import net.bettercombat.logic.WeaponRegistry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Zero-reflection optional soft bridge for Better Combat (loaded only when mod "bettercombat" is present). */
final class BetterCombatSoftBridge {
    private BetterCombatSoftBridge() {}

    static void install() {
        CombatBridgeRegistry.register(new CombatBridgeRegistry.Bridge() {
            @Override
            public String modId() {
                return "bettercombat";
            }

            @Override
            public CombatBridgeRegistry.CombatState queryState(Entity entity) {
                try {
                    boolean attacking = false;
                    boolean hasWeapon = false;
                    boolean twoHanded = false;
                    double reach = 3.0;
                    String category = "melee";
                    if (entity instanceof LivingEntity living) {
                        boolean clientSide = entity.level().isClientSide();
                        attacking = EntityStateCompat.isSwinging(living)
                                || (clientSide
                                        ? BetterCombatClientBridge.isLocalAttacking(entity)
                                        : BetterCombatAttackTracker.isServerAttacking(entity));
                        WeaponAttributes attrs = WeaponRegistry.getAttributes(living.getMainHandItem());
                        if (attrs != null) {
                            hasWeapon = true;
                            twoHanded = attrs.isTwoHanded();
                            reach = Math.max(1.5, attrs.attackRange());
                            if (attrs.category() != null && !attrs.category().isBlank()) category = attrs.category();
                        }
                    }
                    if (!attacking && !hasWeapon) {
                        return CombatBridgeRegistry.CombatState.NONE;
                    }
                    return new CombatBridgeRegistry.CombatState(attacking, false, false, twoHanded, false, reach, category, "bettercombat");
                } catch (LinkageError | RuntimeException ignored) {
                    return CombatBridgeRegistry.CombatState.NONE;
                }
            }

            @Override
            public Runnable suspendCombat(Entity entity) {
                try {
                    if (entity != null) {
                        if (entity.level().isClientSide()) {
                            BetterCombatClientBridge.cancelLocalUpswing(entity);
                        } else {
                            BetterCombatAttackTracker.clear(entity);
                        }
                    }
                } catch (LinkageError | RuntimeException ignored) {}
                return () -> {};
            }
        });

        SocketRegistry.registerGlobalItem((holder, stack, socketId, handBase, partialTick) -> {
            try {
                WeaponAttributes attrs = WeaponRegistry.getAttributes(stack);
                if (attrs == null) return null;
                double tipLen = Math.min(1.6, Math.max(0.55, attrs.attackRange() * 0.28));
                return switch (socketId) {
                    case "foregrip", "offhand_grip" -> attrs.isTwoHanded()
                            ? handBase.composeLocal(new Vec3(0.0, -0.02, tipLen * 0.38), Vec3.ZERO) : null;
                    case "tip", "weapon_tip" -> handBase.composeLocal(new Vec3(0.0, 0.02, tipLen), Vec3.ZERO);
                    default -> null;
                };
            } catch (LinkageError | RuntimeException ignored) {
                return null;
            }
        });
    }
}
