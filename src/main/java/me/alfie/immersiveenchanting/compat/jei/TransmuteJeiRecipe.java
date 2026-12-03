package me.alfie.immersiveenchanting.compat.jei;

import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Fork: the single JEI "recipe" for transmuting (rerolling) a Tome of Knowledge.
 *
 * @param tomes one Tome of Knowledge per enchantment, cycled through in the input slot
 */
public record TransmuteJeiRecipe(List<ItemStack> tomes) {
}
