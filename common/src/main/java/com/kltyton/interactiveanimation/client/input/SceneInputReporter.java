package com.kltyton.interactiveanimation.client.input;

import com.kltyton.interactiveanimation.scene.network.SceneClientPacket;
import com.kltyton.interactiveanimation.scene.network.SceneClientTransport;
import java.util.UUID;

/**
 * Client-side dispatcher for reporting QTE inputs and prediction notices to the authoritative server.
 */
public final class SceneInputReporter {
    private static SceneClientTransport transport;
    private static int clientTickCounter;

    private SceneInputReporter() {}

    public static void install(SceneClientTransport clientTransport) {
        if (transport != null) throw new IllegalStateException("Client scene transport already present");
        transport = clientTransport;
    }

    public static boolean available() {
        return transport != null && transport.available();
    }

    public static void tick() {
        clientTickCounter++;
    }

    public static boolean reportInput(UUID sessionId, String inputKey, SceneClientPacket.InputAction action) {
        if (sessionId == null || inputKey == null || inputKey.isBlank() || !available()) return false;
        transport.sendToServer(SceneClientPacket.input(sessionId, inputKey, action, clientTickCounter));
        return true;
    }

    public static boolean reportPrediction(UUID predictionId, com.kltyton.interactiveanimation.api.SceneId scene, long gameTime) {
        if (predictionId == null || scene == null || !available()) return false;
        transport.sendToServer(SceneClientPacket.predictionNotice(predictionId, scene, gameTime));
        return true;
    }
}
