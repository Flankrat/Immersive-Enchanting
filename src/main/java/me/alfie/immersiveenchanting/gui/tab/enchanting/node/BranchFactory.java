package me.alfie.immersiveenchanting.gui.tab.enchanting.node;

import me.alfie.immersiveenchanting.config.ServerConfig;
import me.alfie.immersiveenchanting.alfinolib.datapacks.client.ClientDatapackManager;
import me.alfie.immersiveenchanting.alfinolib.util.ResourceId;
import me.alfie.immersiveenchanting.ImmersiveEnchanting;
import me.alfie.immersiveenchanting.api.node.*;
import me.alfie.immersiveenchanting.api.node.internal.EnchantmentNodeData;
import me.alfie.immersiveenchanting.api.node.internal.ModFilterNodeData;
import me.alfie.immersiveenchanting.api.node.internal.ReplicateNodeData;
import me.alfie.immersiveenchanting.api.node.internal.TransmuteNodeData;
import me.alfie.immersiveenchanting.datapack.enchantment_cost.CostRegistry;
import me.alfie.immersiveenchanting.datapack.mod_icons.ModIconsDatapack;
import me.alfie.immersiveenchanting.gui.EnchantingTableMenu;
import me.alfie.immersiveenchanting.gui.canvas.Canvas;
import me.alfie.immersiveenchanting.gui.tab.enchanting.EnchantingTab;
import me.alfie.immersiveenchanting.item.ModItems;
import me.alfie.immersiveenchanting.util.EnchantmentTextureHelper;
import me.alfie.immersiveenchanting.util.EnchantmentUtil;
import me.alfie.immersiveenchanting.util.TierUpgrades;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.common.MinecraftForge;

import java.util.*;

/**
 * Functions to create branches pre-filled with nodes.
 */
public class BranchFactory {

    public static List<NodeBranch> buildBranches(ItemStack stack, CostRegistry costRegistry, Canvas canvas) {
        BuildBranchesEvent event = new BuildBranchesEvent(stack, costRegistry, canvas);

        addDefaultBranches(event);

        MinecraftForge.EVENT_BUS.post(event);

        List<NodeBranch> branches = event.getBranches();
        List<Float> angles = generateBranchAngles(branches.size());

        for (int i = 0; i < branches.size(); i++) {
            branches.get(i).setAngle(angles.get(i));
        }

        return branches;
    }

    private static void addDefaultBranches(BuildBranchesEvent event) {
        if(event.getStack().is(ModItems.ANCIENT_BOOK.get())) {
            buildAncientBookBranches(event);
        } else {
            buildEnchantingBranches(event);
        }
    }

    private static void buildAncientBookBranches(BuildBranchesEvent event) {
        buildTransmuteBranch(event);
        buildReplicateBranch(event);
    }

    private static void buildEnchantingBranches(BuildBranchesEvent event) {
        List<Holder<Enchantment>> allEnchantments = EnchantmentUtil.getAllEnchantmentsInRegistry(event.getCanvas().screen().registryAccess());
        List<Holder<Enchantment>> applicableEnchantments = getApplicableEnchantments(event.getStack(), allEnchantments);

        if(event.getStack().is(ModItems.CREATIVE_BOOKSHELF_ITEM.get()) || event.getStack().is(Items.BOOK)) {
            applicableEnchantments = allEnchantments;
        }

        // fork: tier upgrades only show up once the item can take them (see filterTierUpgrades)
        applicableEnchantments = filterTierUpgrades(event, allEnchantments, applicableEnchantments);

        if(event.getCanvas().screen().enchantingTab().isDisplay(EnchantingTab.Display.ENCHANTMENTS)) {

            for (Holder<Enchantment> applicableEnchantment : applicableEnchantments) {
                String modid = applicableEnchantment.unwrapKey().orElseThrow().location().getNamespace();
                String filteredModid = event.getCanvas().screen().enchantingTab().getFilteredModid();
                if(filteredModid == null || filteredModid.equals(modid)) {
                    if(!event.costRegistry().isRegistered(applicableEnchantment)
                        || event.costRegistry().get(applicableEnchantment).enabled()) {

                        buildEnchantingBranch(event, applicableEnchantment);
                    }
                }
            }

        } else if(event.getCanvas().screen().enchantingTab().isDisplay(EnchantingTab.Display.MOD_FILTERS)) {
            buildModFilterBranches(event, applicableEnchantments);
        }

    }

