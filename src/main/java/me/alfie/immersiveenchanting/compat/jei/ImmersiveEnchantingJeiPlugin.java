package me.alfie.immersiveenchanting.compat.jei;

import me.alfie.immersiveenchanting.ImmersiveEnchanting;
import me.alfie.immersiveenchanting.config.ServerConfig;
import me.alfie.immersiveenchanting.item.ModItems;
import me.alfie.immersiveenchanting.util.EnchantmentUtil;
import me.alfie.immersiveenchanting.util.TierUpgrades;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.ArrayList;
import java.util.List;

/**
 * Fork: JEI integration. Only loaded by JEI (through the {@link JeiPlugin} annotation), so JEI stays optional.
 */
@JeiPlugin
public class ImmersiveEnchantingJeiPlugin implements IModPlugin {

    private static final ResourceLocation UID = new ResourceLocation(ImmersiveEnchanting.MODID, "jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new TransmuteJeiCategory(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        // Hidden when the server turned transmuting off (allowTransmutation = false)
        if (!transmutationAllowed()) return;
        registration.addRecipes(TransmuteJeiCategory.TYPE, List.of(new TransmuteJeiRecipe(allTomes())));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        // Transmuting happens in the enchanting table
        registration.addRecipeCatalyst(new ItemStack(Items.ENCHANTING_TABLE), TransmuteJeiCategory.TYPE);
    }

    /** One Tome of Knowledge per enchantment that has one (skips the no_tome tag). */
    private static List<ItemStack> allTomes() {
        List<ItemStack> tomes = new ArrayList<>();
        for (Holder<Enchantment> holder : BuiltInRegistries.ENCHANTMENT.asHolderIdMap()) {
            if (holder.is(TierUpgrades.NO_TOME)) continue;
            ItemStack tome = new ItemStack(ModItems.ANCIENT_BOOK.get());
            EnchantmentUtil.setStoredEnchantment(tome, holder);
            tomes.add(tome);
        }
        if (tomes.isEmpty()) tomes.add(new ItemStack(ModItems.ANCIENT_BOOK.get()));
        return tomes;
    }

    /** The server config is synced on join; if it isn't loaded yet, assume the default (allowed). */
    private static boolean transmutationAllowed() {
        try {
            return ServerConfig.isTransmutationAllowed();
        } catch (IllegalStateException e) {
            return true;
        }
    }
}
