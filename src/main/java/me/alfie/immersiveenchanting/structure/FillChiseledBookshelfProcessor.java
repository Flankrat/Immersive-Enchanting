package me.alfie.immersiveenchanting.structure;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import me.alfie.immersiveenchanting.datapack.enchantment_cost.CostRegistry;
import me.alfie.immersiveenchanting.item.ModItems;
import me.alfie.immersiveenchanting.util.EnchantmentUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Structure processor that fills chiseled bookshelves with loot-defined items.
 *
 * <p>Without {@code tomesPerPiece}, each slot of every chiseled bookshelf is rolled independently using the weighted
 * loot table. With {@code tomesPerPiece}, each placed piece gets that many Tomes of Knowledge on average, spread over
 * its chiseled bookshelves (their other slots still roll the rest of the table). With {@code convertBookshelves}
 * as well, plain bookshelves with an open side can become chiseled bookshelves (facing the open side) to hold them,
 * for structures that only have plain bookshelves.</p>
 */
public class FillChiseledBookshelfProcessor extends StructureProcessor {

    public static final Codec<FillChiseledBookshelfProcessor> CODEC =
            RecordCodecBuilder.create(instance -> instance.group(
                    ChiseledBookshelfLootEntry.CODEC.listOf().fieldOf("items").forGetter(e -> e.simpleLootTable),
                    Codec.FLOAT.optionalFieldOf("tomesPerPiece").forGetter(e -> e.tomesPerPiece),
                    Codec.BOOL.optionalFieldOf("convertBookshelves", false).forGetter(e -> e.convertBookshelves)
            ).apply(instance, FillChiseledBookshelfProcessor::new));

    private static final int SLOTS = 6;

    private final List<ChiseledBookshelfLootEntry> simpleLootTable;
    private final Optional<Float> tomesPerPiece;
    private final boolean convertBookshelves;

    public FillChiseledBookshelfProcessor(List<ChiseledBookshelfLootEntry> simpleLootTable, Optional<Float> tomesPerPiece,
                                          boolean convertBookshelves) {
        this.simpleLootTable = simpleLootTable;
        this.tomesPerPiece = tomesPerPiece;
        this.convertBookshelves = convertBookshelves;
    }

    protected static Codec<FillChiseledBookshelfProcessor> codec() {
        return CODEC;
    }
    @Override protected @NotNull StructureProcessorType<?> getType() {return ModStructureProcessors.FILL_CHISELED_BOOKSHELF.get();}

    /**
     * Post-processes structure generation by filling chiseled bookshelves with loot.
     *
     * <p>Each bookshelf block has its 6 slots independently rolled using the loot table, unless
     * {@code tomesPerPiece} is set (see {@link #placeTomes}). Existing structure data is preserved and extended with
     * generated items.</p>
     *
     * @param level world access during structure generation
     * @param position origin position of the structure
     * @param referencePos reference offset position
     * @param originalBlockInfoList original unmodified structure blocks
     * @param processedBlockInfoList blocks after initial structure processing
     * @param settings structure placement settings
     * @return modified block list with filled bookshelves
     */
    @Override
    public @NotNull List<StructureTemplate.StructureBlockInfo> finalizeProcessing(@NotNull ServerLevelAccessor level,
                                                                                  @NotNull BlockPos position,
                                                                                  @NotNull BlockPos referencePos,
                                                                                  @NotNull List<StructureTemplate.StructureBlockInfo> originalBlockInfoList,
                                                                                  @NotNull List<StructureTemplate.StructureBlockInfo> processedBlockInfoList,
                                                                                  @NotNull StructurePlaceSettings settings) {
        if (tomesPerPiece.isPresent()) {
            List<StructureTemplate.StructureBlockInfo> withTomes = placeTomes(level, position, processedBlockInfoList, settings);
            return super.finalizeProcessing(level, position, referencePos, originalBlockInfoList, withTomes, settings);
        }
        List<StructureTemplate.StructureBlockInfo> processedBlocks = new ArrayList<>();
        for(StructureTemplate.StructureBlockInfo block : processedBlockInfoList) {

            if(block.state().is(Blocks.CHISELED_BOOKSHELF)) {
                for (int slot = 0; slot < SLOTS; slot++) {
                    ItemStack stack = rollLootForSlot(level.getRandom(), simpleLootTable);
                    block = setBookshelfItem(slot, stack, block, level.registryAccess());
                }
            }

            processedBlocks.add(block);
        }

        return super.finalizeProcessing(level, position, referencePos, originalBlockInfoList, processedBlocks, settings);
    }