    private static ResourceId createModFilterBranchId(String modid) {
        final String modFilterStem = "mod_filter/";
        return new ResourceId(ImmersiveEnchanting.MODID, modFilterStem + modid);
    }

    private static void buildModFilterBranches(BuildBranchesEvent event, List<Holder<Enchantment>> applicableEnchantments) {
        Set<String> modids = new HashSet<>();

        for(Holder<Enchantment> enchantmentHolder : applicableEnchantments) {
            String modid = enchantmentHolder.unwrapKey().orElseThrow().location().getNamespace();
            if(modids.contains(modid)) continue;
            modids.add(modid);


            Component title = Component.literal(ImmersiveEnchanting.getModName(modid));
            buildModFilterBranch(event, title, modid);
        }

        ItemIcon itemIcon = new ItemIcon(ClientDatapackManager.get(ModIconsDatapack.KEY)
                .getAsItemStack(ModFilterNodeData.ALL_MODS));

        NodeState state =
                Objects.equals(event.getCanvas().screen().enchantingTab().getFilteredModid(), null)
                        ? NodeState.OBTAINED
                        : NodeState.UNOBTAINED;

        event.addBranch(BranchBuilder.of(event.getCanvas(), createModFilterBranchId(ModFilterNodeData.ALL_MODS))
                .node(new NodeTemplate(
                        Component.translatable("immersiveenchanting.mod_filter.all"),
                        0,
                        state,
                        NodeTier.ELITE,
                        itemIcon,
                        ModFilterNodeData.create(ModFilterNodeData.ALL_MODS)
                )).build());
    }



    private static void buildModFilterBranch(BuildBranchesEvent event, Component modTitle, String modid) {
        ItemIcon itemIcon = new ItemIcon(ClientDatapackManager.get(ModIconsDatapack.KEY)
                .getAsItemStack(modid));

        NodeState state =
                Objects.equals(event.getCanvas().screen().enchantingTab().getFilteredModid(), modid)
                        ? NodeState.OBTAINED
                        : NodeState.UNOBTAINED;

        event.addBranch(BranchBuilder.of(event.getCanvas(), createModFilterBranchId(modid))
                .node(new NodeTemplate(
                        modTitle,
                        0,
                        state,
                        NodeTier.BASIC,
                        itemIcon,
                        ModFilterNodeData.create(modid)
                )).build());
    }

    private static void buildEnchantingBranch(BuildBranchesEvent event, Holder<Enchantment> enchantmentHolder) {
        List<NodeTemplate> nodeTemplates = new ArrayList<>();

        int maxLevel;
        if(event.costRegistry().isRegistered(enchantmentHolder)) {
            //Use the max level from the cost registry, which may be higher than the enchantment's inherent max level if the datapack adds extra levels.
            maxLevel = event.costRegistry().get(enchantmentHolder).levelCosts().maxLevel();
        } else {
            //Use the max level from the enchantment itself as a fallback if it's not in the cost registry. This allows enchantments added by datapacks to still show up.
            maxLevel = enchantmentHolder.value().getMaxLevel();
        }

        for (int enchantmentLevel = 0; enchantmentLevel < maxLevel; enchantmentLevel++) {
            int equippedLevel = EnchantmentUtil.getEnchantmentLevel(event.getStack(), enchantmentHolder);
            NodeState state = equippedLevel > enchantmentLevel ? NodeState.OBTAINED : NodeState.UNOBTAINED;
            NodeTier tier = enchantmentLevel+1 == maxLevel ? NodeTier.ELITE : NodeTier.BASIC;

            if(!isUnlocked(event, enchantmentHolder))
                state = NodeState.LOCKED;


            ResourceId enchantmentId = EnchantmentUtil.toId(enchantmentHolder);
            nodeTemplates.add(new NodeTemplate(
                    enchantmentHolder.get().getFullname(enchantmentLevel+1),
                    enchantmentLevel,
                    state,
                    tier,
                    new SpriteIcon(EnchantmentTextureHelper.getTexture(enchantmentId)),
                    EnchantmentNodeData.create(enchantmentId, enchantmentLevel+1)
            ));


            if(equippedLevel < enchantmentLevel+1) break;
        }

        event.addBranch(BranchBuilder.of(event.getCanvas(), EnchantmentUtil.toId(enchantmentHolder))
                .nodes(nodeTemplates)
                .build());
    }

