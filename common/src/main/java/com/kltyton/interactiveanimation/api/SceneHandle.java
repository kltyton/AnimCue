package com.kltyton.interactiveanimation.api;

import java.util.Map;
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
}