    /**
     * The {@code tomesPerPiece} mode. A piece is placed one chunk at a time, and this runs for every chunk, so the
     * random source is seeded from the world seed and the piece's position: every call makes the same choices, and
     * each shelf ends up with the same contents whichever chunk places it.
     *
     * <ol>
     *     <li>Shelves that can hold tomes: every chiseled bookshelf, plus (with {@code convertBookshelves}) every plain
     *     bookshelf with an open side ({@link #openSide}), turned to face it.</li>
     *     <li>The number of tomes: a binomial roll whose average is {@code tomesPerPiece}.</li>
     *     <li>Each tome goes to a random shelf with a free slot (slots a chiseled bookshelf already fills are kept).
     *     Plain bookshelves only become chiseled when they get at least one tome; the rest stay plain.</li>
     *     <li>Slots without a tome roll the table's other items (books etc.), as in the normal mode.</li>
     * </ol>
     */
    private List<StructureTemplate.StructureBlockInfo> placeTomes(ServerLevelAccessor level, BlockPos position,
                                                                  List<StructureTemplate.StructureBlockInfo> blocks,
                                                                  StructurePlaceSettings settings) {
        RandomSource random = RandomSource.create(level.getLevel().getSeed() ^ Mth.getSeed(position));
        Map<BlockPos, BlockState> states = new HashMap<>();
        for (StructureTemplate.StructureBlockInfo b : blocks) states.put(b.pos(), b.state());
        // the piece's own bounds: a spot inside them with no block was air that an earlier processor dropped
        // (legacy jigsaw pieces such as vanilla village houses ignore air)
        BoundingBox bounds = BoundingBox.encapsulatingPositions(states.keySet()).orElse(null);

        // 1. shelves that can hold tomes, with the side a converted shelf faces
        List<Integer> shelves = new ArrayList<>();
        Map<Integer, Direction> facing = new HashMap<>();
        for (int i = 0; i < blocks.size(); i++) {
            BlockState state = blocks.get(i).state();
            if (state.is(Blocks.CHISELED_BOOKSHELF)) {
                shelves.add(i);
            } else if (convertBookshelves && state.is(Blocks.BOOKSHELF)) {
                Direction open = openSide(blocks.get(i).pos(), states, bounds, random);
                if (open != null) {
                    shelves.add(i);
                    facing.put(i, open);
                }
            }
        }
        if (shelves.isEmpty()) return blocks;

        // 2. how many tomes: n coin flips with chance p, so the average is n * p = tomesPerPiece
        float average = tomesPerPiece.get();
        int flips = Math.max(1, Math.round(average * 2));
        float chance = Math.min(1f, average / flips);
        int tomes = 0;
        for (int i = 0; i < flips; i++) if (random.nextFloat() < chance) tomes++;
        int room = 0;
        for (int index : shelves) room += freeSlots(blocks.get(index).state());
        tomes = Math.min(tomes, room);

        // 3. spread them over the shelves, at most 6 per shelf
        Map<Integer, Integer> tomesOn = new HashMap<>();
        for (int placed = 0; placed < tomes; ) {
            int shelf = shelves.get(random.nextInt(shelves.size()));
            int count = tomesOn.getOrDefault(shelf, 0);
            if (count < freeSlots(blocks.get(shelf).state())) {
                tomesOn.put(shelf, count + 1);
                placed++;
            }
        }

        // 4. build the shelves: tomes in random slots, the other slots roll the rest of the table
        List<ChiseledBookshelfLootEntry> otherItems = new ArrayList<>(simpleLootTable);
        otherItems.removeIf(entry -> entry.item() == ModItems.ANCIENT_BOOK.get());
        List<StructureTemplate.StructureBlockInfo> result = new ArrayList<>(blocks);
        for (int index : shelves) {
            int count = tomesOn.getOrDefault(index, 0);
            if (count == 0 && facing.containsKey(index)) continue;   // a plain bookshelf that got no tome stays plain
            StructureTemplate.StructureBlockInfo block = result.get(index);
            if (facing.containsKey(index)) {
                BlockState shelf = Blocks.CHISELED_BOOKSHELF.defaultBlockState()
                        .setValue(BlockStateProperties.HORIZONTAL_FACING, toTemplateFacing(facing.get(index), settings));
                block = new StructureTemplate.StructureBlockInfo(block.pos(), shelf, null);
            }
            // free slots only: a chiseled bookshelf can already hold books (from the template or another processor)
            List<Integer> slots = new ArrayList<>();
            for (int slot = 0; slot < SLOTS; slot++) {
                if (!block.state().getValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(slot))) slots.add(slot);
            }
            count = Math.min(count, slots.size());
            for (int t = 0; t < count; t++) {
                int slot = slots.remove(random.nextInt(slots.size()));
                block = setBookshelfItem(slot, newTome(random), block, level.registryAccess());
            }
            for (int slot : slots) {
                block = setBookshelfItem(slot, otherItems.isEmpty() ? ItemStack.EMPTY : rollLootForSlot(random, otherItems),
                        block, level.registryAccess());
            }
            result.set(index, block);
        }
        return result;
    }

    /** Empty slots of a (chiseled) bookshelf; a plain bookshelf has all 6 once converted. */
    private static int freeSlots(BlockState state) {
        if (!state.is(Blocks.CHISELED_BOOKSHELF)) return SLOTS;
        int free = 0;
        for (int slot = 0; slot < SLOTS; slot++) {
            if (!state.getValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(slot))) free++;
        }
        return free;
    }

    /**
     * A random horizontal side of the shelf that's open, or null. Open = a see-through block of the piece (air,
     * glass, a torch...), or a spot inside the piece's bounds with no block (air dropped by an earlier processor).
     * See-through blocks win over empty spots. Spots outside the piece don't count: they may be the ground.
     */
    private static Direction openSide(BlockPos pos, Map<BlockPos, BlockState> states, BoundingBox bounds, RandomSource random) {
        List<Direction> seeThrough = new ArrayList<>();
        List<Direction> empty = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos next = pos.relative(side);
            BlockState state = states.get(next);
            if (state != null) {
                if (!state.canOcclude()) seeThrough.add(side);
            } else if (bounds != null && bounds.isInside(next)) {
                empty.add(side);
            }
        }
        List<Direction> open = seeThrough.isEmpty() ? empty : seeThrough;
        return open.isEmpty() ? null : open.get(random.nextInt(open.size()));
    }

    /**
     * Positions here are already in the world, but block states are still as the template saved them: placement
     * mirrors and then rotates every state afterwards. So a side picked in world terms is turned back (rotation undone,
     * then the mirror, which undoes itself) for the shelf to end up facing it.
     */
    private static Direction toTemplateFacing(Direction world, StructurePlaceSettings settings) {
        Rotation undo = switch (settings.getRotation()) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> settings.getRotation();   // none and 180 undo themselves
        };
        return settings.getMirror().mirror(undo.rotate(world));
    }

    /** A Tome of Knowledge with a random enabled enchantment. */
    private static ItemStack newTome(RandomSource random) {
        ItemStack tome = new ItemStack(ModItems.ANCIENT_BOOK.get());
        EnchantmentUtil.setStoredEnchantment(tome, CostRegistry.server().getRandomEnchantment(random));
        return tome;
    }

    /**
     * Inserts an item into a specific slot of a chiseled bookshelf structure block.
     *
     * <p>Updates both the block entity NBT data and the visual slot occupancy state.</p>
     *
     * @param slot bookshelf slot index (0–5)
     * @param stack item to insert (empty = clears slot)
     * @param block structure block being modified
     * @param registryAccess registry access for encoding item data
     * @return updated structure block info
     */
    private StructureTemplate.StructureBlockInfo setBookshelfItem(int slot, ItemStack stack,
                                  StructureTemplate.StructureBlockInfo block, RegistryAccess registryAccess) {
        CompoundTag blockTag = block.nbt() != null ? block.nbt().copy() : new CompoundTag();

        final String itemTag = "Items";
        final String slotTag = "Slot";

        ListTag blockItemsTag = blockTag.contains(itemTag, ListTag.TAG_LIST) ?
                blockTag.getList(itemTag, ListTag.TAG_COMPOUND) : new ListTag();

        if(!stack.isEmpty()) {
            CompoundTag stackTag = stackToTag(stack);
            stackTag.putByte(slotTag, (byte) slot);

            blockItemsTag.add(stackTag);
            blockTag.put(itemTag, blockItemsTag);
        }

        BlockState state = block.state();
        state = state.setValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(slot), !stack.isEmpty());


        return new StructureTemplate.StructureBlockInfo(block.pos(), state, blockTag);
    }

    /**
     * Serializes an ItemStack into a raw NBT tag using registry-aware encoding.
     *
     * @param stack item stack to serialize
     * @return NBT compound representing the item stack
     */
    private CompoundTag stackToTag(ItemStack stack) {
        return stack.save(new CompoundTag());
    }

    /**
     * Rolls a random item for a bookshelf slot based on a loot table.
     *
     * <p>Each entry is selected randomly, then tested against its per-slot chance.
     * Ancient books may receive a randomly assigned enchantment.</p>
     *
     * @param random random source for loot generation
     * @param table the entries to pick from
     * @return generated item stack, or empty if roll fails
     */
    private ItemStack rollLootForSlot(RandomSource random, List<ChiseledBookshelfLootEntry> table) {
        ChiseledBookshelfLootEntry lootEntry = table.get(random.nextInt(table.size()));

        float chance = lootEntry.chancePerSlot();
        float roll = random.nextFloat();

        if(roll < chance) {
            ItemStack stack = new ItemStack(lootEntry.item(), 1);
            if(stack.is(ModItems.ANCIENT_BOOK.get())) EnchantmentUtil.setStoredEnchantment(stack,
                    CostRegistry.server().getRandomEnchantment(random));

            return stack;
        }
        return ItemStack.EMPTY;
    }
}
