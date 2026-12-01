package com.kltyton.interactiveanimation.mixin;

import com.mojang.math.Transformation;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes {@link Display#setTransformation(Transformation)} without reflection across all supported
 * Minecraft versions (1.20.1 through 26.2) so AnimCue can drive {@code BlockDisplay},
 * {@code ItemDisplay}, and {@code TextDisplay} entities natively (A20).
 */
@Mixin(Display.class)
public interface DisplayEntityInvoker {
    @Invoker("setTransformation")
    void interactiveAnimation$setTransformation(Transformation transformation);
}
