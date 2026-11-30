package com.kltyton.interactiveanimation.api;

import com.kltyton.interactiveanimation.scene.anchor.SemanticAnchorResolver;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * Global extensible registry of 6DoF named sockets for entities, weapons/items, vehicles, and blocks.
 * Mods and soft-compat bridges register real model/weapon/vehicle sockets here without reflection.
 */
public final class SocketRegistry {
    private static final Map<EntityType<?>, List<SceneSocket.EntityProvider>> ENTITY_PROVIDERS = new ConcurrentHashMap<>();
    private static final List<SceneSocket.EntityProvider> GLOBAL_ENTITY_PROVIDERS = new CopyOnWriteArrayList<>();

    private static final Map<Item, List<SceneSocket.ItemProvider>> ITEM_PROVIDERS = new ConcurrentHashMap<>();
    private static final List<SceneSocket.ItemProvider> GLOBAL_ITEM_PROVIDERS = new CopyOnWriteArrayList<>();

    private static final Map<Block, List<SceneSocket.BlockProvider>> BLOCK_PROVIDERS = new ConcurrentHashMap<>();
    private static final List<SceneSocket.BlockProvider> GLOBAL_BLOCK_PROVIDERS = new CopyOnWriteArrayList<>();

    private SocketRegistry() {}

