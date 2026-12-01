package com.kltyton.interactiveanimation.scene.entity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Archetype-aware bone alias resolver for vanilla entities (A20).
 *
 * <p>Allows scenes authored with standard Bedrock/AnimCue bone names (such as {@code torso},
 * {@code leftArm}, {@code left_leg}, {@code head}, {@code root}) to seamlessly resolve against
 * vanilla bipeds, villagers, quadrupeds, armor stands, vehicles, and item/block visuals without
 * requiring manual per-mob bone remap tables.</p>
 */
public final class VanillaEntityRigAdapter {
    private static final Map<String, List<String>> ALIASES = buildAliases();

    private VanillaEntityRigAdapter() {}

    /**
     * Resolves a bone from {@code lookup} using exact match first, followed by archetype-aware
     * vanilla aliases.
     */
    public static <T> T resolveBone(String requestedName, Function<String, T> lookup) {
        if (requestedName == null || requestedName.isBlank() || lookup == null) return null;
        T direct = lookup.apply(requestedName);
        if (direct != null) return direct;

        String normalized = requestedName.toLowerCase(Locale.ROOT);
        if (!normalized.equals(requestedName)) {
            T lower = lookup.apply(normalized);
            if (lower != null) return lower;
        }
        List<String> candidates = ALIASES.get(normalized);
        if (candidates != null) {
            for (String candidate : candidates) {
                T found = lookup.apply(candidate);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Returns the ordered fallback alias list for {@code boneName} (empty if none). */
    public static List<String> aliasesFor(String boneName) {
        if (boneName == null || boneName.isBlank()) return List.of();
        return ALIASES.getOrDefault(boneName.toLowerCase(Locale.ROOT), List.of());
    }

    private static Map<String, List<String>> buildAliases() {
        Map<String, List<String>> map = new LinkedHashMap<>();
        map.put("torso", List.of("body", "chest", "waist"));
        map.put("body", List.of("torso", "chest", "waist", "root"));
        map.put("head", List.of("head_parts", "hat", "neck"));
        map.put("left_arm", List.of("leftArm", "left_front_leg", "arms", "left_wing"));
        map.put("leftarm", List.of("left_arm", "left_front_leg", "arms", "left_wing"));
        map.put("right_arm", List.of("rightArm", "right_front_leg", "arms", "right_wing"));
        map.put("rightarm", List.of("right_arm", "right_front_leg", "arms", "right_wing"));
        map.put("left_leg", List.of("leftLeg", "left_hind_leg", "leg1", "left_foot"));
        map.put("leftleg", List.of("left_leg", "left_hind_leg", "leg1", "left_foot"));
        map.put("right_leg", List.of("rightLeg", "right_hind_leg", "leg0", "right_foot"));
        map.put("rightleg", List.of("right_leg", "right_hind_leg", "leg0", "right_foot"));
        map.put("left_front_leg", List.of("left_arm", "leg3", "front_left_leg"));
        map.put("right_front_leg", List.of("right_arm", "leg2", "front_right_leg"));
        map.put("left_hind_leg", List.of("left_leg", "leg1", "back_left_leg"));
        map.put("right_hind_leg", List.of("right_leg", "leg0", "back_right_leg"));
        map.put("root", List.of("body", "torso", "base", "bottom"));
        map.put("cape", List.of("cloak", "body"));
        return Map.copyOf(map);
    }
}