    /**
     * Fork: whether the enchantment can be bought at this table. Every enchantment needs its Tome of Knowledge
     * nearby (tier upgrades too, unless they're in the no_tome tag) and enough bookshelf power for its tier. A tier
     * upgrade the item doesn't have yet also needs the previous tier at its max level. Must match
     * {@code CostHelper.canEnchant} on the server.
     */
    public static boolean isUnlocked(BuildBranchesEvent event, Holder<Enchantment> enchantmentHolder) {
        CostRegistry registry = event.costRegistry();
        RegistryAccess access = event.getCanvas().screen().registryAccess();
        var menu = event.getCanvas().screen().getMenu();

        if(isMissingTome(menu, registry, enchantmentHolder, access)) return false;
        if(TierUpgrades.missingPreviousTier(registry, event.getStack(), enchantmentHolder, access) != null) return false;
        return menu.getBookshelfPower() >= requiredBookshelfPower(registry, enchantmentHolder, access);
    }

    /** Fork: whether the enchantment needs a Tome of Knowledge that isn't on a shelf near the table (used by the tooltip too). */
    public static boolean isMissingTome(EnchantingTableMenu menu, CostRegistry registry,
                                        Holder<Enchantment> enchantmentHolder, RegistryAccess access) {
        return TierUpgrades.needsTome(registry, enchantmentHolder, access) && !menu.isEnchantmentAvailable(enchantmentHolder);
    }

    /** Fork: the bookshelf power this enchantment's tier needs (used by the tooltip too). */
    public static int requiredBookshelfPower(CostRegistry registry, Holder<Enchantment> enchantmentHolder, RegistryAccess access) {
        return TierUpgrades.requiredBookshelfPower(TierUpgrades.tierIndex(registry, enchantmentHolder, access));
    }

    /**
     * Fork: tier upgrades get their own branch only when the item already has them, or has the previous tier at any
     * level (and they'd fit with the other enchantments once the previous tier is replaced). Until the previous tier
     * is maxed the branch is locked and its tooltip says which level is needed. Otherwise they're hidden, including
     * on plain books, so Advanced and Supreme enchantments can't be bought from nothing.
     * The normal compatibility filter usually drops them (the previous tier conflicts with them), so they're
     * checked here against the full enchantment list instead.
     */
    private static List<Holder<Enchantment>> filterTierUpgrades(BuildBranchesEvent event,
                                                               List<Holder<Enchantment>> allEnchantments,
                                                               List<Holder<Enchantment>> applicableEnchantments) {
        CostRegistry registry = event.costRegistry();
        RegistryAccess access = event.getCanvas().screen().registryAccess();
        ItemStack stack = event.getStack();
        boolean isBook = stack.is(Items.BOOK) || stack.is(Items.ENCHANTED_BOOK);

        List<Holder<Enchantment>> result = new ArrayList<>();
        for(Holder<Enchantment> holder : applicableEnchantments) {
            if(!TierUpgrades.isTier(registry, holder)) result.add(holder);
        }

        for(Holder<Enchantment> holder : allEnchantments) {
            if(!TierUpgrades.isTier(registry, holder)) continue;
            if(registry.isRegistered(holder) && !registry.get(holder).enabled()) continue;
            if(!isBook && !holder.value().canEnchant(stack)) continue;

            boolean hasIt = EnchantmentUtil.getEnchantmentLevel(stack, holder) > 0;
            Holder<Enchantment> previous = TierUpgrades.previousTier(registry, holder, access);
            // shown (locked until maxed) as soon as the item has the previous tier, so players can see what's next
            boolean hasPrevious = previous != null
                    && EnchantmentUtil.getEnchantmentLevel(stack, previous) > 0
                    && TierUpgrades.compatibleAfterUpgrade(stack, holder.value(), previous.value());

            if(hasIt || hasPrevious) result.add(holder);
        }

        // keep the original order (registry order) so branches don't jump around
        result.sort(Comparator.comparingInt(allEnchantments::indexOf));
        return result;
    }

