package com.kltyton.interactiveanimation.api;

import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleFunction;
import net.minecraft.world.entity.Entity;

public interface SceneHandle {
    enum State { APPROACHING, PLAYING, FINISHED, CANCELLED }

    State state();
    Map<String, AlignmentResult> alignmentResults();
    Object binding(String role);
    void cancel();
    void useWorldCoordinates(String role);
    void follow(String role, Entity carrier);

    default SceneId sceneId() {
        return null;
    }

    default UUID sessionId() {
        return null;
    }

    default void setWarpTarget(String anchorId, MotionWarp.Target target) {
        throw new UnsupportedOperationException("Motion warp targets are not supported by this scene handle");
    }

    default void setAnchorProvider(String anchorId, TargetAnchor.Provider provider) {
        throw new UnsupportedOperationException("Dynamic anchor providers are not supported by this scene handle");
    }

    default void branchTo(SceneId target, SceneBranch.Transition transition) {
        throw new UnsupportedOperationException("Runtime scene branching is not supported by this scene handle");
    }

    default void detachRole(String role) {
        throw new UnsupportedOperationException("Detaching individual roles is not supported by this scene handle");
    }

    /** Dynamically binds or replaces an entity/item/block on an existing role mid-scene. */
    default void replaceRole(String role, Object newBinding) {
        throw new UnsupportedOperationException("Dynamic role replacement is not supported by this scene handle");
    }

    /** Spawns a scene-owned virtual prop attached to a participant socket. */
    default void spawnProp(SceneProp.Spec spec) {
        throw new UnsupportedOperationException("Scene props are not supported by this scene handle");
    }

    /** Smoothly transfers an active virtual prop to another role/socket. */
    default void transferProp(SceneProp.Transfer transfer) {
        throw new UnsupportedOperationException("Scene prop transfer is not supported by this scene handle");
    }

    /** Releases an active virtual prop (optionally spawning an ItemEntity drop in the world). */
    default void releaseProp(String propId, boolean dropInWorld) {
        throw new UnsupportedOperationException("Scene prop release is not supported by this scene handle");
    }

    /** Pushes an interrupt sub-state on a state-machine-backed scene. */
    default void pushInterruptState(String stateName, double crossfadeSeconds, SceneBlend.Curve curve) {
        throw new UnsupportedOperationException("State machine interrupt push is not supported by this scene handle");
    }

    /** Returns the active state name when driven by a {@link SceneStateMachine}, or {@code null}. */
    default String currentStateName() {
        return null;
    }

    /** Writes a MoLang {@code v.*} / {@code variable.*} value into this running scene's variable store. */
    default void setVariable(String name, double value) {}

    /** Reads a MoLang {@code v.*} / {@code variable.*} value from this running scene's variable store. */
    default double getVariable(String name) {
        return 0.0;
    }

    /** Samples a latency-compensated historical server pose for {@code role} rewound by {@code rewindSeconds} (A04). */
    default Optional<BoneTrack.Pose> sampleRewoundPose(String role, double rewindSeconds) {
        return Optional.empty();
    }

    /** Dynamically binds a new participant into an existing or previously detached role mid-scene (A18). */
    default void addParticipant(String role, Object binding) {
        replaceRole(role, binding);
    }

    /** Returns the bone-mask and layering configuration active on this scene (A15/A16). */
    default SceneLayer.Config layer() {
        return SceneLayer.Config.BASE;
    }

    /** Returns the authoritative playback epoch for this scene (incremented on branch/loop restart, C14). */
    default int epoch() {
        return 0;
    }

    /** Returns the names of roles currently defined on this scene. */
    default Set<String> roles() {
        return Set.of();
    }

    /**
     * Updates this scene's local playback rate multiplier at runtime without resetting phase,
     * branch crossfades, keyframes, or active leases ({@code 0.0} = paused/hitstop, {@code 1.0} = normal,
     * {@code (0, 1)} = slow motion, {@code > 1} = fast-forward).
     * Composes multiplicatively with the host world clock and any configured time-scale provider,
     * and is preserved across {@link #branchTo(SceneId, SceneBranch.Transition)}.
     */
    default void setPlaybackRate(double rate) {
        throw new UnsupportedOperationException("Dynamic playback rate is not supported by this scene handle");
    }

    /** Returns this scene's configured local playback rate multiplier (default {@code 1.0}). */
    default double playbackRate() {
        return 1.0;
    }

    /**
     * Installs or replaces a dynamic per-tick time-scale provider evaluated against this handle
     * (pass {@code null} to clear). Preserved across {@link #branchTo(SceneId, SceneBranch.Transition)}.
     */
    default void setTimeScaleProvider(ToDoubleFunction<SceneHandle> provider) {
        throw new UnsupportedOperationException("Dynamic time scale providers are not supported by this scene handle");
    }

    /**
     * Returns the live effective playback rate driving this scene (host world clock × local rate × dynamic provider).
     */
    default double effectivePlaybackRate() {
        return playbackRate();
    }
}
