package me.alfie.immersiveenchanting.compat.jei;

import me.alfie.immersiveenchanting.ImmersiveEnchanting;
import me.alfie.immersiveenchanting.datapack.enchantment_cost.CostRegistry;
import me.alfie.immersiveenchanting.datapack.enchantment_cost.codec.Cost;
import me.alfie.immersiveenchanting.datapack.enchantment_cost.codec.CostHolder;
import me.alfie.immersiveenchanting.item.ModItems;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.drawable.IDrawableStatic;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Fork: JEI category showing that a Tome of Knowledge can be transmuted (rerolled) at the enchanting table.
 * The output is a blank tome with a "random enchantment" tooltip, so JEI never suggests what the result will be.
 */
public class TransmuteJeiCategory implements IRecipeCategory<TransmuteJeiRecipe> {

    public static final RecipeType<TransmuteJeiRecipe> TYPE =
            RecipeType.create(ImmersiveEnchanting.MODID, "transmute", TransmuteJeiRecipe.class);

    private static final int WIDTH = 120;
    private static final int HEIGHT = 44;

    private final IDrawable icon;
    private final IDrawableStatic arrow;

    public TransmuteJeiCategory(IGuiHelper guiHelper) {
        // Category tab icon: a Tome of Knowledge
        this.icon = guiHelper.createDrawableItemStack(new ItemStack(ModItems.ANCIENT_BOOK.get()));
        this.arrow = guiHelper.getRecipeArrow();
    }

    @Override
    public RecipeType<TransmuteJeiRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("immersiveenchanting.jei.transmute.title");
    }

    @Override
    public int getWidth() {
        return WIDTH;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, TransmuteJeiRecipe recipe, IFocusGroup focuses) {
        // Input: any Tome of Knowledge (cycles through every enchantment)
        builder.addSlot(RecipeIngredientRole.INPUT, 14, 9)
                .setStandardSlotBackground()
                .addItemStacks(recipe.tomes())
                .addTooltipCallback((view, tooltip) -> tooltip.add(
                        Component.translatable("immersiveenchanting.jei.transmute.input_desc")
                                .withStyle(ChatFormatting.GRAY)));

        // Item cost from transmute.json, when it asks for one (the default only costs levels)
        Cost cost = firstCost();
        if (cost != null && !cost.itemCost().getItems().contains(Items.AIR)) {
            builder.addSlot(RecipeIngredientRole.INPUT, 34, 9)
                    .setStandardSlotBackground()
                    .addItemStacks(cost.itemCost().getItemStacks());
        }

        // Output: a blank tome, so it reads as "some random tome", never a specific one
        builder.addSlot(RecipeIngredientRole.OUTPUT, 90, 9)
                .setOutputSlotBackground()
                .addItemStack(new ItemStack(ModItems.ANCIENT_BOOK.get()))
                .addTooltipCallback((view, tooltip) -> {
                    tooltip.add(Component.translatable("immersiveenchanting.jei.transmute.random")
                            .withStyle(ChatFormatting.GOLD));
                    tooltip.add(Component.translatable("immersiveenchanting.jei.transmute.random_desc")
                            .withStyle(ChatFormatting.GRAY));
                });
    }

    @Override
    public void draw(TransmuteJeiRecipe recipe, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        arrow.draw(graphics, 57, 9);

        Font font = Minecraft.getInstance().font;
        // "?" on the output side, so it looks random at a glance
        graphics.drawString(font, "?", 114, 13, 0xFFAA00, true);

        // XP cost line, read live from the synced transmute.json so datapack changes show up
        Cost cost = firstCost();
        if (cost != null && cost.xpLevels() > 0) {
            Component text = Component.translatable("immersiveenchanting.jei.transmute.cost", cost.xpLevels());
            graphics.drawString(font, text, (WIDTH - font.width(text)) / 2, 33, 0x80FF20, true);
        }
    }

    /** First cost entry of transmute.json on the client, or null if it isn't synced yet. */
    private static @Nullable Cost firstCost() {
        try {
            CostRegistry registry = CostRegistry.client();
            if (registry == null || !registry.isRegistered(CostRegistry.TRANSMUTE)) return null;
            CostHolder holder = registry.get(CostRegistry.TRANSMUTE).levelCosts().getLevel(1);
            List<Cost> costs = holder.costs();
            return costs.isEmpty() ? null : costs.get(0);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
