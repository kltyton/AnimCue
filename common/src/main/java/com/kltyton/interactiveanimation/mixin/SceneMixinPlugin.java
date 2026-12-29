package com.kltyton.interactiveanimation.mixin;

import com.kltyton.interactiveanimation.BuildInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

public final class SceneMixinPlugin implements IMixinConfigPlugin {
    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> ownTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return List.of(); }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}

    @Override
    public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {
        if (mixin != null && mixin.endsWith("BetterCombatCancelMixin") && node != null) {
            patchBetterCombatCancel(node);
        }
    }

    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        if (mixin.endsWith("BetterCombatCancelMixin")) {
            try {
                return MixinService.getService().getBytecodeProvider()
                        .getClassNode("net.bettercombat.api.MinecraftClient_BetterCombat") != null;
            } catch (ClassNotFoundException | java.io.IOException unavailable) {
                return false;
            }
        }
        if (mixin.endsWith("PalMoreClientAnimationsAccessor")) {
            try {
                ClassNode type = MixinService.getService().getBytecodeProvider().getClassNode(target);
                return type != null && type.fields != null && type.fields.stream()
                        .anyMatch(field -> "CONTROLLERS".equals(field.name) && "Ljava/util/Map;".equals(field.desc));
            } catch (ClassNotFoundException | java.io.IOException unavailable) {
                return false;
            }
        }
        boolean nativeAddon = mixin.endsWith("KbrAddonActorMixin");
        boolean sbmModel = mixin.endsWith("SbmV1LegacyModelMixin")
                || mixin.endsWith("SbmV1CommonModelMixin")
                || mixin.endsWith("SbmV2BakedModelMixin")
                || mixin.endsWith("SbmV2TreeModelMixin");
        if (!nativeAddon && !sbmModel && !mixin.endsWith("GeckoActorMixin")) return true;
        try {
            ClassNode type = MixinService.getService().getBytecodeProvider().getClassNode(target);
            if (type == null) return false;
            if (nativeAddon) {
                // GeckoLib 5.4 uses software.bernie.geckolib on 1.21.11. 5.5 moved to com.geckolib.
                String base = BuildInfo.GECKO_RENDERER_PACKAGE;
                return type.methods.stream().anyMatch(method -> method.name.equals("applyAddonPose")
                        && method.desc.equals("(L" + base + "RenderPassInfo;L" + base + "BoneSnapshots;"
                        + "Lcom/kltyton/bedrockruntime/client/addon/animation/BedrockAnimationPose;)V"));
            }
            if (sbmModel) {
                return type.methods.stream().anyMatch(method -> method.name.equals("renderToBuffer"));
            }
            return true;
        } catch (ClassNotFoundException | java.io.IOException unavailable) {
            return false;
        }
    }

    /**
     * Completes Better Combat's {@code cancelUpswing()} by zeroing its {@code upswingTicks} (and optional
     * {@code lastSwingDuration}) fields before return. Reads the exact runtime field owners/names directly
     * from the merged {@code getUpswingTicks()I} and {@code getSwingProgress()F} accessors so the patch
     * stays mapping- and prefix-agnostic.
     */
    public static boolean patchBetterCombatCancel(ClassNode node) {
        MethodNode cancelUpswing = findMethod(node, "cancelUpswing", "()V");
        MethodNode getUpswingTicks = findMethod(node, "getUpswingTicks", "()I");
        if (cancelUpswing == null || getUpswingTicks == null) return false;

        FieldInsnNode upswingField = findFirstGetField(getUpswingTicks, "I");
        if (upswingField == null) return false;

        MethodNode getSwingProgress = findMethod(node, "getSwingProgress", "()F");
        FieldInsnNode swingDurationField = getSwingProgress != null ? findFirstGetField(getSwingProgress, "F") : null;

        List<AbstractInsnNode> returns = new ArrayList<>();
        for (AbstractInsnNode insn = cancelUpswing.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn.getOpcode() == Opcodes.RETURN) {
                returns.add(insn);
            }
        }
        if (returns.isEmpty()) return false;

        for (AbstractInsnNode ret : returns) {
            InsnList clear = new InsnList();
            clear.add(new VarInsnNode(Opcodes.ALOAD, 0));
            clear.add(new InsnNode(Opcodes.ICONST_0));
            clear.add(new FieldInsnNode(Opcodes.PUTFIELD, upswingField.owner, upswingField.name, "I"));
            if (swingDurationField != null) {
                clear.add(new VarInsnNode(Opcodes.ALOAD, 0));
                clear.add(new InsnNode(Opcodes.FCONST_0));
                clear.add(new FieldInsnNode(Opcodes.PUTFIELD, swingDurationField.owner, swingDurationField.name, "F"));
            }
            cancelUpswing.instructions.insertBefore(ret, clear);
        }
        cancelUpswing.maxStack = Math.max(cancelUpswing.maxStack, 2);
        return true;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        if (node == null || node.methods == null) return null;
        for (MethodNode m : node.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) return m;
        }
        return null;
    }

    private static FieldInsnNode findFirstGetField(MethodNode method, String desc) {
        if (method == null || method.instructions == null) return null;
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn.getOpcode() == Opcodes.GETFIELD && insn instanceof FieldInsnNode field && desc.equals(field.desc)) {
                return field;
            }
        }
        return null;
    }
}
