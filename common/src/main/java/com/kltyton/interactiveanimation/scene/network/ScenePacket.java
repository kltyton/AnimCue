package com.kltyton.interactiveanimation.scene.network;

import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.SceneRecovery;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.asset.SceneReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public record ScenePacket(UUID session, Start start, Branch branch, Frame frame, Stop stop) {
    public static final int PROTOCOL_VERSION = 2;

    public ScenePacket(UUID session, Start start, Frame frame) {
        this(session, start, null, frame, frame == null ? Stop.IMMEDIATE : null);
    }

    public static ScenePacket stop(UUID session, Stop stop) {
        return new ScenePacket(session, null, null, null, stop == null ? Stop.IMMEDIATE : stop);
    }

    public static ScenePacket branch(UUID session, Branch branch, Frame frame) {
        return new ScenePacket(session, null, branch, frame, null);
    }

    public record Start(SceneId scene, int subjectId, boolean nativePrimary, PlaybackOptions.CameraMode camera,
                        boolean moveLock, boolean attackLock, boolean interactionLock, List<Role> roles,
                        SceneBlend.Config blend, double latencyCompensationScale, int clientStaleTimeoutTicks) {
        public Start {
            roles = List.copyOf(roles);
            blend = blend == null ? SceneBlend.Config.NONE : blend;
        }

        public Start(SceneId scene, int subjectId, boolean nativePrimary, PlaybackOptions.CameraMode camera,
                     boolean moveLock, boolean attackLock, boolean interactionLock, List<Role> roles) {
            this(scene, subjectId, nativePrimary, camera, moveLock, attackLock, interactionLock, roles,
                    SceneBlend.Config.NONE, 1.0, SceneRecovery.Policy.DEFAULT.clientStaleTimeoutTicks());
        }
    }

    public record Branch(SceneId scene, double crossfadeSeconds, SceneBlend.Curve curve,
                         boolean nativePrimary, List<Role> roles, SceneBlend.Config blend) {
        public Branch {
            roles = List.copyOf(roles);
            curve = curve == null ? SceneBlend.Curve.SMOOTHSTEP : curve;
            blend = blend == null ? SceneBlend.Config.NONE : blend;
        }
    }

    public record Stop(boolean allowBlendOut, double blendOutSeconds, SceneBlend.Curve curve) {
        public static final Stop IMMEDIATE = new Stop(false, 0.0, SceneBlend.Curve.SMOOTHSTEP);

        public Stop {
            curve = curve == null ? SceneBlend.Curve.SMOOTHSTEP : curve;
        }
    }

    public record Frame(double seconds, boolean approaching, List<BoneTrack.Pose> poses,
                        int sequence, long serverGameTime, short oneWayLatencyMs,
                        float playbackRate, long detachedMask) {
        public Frame {
            poses = List.copyOf(poses);
            if (!Float.isFinite(playbackRate) || playbackRate <= 0.0F) playbackRate = 1.0F;
        }

        public Frame(double seconds, boolean approaching, List<BoneTrack.Pose> poses) {
            this(seconds, approaching, poses, 0, 0L, (short) 0, 1.0F, 0L);
        }

        public boolean isDetached(int roleIndex) {
            return roleIndex >= 0 && roleIndex < 64 && ((detachedMask >>> roleIndex) & 1L) != 0L;
        }
    }

    public record Role(int entityId, ItemStack item, BlockState block, boolean driven, Map<String, String> bones) {
        public Role {
            bones = Map.copyOf(bones);
        }
    }

    public static ScenePacket read(FriendlyByteBuf input) {
        int version = input.readUnsignedByte();
        if (version != PROTOCOL_VERSION) {
            throw new IllegalArgumentException("Unsupported AnimCue scene packet protocol v" + version
                    + " (expected v" + PROTOCOL_VERSION + ")");
        }
        UUID session = input.readUUID();
        int type = input.readUnsignedByte();
        if (type == 0) {
            boolean allowBlendOut = input.readBoolean();
            double blendOutSec = allowBlendOut ? input.readDouble() : 0.0;
            SceneBlend.Curve curve = allowBlendOut ? input.readEnum(SceneBlend.Curve.class) : SceneBlend.Curve.SMOOTHSTEP;
            return new ScenePacket(session, null, null, null, new Stop(allowBlendOut, blendOutSec, curve));
        }
        if (type != 1 && type != 2 && type != 3) {
            throw new IllegalArgumentException("Invalid scene packet type " + type);
        }
        Start start = null;
        Branch branch = null;
        if (type == 2) {
            var id = new SceneId(input.readUtf(512), input.readUtf(512));
            int subjectId = input.readVarInt();
            boolean nativePrimary = input.readBoolean();
            var camera = input.readEnum(PlaybackOptions.CameraMode.class);
            boolean movement = input.readBoolean();
            boolean attack = input.readBoolean();
            boolean interaction = input.readBoolean();
            List<Role> roles = readRoles(input);
            SceneBlend.Config blend = readBlend(input);
            double latencyScale = input.readDouble();
            int staleTimeout = input.readVarInt();
            start = new Start(id, subjectId, nativePrimary, camera, movement, attack, interaction, roles,
                    blend, latencyScale, Math.max(5, staleTimeout));
        } else if (type == 3) {
            var id = new SceneId(input.readUtf(512), input.readUtf(512));
            double crossfade = input.readDouble();
            var curve = input.readEnum(SceneBlend.Curve.class);
            boolean nativePrimary = input.readBoolean();
            List<Role> roles = readRoles(input);
            SceneBlend.Config blend = readBlend(input);
            branch = new Branch(id, crossfade, curve, nativePrimary, roles, blend);
        }
        double seconds = input.readDouble();
        boolean approaching = input.readBoolean();
        int sequence = input.readVarInt();
        long serverGameTime = input.readVarLong();
        short oneWayMs = input.readShort();
        float playbackRate = input.readFloat();
        long detachedMask = input.readLong();
        int count = count(input, SceneReader.MAX_PARTICIPANTS);
        var poses = new ArrayList<BoneTrack.Pose>(count);
        for (int i = 0; i < count; i++) {
            poses.add(new BoneTrack.Pose(readVector(input), readVector(input), readVector(input)));
        }
        var frame = new Frame(seconds, approaching, poses, sequence, serverGameTime, oneWayMs, playbackRate, detachedMask);
        return new ScenePacket(session, start, branch, frame, null);
    }

    public void write(FriendlyByteBuf output) {
        output.writeByte(PROTOCOL_VERSION);
        output.writeUUID(session);
        int type = frame == null ? 0 : (start != null ? 2 : (branch != null ? 3 : 1));
        output.writeByte(type);
        if (type == 0) {
            Stop effective = stop == null ? Stop.IMMEDIATE : stop;
            output.writeBoolean(effective.allowBlendOut());
            if (effective.allowBlendOut()) {
                output.writeDouble(effective.blendOutSeconds());
                output.writeEnum(effective.curve());
            }
            return;
        }
        if (type == 2) {
            output.writeUtf(start.scene.file(), 512);
            output.writeUtf(start.scene.animation(), 512);
            output.writeVarInt(start.subjectId);
            output.writeBoolean(start.nativePrimary);
            output.writeEnum(start.camera);
            output.writeBoolean(start.moveLock);
            output.writeBoolean(start.attackLock);
            output.writeBoolean(start.interactionLock);
            writeRoles(output, start.roles);
            writeBlend(output, start.blend);
            output.writeDouble(start.latencyCompensationScale);
            output.writeVarInt(start.clientStaleTimeoutTicks);
        } else if (type == 3) {
            output.writeUtf(branch.scene.file(), 512);
            output.writeUtf(branch.scene.animation(), 512);
            output.writeDouble(branch.crossfadeSeconds);
            output.writeEnum(branch.curve);
            output.writeBoolean(branch.nativePrimary);
            writeRoles(output, branch.roles);
            writeBlend(output, branch.blend);
        }
        output.writeDouble(frame.seconds);
        output.writeBoolean(frame.approaching);
        output.writeVarInt(frame.sequence);
        output.writeVarLong(frame.serverGameTime);
        output.writeShort(frame.oneWayLatencyMs);
        output.writeFloat(frame.playbackRate);
        output.writeLong(frame.detachedMask);
        output.writeVarInt(frame.poses.size());
        for (BoneTrack.Pose pose : frame.poses) {
            writeVector(output, pose.position());
            writeVector(output, pose.rotation());
            writeVector(output, pose.scale());
        }
    }

    private static List<Role> readRoles(FriendlyByteBuf input) {
        int count = count(input, SceneReader.MAX_PARTICIPANTS);
        var roles = new ArrayList<Role>(count);
        for (int i = 0; i < count; i++) {
            int entity = input.readVarInt();
            ItemStack item = input.readBoolean() ? WireItems.read(input) : null;
            BlockState block = input.readBoolean() ? Block.stateById(input.readVarInt()) : null;
            boolean driven = input.readBoolean();
            var mapping = new LinkedHashMap<String, String>();
            int size = count(input, 256);
            for (int j = 0; j < size; j++) mapping.put(input.readUtf(256), input.readUtf(256));
            roles.add(new Role(entity, item, block, driven, mapping));
        }
        return roles;
    }

    private static void writeRoles(FriendlyByteBuf output, List<Role> roles) {
        output.writeVarInt(roles.size());
        for (Role role : roles) {
            output.writeVarInt(role.entityId);
            output.writeBoolean(role.item != null);
            if (role.item != null) WireItems.write(output, role.item);
            output.writeBoolean(role.block != null);
            if (role.block != null) output.writeVarInt(Block.getId(role.block));
            output.writeBoolean(role.driven);
            output.writeVarInt(role.bones.size());
            role.bones.forEach((from, to) -> {
                output.writeUtf(from, 256);
                output.writeUtf(to, 256);
            });
        }
    }

    private static SceneBlend.Config readBlend(FriendlyByteBuf input) {
        if (!input.readBoolean()) return SceneBlend.Config.NONE;
        SceneBlend.Phase in = readPhase(input);
        SceneBlend.Phase out = readPhase(input);
        SceneBlend.OutMode mode = input.readEnum(SceneBlend.OutMode.class);
        return new SceneBlend.Config(in, out, mode);
    }

    private static void writeBlend(FriendlyByteBuf output, SceneBlend.Config blend) {
        boolean active = blend != null && blend.active();
        output.writeBoolean(active);
        if (!active) return;
        writePhase(output, blend.in());
        writePhase(output, blend.out());
        output.writeEnum(blend.outMode());
    }

    private static SceneBlend.Phase readPhase(FriendlyByteBuf input) {
        double sec = input.readDouble();
        SceneBlend.Curve curve = input.readEnum(SceneBlend.Curve.class);
        boolean root = input.readBoolean();
        boolean bones = input.readBoolean();
        boolean camera = input.readBoolean();
        return new SceneBlend.Phase(sec, curve, root, bones, camera);
    }

    private static void writePhase(FriendlyByteBuf output, SceneBlend.Phase phase) {
        output.writeDouble(phase.seconds());
        output.writeEnum(phase.curve());
        output.writeBoolean(phase.root());
        output.writeBoolean(phase.bones());
        output.writeBoolean(phase.camera());
    }

    private static Vec3 readVector(FriendlyByteBuf input) {
        return new Vec3(input.readDouble(), input.readDouble(), input.readDouble());
    }

    private static void writeVector(FriendlyByteBuf output, Vec3 vector) {
        output.writeDouble(vector.x);
        output.writeDouble(vector.y);
        output.writeDouble(vector.z);
    }

    private static int count(FriendlyByteBuf input, int limit) {
        int count = input.readVarInt();
        if (count < 0 || count > limit) throw new IllegalArgumentException("Invalid scene list length " + count);
        return count;
    }
}