    private static void buildTransmuteBranch(BuildBranchesEvent event) {
        // fork: server config (synced to the client) can hide the transmute branch
        if(!ServerConfig.isTransmutationAllowed()) return;

        NodeState state = event.getCanvas().screen().getMenu().isEnchantmentAvailable(EnchantmentUtil.getStoredEnchantment(event.getStack(), event.getCanvas().screen().registryAccess())) ?
                NodeState.UNOBTAINED : NodeState.LOCKED;
        if(EnchantmentUtil.isReplicated(event.getStack())) state = NodeState.ALERT;

        NodeTemplate transmuteNode = new NodeTemplate(
                Component.translatable("immersiveenchanting.tooltip.title.transmute"),
                0,
                state,
                NodeTier.ADVANCED,
                new SpriteIcon(EnchantmentTextureHelper.getTexture(CostRegistry.TRANSMUTE)),
                TransmuteNodeData.create()
        );

        if(!event.costRegistry().isRegistered(CostRegistry.TRANSMUTE)
            || event.costRegistry().get(CostRegistry.TRANSMUTE).enabled())
            event.addBranch(BranchBuilder.of(event.getCanvas(), CostRegistry.TRANSMUTE)
                    .node(transmuteNode)
                    .build());

    }

    private static void buildReplicateBranch(BuildBranchesEvent event) {
        NodeTemplate replicateNode = new NodeTemplate(
                Component.translatable("immersiveenchanting.tooltip.title.replicate"),
                0,
                NodeState.UNOBTAINED,
                NodeTier.ADVANCED,
                new SpriteIcon(EnchantmentTextureHelper.getTexture(CostRegistry.REPLICATE)),
                ReplicateNodeData.create()
        );

        if(!event.costRegistry().isRegistered(CostRegistry.REPLICATE)
            || event.costRegistry().get(CostRegistry.REPLICATE).enabled())
            event.addBranch(BranchBuilder.of(event.getCanvas(), CostRegistry.REPLICATE)
                    .node(replicateNode)
                    .build());
    }

    /**
     * Returns all enchantments from {@code allEnchantments} that are compatible with {@code stack}
     * (i.e. supported by the item and not conflicting with its other enchantments), sorted alphabetically.
     * @param stack The item stack for which to find applicable enchantments.
     * @param allEnchantments A list of enchantments to filter, typically all enchantments in the cost registry or all enchantments in the game.
     * @return A list of enchantments from {@code allEnchantments} that are compatible with {@code stack}, sorted alphabetically.
     */
    private static List<Holder<Enchantment>> getApplicableEnchantments(
            ItemStack stack,
            List<Holder<Enchantment>> allEnchantments) {

        List<Holder<Enchantment>> applicableEnchantments = new ArrayList<>();

        for (Holder<Enchantment> enchantmentHolder : allEnchantments) {
            Enchantment enchantment = enchantmentHolder.get();

            Set<Enchantment> itemEnchantments = new HashSet<>(EnchantmentUtil.getEnchantments(stack).keySet());
            itemEnchantments.remove(enchantment);

            if (!stack.is(Items.ENCHANTED_BOOK)) {
                if (!EnchantmentHelper.isEnchantmentCompatible(itemEnchantments, enchantment)) continue;
                if (enchantment.canEnchant(stack)) applicableEnchantments.add(enchantmentHolder);
            } else {
                applicableEnchantments.add(enchantmentHolder);
            }
        }

        return applicableEnchantments;
    }

    /**
     * Generates evenly-spaced angles (in radians) for {@code totalBranches} branches,
     * spread uniformly around a full circle.
     */
    private static ArrayList<Float> generateBranchAngles(int totalBranches) {
        // No more than 16 branches
        ArrayList<Float> angles = new ArrayList<>();
        for (int i = 0; i < totalBranches; i++) {
            float angle = (float) (i * 2 * Math.PI / totalBranches); // evenly spaced
            angles.add(angle);
        }
        return angles;
    }
}