    public static void registerEntity(EntityType<?> type, SceneSocket.EntityProvider provider) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(provider, "provider");
        ENTITY_PROVIDERS.computeIfAbsent(type, ignored -> new CopyOnWriteArrayList<>()).add(provider);
    }

    public static void registerGlobalEntity(SceneSocket.EntityProvider provider) {
        GLOBAL_ENTITY_PROVIDERS.add(Objects.requireNonNull(provider, "provider"));
    }

    public static void registerItem(Item item, SceneSocket.ItemProvider provider) {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(provider, "provider");
        ITEM_PROVIDERS.computeIfAbsent(item, ignored -> new CopyOnWriteArrayList<>()).add(provider);
    }

    public static void registerGlobalItem(SceneSocket.ItemProvider provider) {
        GLOBAL_ITEM_PROVIDERS.add(Objects.requireNonNull(provider, "provider"));
    }

    public static void registerBlock(Block block, SceneSocket.BlockProvider provider) {
        Objects.requireNonNull(block, "block");
        Objects.requireNonNull(provider, "provider");
        BLOCK_PROVIDERS.computeIfAbsent(block, ignored -> new CopyOnWriteArrayList<>()).add(provider);
    }

    public static void registerGlobalBlock(SceneSocket.BlockProvider provider) {
        GLOBAL_BLOCK_PROVIDERS.add(Objects.requireNonNull(provider, "provider"));
    }

    /** Resolves a named socket on an entity (including held-item weapon sockets and vehicle/humanoid fallbacks). */
    public static SceneSocket.Transform resolveEntitySocket(Entity entity, String socketId, float partialTick) {
        if (entity == null || socketId == null || socketId.isBlank()) return null;
        String key = socketId.trim().toLowerCase(Locale.ROOT);

        List<SceneSocket.EntityProvider> specific = ENTITY_PROVIDERS.get(entity.getType());
        if (specific != null) {
            for (SceneSocket.EntityProvider p : specific) {
                SceneSocket.Transform t = p.resolve(entity, key, partialTick);
                if (t != null) return t;
            }
        }
        for (SceneSocket.EntityProvider p : GLOBAL_ENTITY_PROVIDERS) {
            SceneSocket.Transform t = p.resolve(entity, key, partialTick);
            if (t != null) return t;
        }

        // Check held item weapon/prop sockets if socket name matches weapon semantics or an item provider responds.
        if (entity instanceof LivingEntity living) {
            ItemStack mainHand = living.getMainHandItem();
            if (!mainHand.isEmpty()) {
                SceneSocket.Transform handBase = builtinEntitySocket(entity, "right_hand");
                SceneSocket.Transform itemSock = resolveItemSocket(living, mainHand, key, handBase, partialTick);
                if (itemSock != null) return itemSock;
            }
        }
        return builtinEntitySocket(entity, key);
    }

    public static SceneSocket.Transform resolveItemSocket(Entity holder, ItemStack stack, String socketId,
                                                          SceneSocket.Transform handBase, float partialTick) {
        if (stack == null || stack.isEmpty() || socketId == null || socketId.isBlank()) return null;
        String key = socketId.trim().toLowerCase(Locale.ROOT);
        SceneSocket.Transform base = handBase != null ? handBase
                : (holder != null ? builtinEntitySocket(holder, "right_hand") : new SceneSocket.Transform(Vec3.ZERO, new Quaternionf(), new Vec3(0, 0, 1)));

        List<SceneSocket.ItemProvider> specific = ITEM_PROVIDERS.get(stack.getItem());
        if (specific != null) {
            for (SceneSocket.ItemProvider p : specific) {
                SceneSocket.Transform t = p.resolve(holder, stack, key, base, partialTick);
                if (t != null) return t;
            }
        }
        for (SceneSocket.ItemProvider p : GLOBAL_ITEM_PROVIDERS) {
            SceneSocket.Transform t = p.resolve(holder, stack, key, base, partialTick);
            if (t != null) return t;
        }
        return builtinItemSocket(key, base);
    }

    public static SceneSocket.Transform resolveBlockSocket(Level level, BlockPos pos, BlockState state, String socketId) {
        if (pos == null || state == null || socketId == null || socketId.isBlank()) return null;
        String key = socketId.trim().toLowerCase(Locale.ROOT);
        List<SceneSocket.BlockProvider> specific = BLOCK_PROVIDERS.get(state.getBlock());
        if (specific != null) {
            for (SceneSocket.BlockProvider p : specific) {
                SceneSocket.Transform t = p.resolve(level, pos, state, key);
                if (t != null) return t;
            }
        }
        for (SceneSocket.BlockProvider p : GLOBAL_BLOCK_PROVIDERS) {
            SceneSocket.Transform t = p.resolve(level, pos, state, key);
            if (t != null) return t;
        }
        return builtinBlockSocket(pos, state, key);
    }

    public static SceneSocket.Transform builtinEntitySocket(Entity entity, String key) {
        TargetAnchor.SemanticPoint semantic = switch (key) {
            case "head" -> TargetAnchor.SemanticPoint.HEAD;
            case "eye", "eyes" -> TargetAnchor.SemanticPoint.EYE;
            case "neck" -> TargetAnchor.SemanticPoint.NECK;
            case "chest", "torso" -> TargetAnchor.SemanticPoint.CHEST;
            case "front_chest" -> TargetAnchor.SemanticPoint.FRONT_CHEST;
            case "back", "back_holster" -> TargetAnchor.SemanticPoint.BACK;
            case "waist", "hip" -> TargetAnchor.SemanticPoint.WAIST;
            case "left_shoulder" -> TargetAnchor.SemanticPoint.LEFT_SHOULDER;
            case "right_shoulder" -> TargetAnchor.SemanticPoint.RIGHT_SHOULDER;
            case "left_hand", "off_hand" -> TargetAnchor.SemanticPoint.LEFT_HAND;
            case "right_hand", "main_hand" -> TargetAnchor.SemanticPoint.RIGHT_HAND;
            case "weapon_grip", "grip" -> TargetAnchor.SemanticPoint.WEAPON_GRIP;
            case "weapon_tip", "tip", "muzzle" -> TargetAnchor.SemanticPoint.WEAPON_TIP;
            case "mount_seat", "seat", "seat_0" -> TargetAnchor.SemanticPoint.MOUNT_SEAT;
            case "feet", "root" -> TargetAnchor.SemanticPoint.FEET;
            default -> null;
        };
        if (semantic != null) {
            TargetAnchor.Transform t = SemanticAnchorResolver.resolve(entity, semantic);
            return new SceneSocket.Transform(t.position(), t.orientation(), t.surfaceNormal());
        }
        // Built-in vehicle side handles & boarding steps relative to entity bounding box.
        double halfW = Math.max(0.3, entity.getBbWidth() * 0.5);
        double h = Math.max(0.5, entity.getBbHeight());
        float yaw = entity.getYRot();
        Quaternionf rot = new Quaternionf().rotationY((float) Math.toRadians(-yaw));
        var base = new SceneSocket.Transform(entity.position(), rot, new Vec3(-Math.sin(Math.toRadians(yaw)), 0.0, Math.cos(Math.toRadians(yaw))));
        return switch (key) {
            case "door_handle_left" -> base.composeLocal(new Vec3(halfW + 0.05, h * 0.55, 0.1), Vec3.ZERO);
            case "door_handle_right" -> base.composeLocal(new Vec3(-(halfW + 0.05), h * 0.55, 0.1), Vec3.ZERO);
            case "step_left" -> base.composeLocal(new Vec3(halfW + 0.12, h * 0.18, 0.0), Vec3.ZERO);
            case "step_right" -> base.composeLocal(new Vec3(-(halfW + 0.12), h * 0.18, 0.0), Vec3.ZERO);
            case "roof_hatch" -> base.composeLocal(new Vec3(0.0, h + 0.02, 0.0), Vec3.ZERO);
            default -> null;
        };
    }

    private static SceneSocket.Transform builtinItemSocket(String key, SceneSocket.Transform handBase) {
        return switch (key) {
            case "grip", "weapon_grip" -> handBase.composeLocal(new Vec3(0.0, 0.0, 0.08), Vec3.ZERO);
            case "foregrip", "offhand_grip" -> handBase.composeLocal(new Vec3(0.0, -0.02, 0.42), Vec3.ZERO);
            case "magazine", "mag_well" -> handBase.composeLocal(new Vec3(0.0, -0.14, 0.24), Vec3.ZERO);
            case "tip", "weapon_tip", "muzzle" -> handBase.composeLocal(new Vec3(0.0, 0.02, 0.72), Vec3.ZERO);
            case "pommel", "stock" -> handBase.composeLocal(new Vec3(0.0, 0.0, -0.22), Vec3.ZERO);
            default -> null;
        };
    }

    private static SceneSocket.Transform builtinBlockSocket(BlockPos pos, BlockState state, String key) {
        Vec3 center = Vec3.atCenterOf(pos);
        Direction facing = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? state.getValue(BlockStateProperties.HORIZONTAL_FACING)
                : (state.hasProperty(BlockStateProperties.FACING) ? state.getValue(BlockStateProperties.FACING) : Direction.SOUTH);
        float yaw = facing.toYRot();
        Quaternionf q = new Quaternionf().rotationY((float) Math.toRadians(-yaw));
        var base = new SceneSocket.Transform(center, q, new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ()));
        return switch (key) {
            case "center" -> base;
            case "top", "seat" -> base.composeLocal(new Vec3(0.0, 0.5, 0.0), Vec3.ZERO);
            case "knob", "handle", "door_handle" -> base.composeLocal(new Vec3(0.32, 0.0, 0.45), Vec3.ZERO);
            case "lever", "button", "interact" -> base.composeLocal(new Vec3(0.0, 0.05, 0.38), Vec3.ZERO);
            default -> base;
        };
    }
}
