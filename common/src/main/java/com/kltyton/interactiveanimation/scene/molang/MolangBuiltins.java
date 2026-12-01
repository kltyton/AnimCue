package com.kltyton.interactiveanimation.scene.molang;

import com.kltyton.interactiveanimation.api.molang.MolangContext;
import com.kltyton.interactiveanimation.scene.compat.EntityMetricsCompat;
import com.kltyton.interactiveanimation.scene.compat.MolangLevelCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Built-in standard MoLang {@code query.*} / {@code q.*} superset covering
 * Bedrock, GeckoLib 4/5, PAL, SBM (MolangEntityContext + MolangLivingContext), and KBR common queries.
 */
public final class MolangBuiltins {
    private MolangBuiltins() {}

    public static double resolveQuery(String name, double[] args, MolangContext ctx) {
        if (ctx == null) ctx = MolangContext.EMPTY;
        Entity entity = ctx.entity();
        LivingEntity living = entity instanceof LivingEntity l ? l : null;
        Level level = ctx.level();
        float pt = ctx.partialTick();

        return switch (name) {
            // ==================== Timeline & Scene ====================
            case "anim_time" -> ctx.animTime();
            case "scene_length", "anim_length" -> ctx.animLength();
            case "anim_progress" -> ctx.animLength() > 1e-6 ? ctx.animTime() / ctx.animLength() : 0.0;
            case "frame_alpha" -> pt;
            case "delta_time" -> 0.05;
            case "controller_speed" -> 1.0;
            case "life_time" -> entity != null ? (entity.tickCount + pt) / 20.0 : ctx.animTime();
            case "actor_count" -> 1.0;
            case "get_actor_info_id" -> entity != null ? entity.getId() : 0.0;

            // ==================== Entity State (GeckoLib / PAL / SBM) ====================
            case "is_on_ground" -> bool(entity != null && entity.onGround());
            case "is_alive" -> bool(entity != null && entity.isAlive());
            case "is_in_water" -> bool(entity != null && entity.isInWater());
            case "is_in_water_or_rain" -> bool(entity != null && entity.isInWaterOrRain());
            case "is_in_contact_with_water" -> bool(MolangLevelCompat.isInContactWithWater(entity));
            case "is_in_lava" -> bool(entity != null && entity.isInLava());
            case "is_on_fire" -> bool(entity != null && entity.isOnFire());
            case "is_sprinting" -> bool(entity != null && entity.isSprinting());
            case "is_sneaking" -> bool(entity != null && entity.isCrouching());
            case "is_swimming" -> bool(entity != null && entity.isSwimming());
            case "is_riding" -> bool(entity != null && entity.isPassenger());
            case "has_rider" -> bool(entity != null && entity.isVehicle());
            case "has_player_rider" -> bool(entity != null && entity.getFirstPassenger() instanceof Player);
            case "is_silent" -> bool(entity != null && entity.isSilent());
            case "is_no_gravity" -> bool(entity != null && entity.isNoGravity());
            case "has_gravity" -> bool(entity != null && !entity.isNoGravity());
            case "has_collision" -> bool(entity != null && !entity.noPhysics);
            case "is_invisible" -> bool(entity != null && entity.isInvisible());
            case "is_glowing" -> bool(entity != null && entity.isCurrentlyGlowing());
            case "is_fire_immune" -> bool(entity != null && entity.fireImmune());
            case "is_breathing" -> bool(entity != null && !entity.isUnderWater());
            case "is_moving" -> bool(entity != null && entity.getDeltaMovement().horizontalDistanceSqr() > 1e-6);
            case "has_owner" -> bool(MolangLevelCompat.hasOwner(entity));
            case "is_leashed" -> bool(entity instanceof Mob mob && mob.isLeashed());
            case "is_saddled" -> bool(MolangLevelCompat.isSaddled(entity));
            case "is_angry" -> bool(entity instanceof NeutralMob neutral && neutral.isAngry());
            case "has_target" -> {
                if (entity instanceof Mob mob && mob.getTarget() != null) yield 1.0;
                yield (level != null && !level.isClientSide()) ? 0.0 : Double.NaN;
            }
            case "is_in_love" -> (level != null && !level.isClientSide()) ? 0.0 : Double.NaN;
            case "can_fly" -> bool(entity instanceof Player p && p.getAbilities().mayfly);
            case "can_climb" -> bool(living != null && living.onClimbable());
            case "is_wall_climbing" -> bool(living != null && living.onClimbable());

            // ==================== Position & Kinematics ====================
            case "position_x" -> entity != null ? entity.getX() : 0.0;
            case "position_y" -> entity != null ? entity.getY() : 0.0;
            case "position_z" -> entity != null ? entity.getZ() : 0.0;
            case "position" -> {
                if (entity == null) yield 0.0;
                int axis = args != null && args.length > 0 ? (int) Math.round(args[0]) : 0;
                yield switch (axis) {
                    case 1 -> entity.getY();
                    case 2 -> entity.getZ();
                    default -> entity.getX();
                };
            }
            case "ground_speed", "modified_move_speed" -> entity != null
                    ? Math.hypot(entity.getDeltaMovement().x, entity.getDeltaMovement().z) * 20.0 : 0.0;
            case "vertical_speed" -> entity != null ? entity.getDeltaMovement().y * 20.0 : 0.0;
            case "yaw_speed" -> entity != null ? (entity.getYRot() - entity.yRotO) : 0.0;
            case "body_x_rotation" -> entity != null ? Mth.lerp(pt, entity.xRotO, entity.getXRot()) : 0.0;
            case "body_y_rotation" -> living != null ? Mth.rotLerp(pt, living.yBodyRotO, living.yBodyRot)
                    : (entity != null ? Mth.rotLerp(pt, entity.yRotO, entity.getYRot()) : 0.0);
            case "head_x_rotation" -> entity != null ? Mth.lerp(pt, entity.xRotO, entity.getXRot()) : 0.0;
            case "head_y_rotation" -> living != null
                    ? Mth.wrapDegrees(Mth.rotLerp(pt, living.yHeadRotO, living.yHeadRot)
                            - Mth.rotLerp(pt, living.yBodyRotO, living.yBodyRot))
                    : 0.0;
            case "rider_body_y_rotation" -> {
                Entity rider = entity != null ? entity.getFirstPassenger() : null;
                yield rider != null ? Mth.rotLerp(pt, rider.yRotO, rider.getYRot()) : 0.0;
            }
            case "rider_head_x_rotation" -> {
                Entity rider = entity != null ? entity.getFirstPassenger() : null;
                yield rider != null ? Mth.lerp(pt, rider.xRotO, rider.getXRot()) : 0.0;
            }
            case "rider_head_y_rotation" -> {
                Entity rider = entity != null ? entity.getFirstPassenger() : null;
                yield rider instanceof LivingEntity rl
                        ? Mth.wrapDegrees(Mth.rotLerp(pt, rl.yHeadRotO, rl.yHeadRot) - Mth.rotLerp(pt, rl.yBodyRotO, rl.yBodyRot))
                        : 0.0;
            }
            case "cardinal_facing", "cardinal_facing_2d", "cardinal_player_facing" ->
                    entity != null ? cardinalFacingIndex(entity.getDirection()) : 2.0;
            case "movement_direction" -> {
                if (entity == null) yield 0.0;
                Vec3 v = entity.getDeltaMovement();
                yield v.horizontalDistanceSqr() < 1e-6 ? entity.getYRot() : Math.toDegrees(Math.atan2(-v.x, v.z));
            }

            // ==================== Living & Player ====================
            case "health" -> living != null ? living.getHealth() : 0.0;
            case "max_health" -> living != null ? living.getMaxHealth() : 0.0;
            case "health_ratio" -> living != null && living.getMaxHealth() > 0.0F
                    ? living.getHealth() / living.getMaxHealth() : 0.0;
            case "is_baby" -> bool(living != null && living.isBaby());
            case "is_sleeping" -> bool(living != null && living.isSleeping());
            case "is_using_item" -> bool(living != null && living.isUsingItem());
            case "is_blocking", "blocking" -> bool(living != null && living.isBlocking());
            case "is_fall_flying" -> bool(living != null && living.isFallFlying());
            case "is_hurt" -> bool(living != null && living.hurtTime > 0);
            case "hurt_time" -> living != null ? living.hurtTime : 0.0;
            case "death_ticks" -> living != null ? living.deathTime : 0.0;
            case "invulnerable_ticks" -> com.kltyton.interactiveanimation.scene.compat.EntityStateCompat.invulnerableTime(entity);
            case "movement_speed" -> living != null ? living.getSpeed() : 0.0;
            case "scale" -> entity != null ? EntityMetricsCompat.entityScale(entity) : 1.0;
            case "armor_value" -> living != null ? living.getArmorValue() : 0.0;
            case "arrow_count" -> living != null ? living.getArrowCount() : 0.0;
            case "has_head_gear" -> bool(living != null && !living.getItemBySlot(EquipmentSlot.HEAD).isEmpty());
            case "equipment_count" -> living != null ? countEquipment(living) : 0.0;
            case "player_level" -> entity instanceof Player p ? p.experienceLevel : 0.0;
            case "limb_swing", "modified_distance_moved" -> living != null ? living.walkAnimation.position(pt) : 0.0;
            case "limb_swing_amount" -> living != null ? living.walkAnimation.speed(pt) : 0.0;
            case "main_hand_item_max_duration", "item_max_use_duration" -> living != null
                    ? EntityMetricsCompat.itemMaxUseDuration(living, living.getMainHandItem()) : 0.0;
            case "main_hand_item_use_duration" -> living != null && living.isUsingItem()
                    ? living.getTicksUsingItem() / 20.0 : 0.0;
            case "max_durability" -> {
                ItemStack st = living != null ? living.getMainHandItem() : ItemStack.EMPTY;
                yield st.isEmpty() ? 0.0 : st.getMaxDamage();
            }
            case "remaining_durability" -> {
                ItemStack st = living != null ? living.getMainHandItem() : ItemStack.EMPTY;
                yield st.isEmpty() ? 0.0 : Math.max(0, st.getMaxDamage() - st.getDamageValue());
            }
            case "is_enchanted" -> bool(living != null && living.getMainHandItem().isEnchanted());
            case "is_stackable" -> bool(living != null && living.getMainHandItem().isStackable());
            case "sleep_rotation" -> {
                if (living == null) yield 0.0;
                Direction dir = living.getBedOrientation();
                yield dir != null ? dir.toYRot() : 0.0;
            }

            // ==================== World / Time / Weather ====================
            case "time_of_day" -> level != null ? Math.floorMod(MolangLevelCompat.dayTime(level), 24000L) / 24000.0 : 0.0;
            case "day" -> level != null ? Math.floorDiv(MolangLevelCompat.dayTime(level), 24000L) : 0.0;
            case "time_stamp" -> level != null ? level.getGameTime() : 0.0;
            case "is_day" -> bool(level != null && MolangLevelCompat.isDay(level));
            case "is_night" -> bool(level != null && !MolangLevelCompat.isDay(level));
            case "is_raining" -> bool(level != null && level.isRaining());
            case "is_thundering" -> bool(level != null && level.isThundering());
            case "moon_phase" -> level != null ? MolangLevelCompat.moonPhase(level, entity != null ? entity.blockPosition() : BlockPos.ZERO) : 0.0;
            case "moon_brightness" -> level != null ? MolangLevelCompat.moonBrightness(level, entity != null ? entity.blockPosition() : BlockPos.ZERO) : 0.0;

            default -> Double.NaN;
        };
    }

    private static double bool(boolean value) {
        return value ? 1.0 : 0.0;
    }

    private static int countEquipment(LivingEntity living) {
        int count = 0;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (!living.getItemBySlot(slot).isEmpty()) count++;
        }
        return count;
    }

    private static double cardinalFacingIndex(Direction dir) {
        return switch (dir) {
            case DOWN -> 0.0;
            case UP -> 1.0;
            case NORTH -> 2.0;
            case SOUTH -> 3.0;
            case WEST -> 4.0;
            case EAST -> 5.0;
        };
    }
}
