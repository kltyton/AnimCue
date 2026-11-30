package com.kltyton.interactiveanimation.scene.network;

/** Client-to-server transport installed by each loader's client entrypoint. */
public interface SceneClientTransport {
    boolean available();
    void sendToServer(SceneClientPacket packet);
}
