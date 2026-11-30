package com.kltyton.interactiveanimation.mixin.client;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Conditional high-priority client marker mixin gated by {@link com.kltyton.interactiveanimation.mixin.SceneMixinPlugin}
 * solely when Better Combat is installed. Because its priority (2000) is strictly higher than Better Combat's
 * {@code MinecraftClientInject} (default 1000), {@code SceneMixinPlugin.postApply} receives the post-merge
 * {@link Minecraft} {@code ClassNode} and completes {@code cancelUpswing()} by zeroing Better Combat's
 * {@code upswingTicks} and {@code lastSwingDuration} fields so cancelled upswings cannot still fire {@code performAttack()}.
 */
@Mixin(value = Minecraft.class, priority = 2000)
abstract class BetterCombatCancelMixin {}
