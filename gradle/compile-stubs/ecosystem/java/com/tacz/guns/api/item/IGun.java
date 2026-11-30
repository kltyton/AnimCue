package com.tacz.guns.api.item;

import net.minecraft.world.item.ItemStack;

public interface IGun {
    static IGun getIGunOrNull(ItemStack stack) { return null; }
}
