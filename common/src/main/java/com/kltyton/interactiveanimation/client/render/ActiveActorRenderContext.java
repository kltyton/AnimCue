package com.kltyton.interactiveanimation.client.render;

import com.kltyton.interactiveanimation.client.playback.ClientActor;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Tracks the currently rendering scene actor and cleanup callbacks across both legacy and modern render pipelines. */
public final class ActiveActorRenderContext {
    private static final Deque<Frame> STACK = new ArrayDeque<>();

    private ActiveActorRenderContext() {}

    public static ClientActor current() {
        Frame frame = STACK.peek();
        return frame != null ? frame.actor : null;
    }

    public static void push(ClientActor actor) {
        STACK.push(new Frame(actor));
    }

    public static void restoreAfterDraw(Runnable restorePose) {
        Frame frame = STACK.peek();
        if (frame != null && restorePose != null) {
            frame.restores.add(restorePose);
        }
    }

    public static void pop() {
        Frame frame = STACK.poll();
        if (frame == null) return;
        for (int i = frame.restores.size() - 1; i >= 0; i--) {
            frame.restores.get(i).run();
        }
    }

    private static final class Frame {
        final ClientActor actor;
        final List<Runnable> restores = new ArrayList<>();

        Frame(ClientActor actor) {
            this.actor = actor;
        }
    }
}
