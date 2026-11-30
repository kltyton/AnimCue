package com.kltyton.interactiveanimation.scene.network;

import com.kltyton.interactiveanimation.api.SceneId;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Client-to-server control packet carrying QTE / input window events and optional client prediction notices.
 */
public record SceneClientPacket(Type type, UUID correlationId, String inputKey, InputAction action,
                                int clientTick, SceneId predictedScene, long clientGameTime) {
    public static final int PROTOCOL_VERSION = 3;

    public enum Type {
        INPUT_EVENT,
        PREDICTION_NOTICE
    }

    public enum InputAction {
        PRESS,
        HOLD,
        RELEASE,
        MASH
    }

    public SceneClientPacket {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(correlationId, "correlationId");
        inputKey = inputKey == null ? "" : inputKey;
        action = action == null ? InputAction.PRESS : action;
    }

    public static SceneClientPacket input(UUID sessionId, String inputKey, InputAction action, int clientTick) {
        if (inputKey == null || inputKey.isBlank()) throw new IllegalArgumentException("inputKey must not be blank");
        return new SceneClientPacket(Type.INPUT_EVENT, sessionId, inputKey, action, clientTick, null, 0L);
    }

    public static SceneClientPacket predictionNotice(UUID predictionId, SceneId scene, long clientGameTime) {
        Objects.requireNonNull(scene, "scene");
        return new SceneClientPacket(Type.PREDICTION_NOTICE, predictionId, "", InputAction.PRESS, 0, scene, clientGameTime);
    }

    public static SceneClientPacket read(FriendlyByteBuf input) {
        int version = input.readUnsignedByte();
        if (version != PROTOCOL_VERSION) {
            throw new IllegalArgumentException("Unsupported AnimCue client packet protocol v" + version
                    + " (expected v" + PROTOCOL_VERSION + ")");
        }
        Type type = input.readEnum(Type.class);
        UUID correlation = input.readUUID();
        return switch (type) {
            case INPUT_EVENT -> new SceneClientPacket(
                    type,
                    correlation,
                    input.readUtf(128),
                    input.readEnum(InputAction.class),
                    input.readVarInt(),
                    null,
                    0L);
            case PREDICTION_NOTICE -> new SceneClientPacket(
                    type,
                    correlation,
                    "",
                    InputAction.PRESS,
                    0,
                    new SceneId(input.readUtf(512), input.readUtf(512)),
                    input.readVarLong());
        };
    }

    public void write(FriendlyByteBuf output) {
        output.writeByte(PROTOCOL_VERSION);
        output.writeEnum(type);
        output.writeUUID(correlationId);
        switch (type) {
            case INPUT_EVENT -> {
                output.writeUtf(inputKey, 128);
                output.writeEnum(action);
                output.writeVarInt(clientTick);
            }
            case PREDICTION_NOTICE -> {
                output.writeUtf(predictedScene.file(), 512);
                output.writeUtf(predictedScene.animation(), 512);
                output.writeVarLong(clientGameTime);
            }
        }
    }
}
