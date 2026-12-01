package com.kltyton.interactiveanimation.api;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Bone-level ownership and blending mask for interactive scenes (A15).
 *
 * <p>Allows an interactive scene to claim specific anatomical regions (e.g., upper body, arms,
 * head, legs, or root motion) so independent scenes can safely coexist on the same entity without
 * conflicting bone overrides.</p>
 */
public final class BoneMask {
    public static final Set<String> UPPER_BODY_BONES = Set.of(
            "body", "torso", "chest", "waist", "neck", "head",
            "left_arm", "right_arm", "leftArm", "rightArm",
            "left_sleeve", "right_sleeve", "left_item", "right_item", "cape");
    public static final Set<String> LOWER_BODY_BONES = Set.of(
            "hips", "pelvis", "left_leg", "right_leg", "leftLeg", "rightLeg",
            "left_pants", "right_pants", "tail");
    public static final Set<String> LEFT_ARM_BONES = Set.of("left_arm", "leftArm", "left_sleeve", "left_item");
    public static final Set<String> RIGHT_ARM_BONES = Set.of("right_arm", "rightArm", "right_sleeve", "right_item");
    public static final Set<String> ARMS_BONES = union(LEFT_ARM_BONES, RIGHT_ARM_BONES);
    public static final Set<String> HEAD_BONES = Set.of("head", "hat", "neck", "jaw", "ear_left", "ear_right");

    public static final BoneMask FULL = new BoneMask(true, Set.of(), Set.of(), true, true);
    public static final BoneMask UPPER_BODY = include(UPPER_BODY_BONES, false, false);
    public static final BoneMask LOWER_BODY = include(LOWER_BODY_BONES, true, false);
    public static final BoneMask ARMS = include(ARMS_BONES, false, false);
    public static final BoneMask LEFT_ARM = include(LEFT_ARM_BONES, false, false);
    public static final BoneMask RIGHT_ARM = include(RIGHT_ARM_BONES, false, false);
    public static final BoneMask HEAD = include(HEAD_BONES, false, true);
    public static final BoneMask ROOT_ONLY = new BoneMask(false, Set.of(), Set.of(), true, false);
    public static final BoneMask NO_ROOT = new BoneMask(true, Set.of(), Set.of(), false, false);

    private final boolean allBonesByDefault;
    private final Set<String> included;
    private final Set<String> excluded;
    private final boolean rootMotion;
    private final boolean cameraControl;

    private BoneMask(boolean allBonesByDefault, Set<String> included, Set<String> excluded,
                     boolean rootMotion, boolean cameraControl) {
        this.allBonesByDefault = allBonesByDefault;
        this.included = Collections.unmodifiableSet(normalize(included));
        this.excluded = Collections.unmodifiableSet(normalize(excluded));
        this.rootMotion = rootMotion;
        this.cameraControl = cameraControl;
    }

    public static BoneMask include(Collection<String> bones, boolean rootMotion, boolean cameraControl) {
        return new BoneMask(false, bones == null ? Set.of() : new LinkedHashSet<>(bones), Set.of(),
                rootMotion, cameraControl);
    }

    public static BoneMask exclude(Collection<String> excludedBones, boolean rootMotion, boolean cameraControl) {
        return new BoneMask(true, Set.of(), excludedBones == null ? Set.of() : new LinkedHashSet<>(excludedBones),
                rootMotion, cameraControl);
    }

    public boolean includesBone(String boneName) {
        if (boneName == null || boneName.isBlank()) return false;
        String key = boneName.toLowerCase(Locale.ROOT);
        if (excluded.contains(key)) return false;
        return allBonesByDefault || included.contains(key);
    }

    public boolean allBonesByDefault() {
        return allBonesByDefault;
    }

    public Set<String> includedBones() {
        return included;
    }

    public Set<String> excludedBones() {
        return excluded;
    }

    public boolean controlsRootMotion() {
        return rootMotion;
    }

    public boolean controlsCamera() {
        return cameraControl;
    }

    public BoneMask withRootMotion(boolean enabled) {
        return new BoneMask(allBonesByDefault, included, excluded, enabled, cameraControl);
    }

    public BoneMask withCameraControl(boolean enabled) {
        return new BoneMask(allBonesByDefault, included, excluded, rootMotion, enabled);
    }

    public BoneMask andAlso(BoneMask other) {
        if (other == null) return this;
        boolean all = this.allBonesByDefault || other.allBonesByDefault;
        Set<String> inc = new LinkedHashSet<>(this.included);
        inc.addAll(other.included);
        Set<String> exc = new LinkedHashSet<>();
        if (all) {
            for (String b : this.excluded) {
                if (!other.includesBone(b)) exc.add(b);
            }
            for (String b : other.excluded) {
                if (!this.includesBone(b)) exc.add(b);
            }
        }
        return new BoneMask(all, inc, exc, this.rootMotion || other.rootMotion,
                this.cameraControl || other.cameraControl);
    }

    /** Returns true if two masks claim at least one common bone or both claim root motion. */
    public boolean overlaps(BoneMask other) {
        if (other == null) return false;
        if (this.rootMotion && other.rootMotion) return true;
        if (this.allBonesByDefault && other.allBonesByDefault) return true;
        if (this.allBonesByDefault) {
            for (String bone : other.included) {
                if (!this.excluded.contains(bone)) return true;
            }
            return false;
        }
        if (other.allBonesByDefault) {
            for (String bone : this.included) {
                if (!other.excluded.contains(bone)) return true;
            }
            return false;
        }
        for (String bone : this.included) {
            if (other.included.contains(bone)) return true;
        }
        return false;
    }

    private static Set<String> normalize(Collection<String> raw) {
        if (raw == null || raw.isEmpty()) return Set.of();
        Set<String> out = new LinkedHashSet<>(raw.size());
        for (String s : raw) {
            if (s != null && !s.isBlank()) out.add(s.toLowerCase(Locale.ROOT));
        }
        return out;
    }

    private static Set<String> union(Set<String> a, Set<String> b) {
        Set<String> out = new LinkedHashSet<>(a);
        out.addAll(b);
        return Collections.unmodifiableSet(out);
    }
}
