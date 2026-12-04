package com.kltyton.interactiveanimation.scene.network;

import com.kltyton.interactiveanimation.api.BoneMask;
import com.kltyton.interactiveanimation.api.PlaybackOptions;
import com.kltyton.interactiveanimation.api.SceneBlend;
import com.kltyton.interactiveanimation.api.SceneId;
import com.kltyton.interactiveanimation.api.SceneLayer;
import com.kltyton.interactiveanimation.api.SceneProp;
import com.kltyton.interactiveanimation.api.SceneRecovery;
import com.kltyton.interactiveanimation.scene.asset.BoneTrack;
import com.kltyton.interactiveanimation.scene.asset.SceneReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public record ScenePacket(UUID session, Start start, Branch branch, Frame frame, Stop stop,
                          UUID rejectedPredictionId, RoleMutation roleMutation, PropMutation propMutation) {
    public static final int PROTOCOL_VERSION = 3;

    public ScenePacket(UUID session, Start start, Branch branch, Frame frame, Stop stop) {
        this(session, start, branch, frame, stop, null, null, null);
    }

    public ScenePacket(UUID session, Start start, Frame frame) {
        this(session, start, null, frame, frame == null ? Stop.IMMEDIATE : null, null, null, null);
    }

    public static ScenePacket stop(UUID session, Stop stop) {
        return new ScenePacket(session, null, null, null, stop == null ? Stop.IMMEDIATE : stop, null, null, null);
    }

    public static ScenePacket branch(UUID session, Branch branch, Frame frame) {
        return new ScenePacket(session, null, branch, frame, null, null, null, null);
    }

    public static ScenePacket rejectPrediction(UUID predictionId) {
        return new ScenePacket(predictionId, null, null, null, null, predictionId, null, null);
    }

    public static ScenePacket mutateRole(UUID session, RoleMutation mutation) {
        return new ScenePacket(session, null, null, null, null, null, mutation, null);
    }

    public static ScenePacket mutateProp(UUID session, PropMutation mutation) {
        return new ScenePacket(session, null, null, null, null, null, null, mutation);
    }

    public record Start(SceneId scene, int subjectId, boolean nativePrimary, PlaybackOptions.CameraMode camera,
                        boolean moveLock, boolean attackLock, boolean interactionLock, List<Role> roles,
                        SceneBlend.Config blend, double latencyCompensationScale, int clientStaleTimeoutTicks,
                        UUID predictionId, SceneLayer.Config layer) {
        public Start {
            roles = List.copyOf(roles);
            blend = blend == null ? SceneBlend.Config.NONE : blend;
            layer = layer == null ? SceneLayer.Config.BASE : layer;
        }

        public Start(SceneId scene, int subjectId, boolean nativePrimary, PlaybackOptions.CameraMode camera,
                     boolean moveLock, boolean attackLock, boolean interactionLock, List<Role> roles,
                     SceneBlend.Config blend, double latencyCompensationScale, int clientStaleTimeoutTicks,
                     UUID predictionId) {
            this(scene, subjectId, nativePrimary, camera, moveLock, attackLock, interactionLock, roles,
                    blend, latencyCompensationScale, clientStaleTimeoutTicks, predictionId, SceneLayer.Config.BASE);
        }

        public Start(SceneId scene, int subjectId, boolean nativePrimary, PlaybackOptions.CameraMode camera,
                     boolean moveLock, boolean attackLock, boolean interactionLock, List<Role> roles,
                     SceneBlend.Config blend, double latencyCompensationScale, int clientStaleTimeoutTicks) {
            this(scene, subjectId, nativePrimary, camera, moveLock, attackLock, interactionLock, roles,
                    blend, latencyCompensationScale, clientStaleTimeoutTicks, null, SceneLayer.Config.BASE);
        }

        public Start(SceneId scene, int subjectId, boolean nativePrimary, PlaybackOptions.CameraMode camera,
                     boolean moveLock, boolean attackLock, boolean interactionLock, List<Role> roles) {
            this(scene, subjectId, nativePrimary, camera, moveLock, attackLock, interactionLock, roles,
                    SceneBlend.Config.NONE, 1.0, SceneRecovery.Policy.DEFAULT.clientStaleTimeoutTicks(),
                    null, SceneLayer.Config.BASE);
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

    public record RoleMutation(String roleName, Role replacement) {}

    public record PropMutation(SceneProp.OpType op, String propId, ItemStack item, BlockState block,
                               String attachRole, String attachSocket, Vec3 offsetPx, Vec3 rotationDeg,
                               Vec3 scale, double blendSeconds) {}

    public record Frame(double seconds, boolean approaching, List<BoneTrack.Pose> poses,
                        int sequence, long serverGameTime, short oneWayLatencyMs,
                        float playbackRate, long detachedMask, int epoch, long visualOnlyMask) {
        public Frame {
            poses = List.copyOf(poses);
            if (!Float.isFinite(playbackRate) || playbackRate < 0.0F) playbackRate = 1.0F;
            if (epoch < 0) epoch = 0;
        }

        public Frame(double seconds, boolean approaching, List<BoneTrack.Pose> poses,
                     int sequence, long serverGameTime, short oneWayLatencyMs,
                     float playbackRate, long detachedMask, int epoch) {
            this(seconds, approaching, poses, sequence, serverGameTime, oneWayLatencyMs,
                    playbackRate, detachedMask, epoch, 0L);
        }

        public Frame(double seconds, boolean approaching, List<BoneTrack.Pose> poses,
                     int sequence, long serverGameTime, short oneWayLatencyMs,
                     float playbackRate, long detachedMask) {
            this(seconds, approaching, poses, sequence, serverGameTime, oneWayLatencyMs,
                    playbackRate, detachedMask, 0, 0L);
        }

        public Frame(double seconds, boolean approaching, List<BoneTrack.Pose> poses) {
            this(seconds, approaching, poses, 0, 0L, (short) 0, 1.0F, 0L, 0, 0L);
        }

        public boolean isDetached(int roleIndex) {
            return roleIndex >= 0 && roleIndex < 64 && ((detachedMask >>> roleIndex) & 1L) != 0L;
        }

        public boolean isVisualOnly(int roleIndex) {
            return roleIndex >= 0 && roleIndex < 64 && ((visualOnlyMask >>> roleIndex) & 1L) != 0L;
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
            return stop(session, new Stop(allowBlendOut, blendOutSec, curve));
        }
        if (type == 4) {
            return rejectPrediction(input.readUUID());
        }
        if (type == 5) {
            String roleName = input.readUtf(256);
            Role replacement = readSingleRole(input);
            return mutateRole(session, new RoleMutation(roleName, replacement));
        }
        if (type == 6) {
            SceneProp.OpType op = input.readEnum(SceneProp.OpType.class);
            String propId = input.readUtf(256);
            ItemStack item = input.readBoolean() ? WireItems.read(input) : null;
            BlockState block = input.readBoolean() ? Block.stateById(input.readVarInt()) : null;
            String role = input.readUtf(256);
            String sock = input.readUtf(256);
            Vec3 off = readVector(input);
            Vec3 rot = readVector(input);
            Vec3 scale = readVector(input);
            double blendSec = input.readDouble();
            return mutateProp(session, new PropMutation(op, propId, item, block, role, sock, off, rot, scale, blendSec));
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
            UUID predId = input.readBoolean() ? input.readUUID() : null;
            SceneLayer.Config layer = readLayer(input);
            start = new Start(id, subjectId, nativePrimary, camera, movement, attack, interaction, roles,
                    blend, latencyScale, Math.max(5, staleTimeout), predId, layer);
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
        int epoch = input.isReadable() ? Math.max(0, input.readVarInt()) : 0;
        long visualOnlyMask = input.isReadable() ? input.readVarLong() : 0L;
        var frame = new Frame(seconds, approaching, poses, sequence, serverGameTime, oneWayMs,
                playbackRate, detachedMask, epoch, visualOnlyMask);
        return new ScenePacket(session, start, branch, frame, null);
    }

    public void write(FriendlyByteBuf output) {
        output.writeByte(PROTOCOL_VERSION);
        output.writeUUID(session);
        if (rejectedPredictionId != null) {
            output.writeByte(4);
            output.writeUUID(rejectedPredictionId);
            return;
        }
        if (roleMutation != null) {
            output.writeByte(5);
            output.writeUtf(roleMutation.roleName(), 256);
            writeSingleRole(output, roleMutation.replacement());
            return;
        }
        if (propMutation != null) {
            output.writeByte(6);
            output.writeEnum(propMutation.op());
            output.writeUtf(propMutation.propId(), 256);
            output.writeBoolean(propMutation.item() != null);
            if (propMutation.item() != null) WireItems.write(output, propMutation.item());
            output.writeBoolean(propMutation.block() != null);
            if (propMutation.block() != null) output.writeVarInt(Block.getId(propMutation.block()));
            output.writeUtf(propMutation.attachRole() == null ? "" : propMutation.attachRole(), 256);
            output.writeUtf(propMutation.attachSocket() == null ? "" : propMutation.attachSocket(), 256);
            writeVector(output, propMutation.offsetPx() == null ? Vec3.ZERO : propMutation.offsetPx());
            writeVector(output, propMutation.rotationDeg() == null ? Vec3.ZERO : propMutation.rotationDeg());
            writeVector(output, propMutation.scale() == null ? new Vec3(1, 1, 1) : propMutation.scale());
            output.writeDouble(propMutation.blendSeconds());
            return;
        }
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
            output.writeBoolean(start.predictionId != null);
            if (start.predictionId != null) output.writeUUID(start.predictionId);
            writeLayer(output, start.layer);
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
        output.writeVarInt(frame.epoch);
        output.writeVarLong(frame.visualOnlyMask);
    }

    private static List<Role> readRoles(FriendlyByteBuf input) {
        int count = count(input, SceneReader.MAX_PARTICIPANTS);
        var roles = new ArrayList<Role>(count);
        for (int i = 0; i < count; i++) {
            roles.add(readSingleRole(input));
        }
        return roles;
    }

    private static Role readSingleRole(FriendlyByteBuf input) {
        int entity = input.readVarInt();
        ItemStack item = input.readBoolean() ? WireItems.read(input) : null;
        BlockState block = input.readBoolean() ? Block.stateById(input.readVarInt()) : null;
        boolean driven = input.readBoolean();
        var mapping = new LinkedHashMap<String, String>();
        int size = count(input, 256);
        for (int j = 0; j < size; j++) mapping.put(input.readUtf(256), input.readUtf(256));
        return new Role(entity, item, block, driven, mapping);
    }

    private static void writeRoles(FriendlyByteBuf output, List<Role> roles) {
        output.writeVarInt(roles.size());
        for (Role role : roles) {
            writeSingleRole(output, role);
        }
    }

    private static void writeSingleRole(FriendlyByteBuf output, Role role) {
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

    private static SceneLayer.Config readLayer(FriendlyByteBuf input) {
        if (!input.readBoolean()) return SceneLayer.Config.BASE;
        int order = input.readVarInt();
        SceneLayer.BlendMode mode = input.readEnum(SceneLayer.BlendMode.class);
        float weight = input.readFloat();
        boolean additiveRoot = input.readBoolean();
        boolean allByDefault = input.readBoolean();
        boolean rootMotion = input.readBoolean();
        boolean cameraControl = input.readBoolean();
        int boneCount = count(input, 256);
        Set<String> bones = new LinkedHashSet<>(boneCount);
        for (int i = 0; i < boneCount; i++) bones.add(input.readUtf(256));
        BoneMask mask = allByDefault
                ? BoneMask.exclude(bones, rootMotion, cameraControl)
                : BoneMask.include(bones, rootMotion, cameraControl);
        return new SceneLayer.Config(order, mode, mask, weight, additiveRoot);
    }

    private static void writeLayer(FriendlyByteBuf output, SceneLayer.Config layer) {
        boolean custom = layer != null && !isDefaultBaseLayer(layer);
        output.writeBoolean(custom);
        if (!custom) return;
        output.writeVarInt(layer.layerOrder());
        output.writeEnum(layer.mode());
        output.writeFloat(layer.weight());
        output.writeBoolean(layer.additiveRoot());
        BoneMask mask = layer.mask();
        output.writeBoolean(mask.allBonesByDefault());
        output.writeBoolean(mask.controlsRootMotion());
        output.writeBoolean(mask.controlsCamera());
        Set<String> bones = mask.allBonesByDefault() ? mask.excludedBones() : mask.includedBones();
        output.writeVarInt(bones.size());
        for (String bone : bones) output.writeUtf(bone, 256);
    }

    private static boolean isDefaultBaseLayer(SceneLayer.Config layer) {
        BoneMask mask = layer.mask();
        return layer.layerOrder() == 0
                && layer.mode() == SceneLayer.BlendMode.OVERRIDE
                && Math.abs(layer.weight() - 1.0F) < 1.0e-5F
                && !layer.additiveRoot()
                && mask.allBonesByDefault()
                && mask.excludedBones().isEmpty()
                && mask.controlsRootMotion()
                && mask.controlsCamera();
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
