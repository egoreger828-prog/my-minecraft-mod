package ru.egor.casinoblock.event;

import net.minecraft.block.Blocks;
import net.minecraft.entity.item.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.block.BlockState;
import net.minecraft.world.server.ServerWorld;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.network.PacketDistributor;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;
import ru.egor.casinoblock.CasinoBlock;
import ru.egor.casinoblock.data.CasinoSavedData;
import ru.egor.casinoblock.game.GameType;
import ru.egor.casinoblock.network.CasinoNetwork;
import ru.egor.casinoblock.network.OpenCasinoMessage;
import ru.egor.casinoblock.network.CasinoOutcomeMessage;
import net.minecraft.entity.player.ServerPlayerEntity;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Mod.EventBusSubscriber(modid = CasinoBlock.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CasinoEvents {
    private static final Map<ServerWorld, Set<Long>> LOADED = new ConcurrentHashMap<>();
    private static final Map<ServerWorld, java.util.Queue<PurgeTask>> PENDING_CHUNKS = new ConcurrentHashMap<>();
    // Keep one active chunk until it is fully scanned; this prevents round-robin stripes.
    private static final Map<ServerWorld, PurgeTask> ACTIVE_PURGE = new ConcurrentHashMap<>();
    private static final Map<ServerWorld, Set<Long>> QUEUED = new ConcurrentHashMap<>();
    private static final Map<ServerWorld, Set<net.minecraft.block.Block>> DESTROYED_BLOCK_CACHE = new ConcurrentHashMap<>();
    private static final Map<ServerWorld, Set<Item>> DESTROYED_ITEM_CACHE = new ConcurrentHashMap<>();
    private static final Random RANDOM = new Random();
    // Work is adapted to current server TPS and player count. The laptop client
    // receives fewer section updates per tick when more than one player is online.
    private static final int MAX_SCAN_POSITIONS_PER_TICK = 16384;

    private static final class PurgeTask {
        final long packedChunk;
        int sectionIndex;
        int blockCursor;
        boolean sectionChanged;
        PurgeTask(long packedChunk) { this.packedChunk = packedChunk; }
    }
    private static final Map<java.util.UUID, PendingGame> PENDING = new ConcurrentHashMap<>();
    private static final class PendingGame {
        final BlockPos pos; final ResourceLocation blockId; final GameType game;
        PendingGame(BlockPos pos, ResourceLocation blockId, GameType game) { this.pos = new BlockPos(pos); this.blockId = blockId; this.game = game; }
    }
    private CasinoEvents() {}

    public static boolean consumePending(java.util.UUID playerId, ResourceLocation blockId, GameType game) {
        PendingGame pending = PENDING.get(playerId);
        if (pending == null || !pending.blockId.equals(blockId) || pending.game != game) return false;
        PENDING.remove(playerId);
        return true;
    }

    @SubscribeEvent
    public static void onLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getWorld().isClientSide || !(event.getWorld() instanceof ServerWorld)) return;
        ServerWorld world = (ServerWorld) event.getWorld();
        PlayerEntity player = event.getPlayer();
        BlockPos pos = event.getPos();
        ResourceLocation id = world.getBlockState(pos).getBlock().getRegistryName();
        if (id == null) return;
        CasinoSavedData data = CasinoSavedData.get(world);
        if (data.isUnlocked(id)) return;
        event.setCanceled(true);
        if (PENDING.containsKey(player.getUUID())) return;
        if (data.isDestroyed(id)) {
            world.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            player.sendMessage(new StringTextComponent("§cЭтот тип блока уже проигран и удаляется."), player.getUUID());
            return;
        }
        GameType game = GameType.random(RANDOM);
        PENDING.put(player.getUUID(), new PendingGame(pos, id, game));
        CasinoNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> (net.minecraft.entity.player.ServerPlayerEntity) player), new OpenCasinoMessage(pos, id, game, data));
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getPlayer().level instanceof ServerWorld)) return;
        PendingGame pending = PENDING.remove(event.getPlayer().getUUID());
        if (pending == null) return;
        ServerWorld world = (ServerWorld) event.getPlayer().level;
        CasinoSavedData data = CasinoSavedData.get(world);
        if (!data.isUnlocked(pending.blockId) && !data.isDestroyed(pending.blockId)) {
            data.lose(pending.blockId, itemIdForBlock(pending.blockId), pending.game);
            world.setBlock(pending.pos, Blocks.AIR.defaultBlockState(), 2);
            broadcastOutcome(world.getServer(), event.getPlayer().getUUID(), pending.blockId, false);
            purgeLoadedWorld(world.getServer(), pending.blockId);
        }
    }

    /** Cancel other open attempts for this block type and tell every other client
     * that the shared world result has already been decided. */
    public static void broadcastOutcome(net.minecraft.server.MinecraftServer server, UUID actor,
                                        ResourceLocation blockId, boolean won) {
        for (Map.Entry<UUID, PendingGame> entry : PENDING.entrySet()) {
            if (entry.getValue().blockId.equals(blockId)) PENDING.remove(entry.getKey(), entry.getValue());
        }
        for (ServerWorld level : server.getAllLevels()) {
            for (ServerPlayerEntity player : level.players()) {
                if (!player.getUUID().equals(actor)) {
                    CasinoNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                            new CasinoOutcomeMessage(blockId, won));
                }
            }
        }
    }

    private static ResourceLocation itemIdForBlock(ResourceLocation blockId) {
        net.minecraft.block.Block block = ForgeRegistries.BLOCKS.getValue(blockId);
        if (block == null || block.asItem() == net.minecraft.item.Items.AIR) return null;
        return block.asItem().getRegistryName();
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getWorld() instanceof ServerWorld)) return;
        ServerWorld world = (ServerWorld) event.getWorld();
        ChunkPos pos = event.getChunk().getPos();
        LOADED.computeIfAbsent(world, w -> ConcurrentHashMap.newKeySet()).add(pos.toLong());
        CasinoSavedData data = CasinoSavedData.get(world);
        if (!data.getDestroyed().isEmpty()) {
            destroyedBlockSet(world, data);
            queueChunk(world, pos);
        }
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (!(event.getWorld() instanceof ServerWorld)) return;
        ServerWorld world = (ServerWorld) event.getWorld();
        Set<Long> set = LOADED.get(world);
        if (set != null) set.remove(event.getChunk().getPos().toLong());
    }

    public static void purgeLoadedWorld(net.minecraft.server.MinecraftServer server, ResourceLocation blockId) {
        net.minecraft.block.Block newlyDestroyed = ForgeRegistries.BLOCKS.getValue(blockId);
        for (ServerWorld world : server.getAllLevels()) {
            if (newlyDestroyed != null) DESTROYED_BLOCK_CACHE.computeIfAbsent(world, w -> ConcurrentHashMap.newKeySet()).add(newlyDestroyed);
            ResourceLocation itemId = itemIdForBlock(blockId);
            Item newlyDestroyedItem = itemId == null ? null : ForgeRegistries.ITEMS.getValue(itemId);
            if (newlyDestroyedItem != null) DESTROYED_ITEM_CACHE.computeIfAbsent(world, w -> ConcurrentHashMap.newKeySet()).add(newlyDestroyedItem);
            purgePlayerInventories(world);
            Set<Long> loaded = LOADED.get(world);
            if (loaded == null || loaded.isEmpty()) continue;
            // A new lost block type must be checked in chunks that were already
            // scanned. Keep the existing queues instead of rebuilding and sorting
            // the entire loaded-chunk list on every loss (a large O(n log n) spike
            // becomes especially visible while flying and loading many chunks).
            // Restart only the currently active chunk's cursor; queued chunks will
            // naturally see the updated destroyed-block cache when processed.
            PurgeTask active = ACTIVE_PURGE.get(world);
            if (active != null) {
                active.sectionIndex = 0;
                active.blockCursor = 0;
                active.sectionChanged = false;
            }
            for (Long packed : loaded) {
                queueChunk(world, new ChunkPos(packed));
            }
        }
    }

    private static Set<net.minecraft.block.Block> destroyedBlockSet(ServerWorld world, CasinoSavedData data) {
        return DESTROYED_BLOCK_CACHE.computeIfAbsent(world, w -> {
            Set<net.minecraft.block.Block> blocks = ConcurrentHashMap.newKeySet();
            for (String id : data.getDestroyed()) {
                net.minecraft.block.Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id));
                if (block != null) blocks.add(block);
            }
            return blocks;
        });
    }

    @SubscribeEvent
    public static void onWorldUnload(WorldEvent.Unload event) {
        if (!(event.getWorld() instanceof ServerWorld)) return;
        ServerWorld world = (ServerWorld) event.getWorld();
        LOADED.remove(world); PENDING_CHUNKS.remove(world); ACTIVE_PURGE.remove(world); QUEUED.remove(world); DESTROYED_BLOCK_CACHE.remove(world); DESTROYED_ITEM_CACHE.remove(world);
    }

    private static void queueChunk(ServerWorld world, ChunkPos pos) {
        Set<Long> queued = QUEUED.computeIfAbsent(world, w -> ConcurrentHashMap.newKeySet());
        long packed = pos.toLong();
        if (queued.add(packed)) PENDING_CHUNKS.computeIfAbsent(world, w -> new java.util.concurrent.ConcurrentLinkedQueue<>()).add(new PurgeTask(packed));
    }

    @SubscribeEvent
    public static void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.world.isClientSide || !(event.world instanceof ServerWorld)) return;
        ServerWorld world = (ServerWorld) event.world;
        java.util.Queue<PurgeTask> queue = PENDING_CHUNKS.get(world);
        if (queue == null || queue.isEmpty() && !ACTIVE_PURGE.containsKey(world)) return;

        Set<Long> queued = QUEUED.get(world);
        CasinoSavedData data = CasinoSavedData.get(world);
        if (data.getDestroyed().isEmpty()) return;

        float averageTickMs = world.getServer().getAverageTickTime();
        int onlinePlayers = world.getServer().getPlayerCount();
        long budgetNanos;
        int maxRemoved;
        if (averageTickMs >= 45.0F) { budgetNanos = 1_000_000L; maxRemoved = 128; }
        else if (averageTickMs >= 35.0F) { budgetNanos = 1_500_000L; maxRemoved = 192; }
        else if (averageTickMs >= 25.0F) { budgetNanos = 2_000_000L; maxRemoved = onlinePlayers > 1 ? 256 : 384; }
        else { budgetNanos = onlinePlayers > 1 ? 2_500_000L : 3_000_000L; maxRemoved = onlinePlayers > 1 ? 384 : 512; }
        long deadline = System.nanoTime() + budgetNanos;
        int processed = 0;
        int removed = 0;
        int changedSections = 0;
        int maxChangedSections = onlinePlayers > 1 ? 2 : 4;
        Set<net.minecraft.block.Block> destroyedBlocks = destroyedBlockSet(world, data);

        // Do not rotate between chunks every tick. Finish the current chunk first,
        // preserving a visible, continuous cleanup front instead of scattered strips.
        PurgeTask task = ACTIVE_PURGE.get(world);
        if (task == null) {
            task = queue.poll();
            if (task == null) return;
            ACTIVE_PURGE.put(world, task);
        }

        ChunkPos pos = new ChunkPos(task.packedChunk);
        Set<Long> loadedNow = LOADED.get(world);
        if (loadedNow == null || !loadedNow.contains(task.packedChunk)) {
            ACTIVE_PURGE.remove(world);
            if (queued != null) queued.remove(task.packedChunk);
            return;
        }
        net.minecraft.world.chunk.IChunk chunk = world.getChunkSource().getChunk(pos.x, pos.z, ChunkStatus.FULL, false);
        if (chunk == null) {
            ACTIVE_PURGE.remove(world);
            if (queued != null) queued.remove(task.packedChunk);
            return;
        }

        ChunkSection[] sections = chunk.getSections();
        BlockPos.Mutable blockPos = new BlockPos.Mutable();
        java.util.function.Predicate<BlockState> containsDestroyedBlock = state -> destroyedBlocks.contains(state.getBlock());
        while (task.sectionIndex < sections.length
                && processed < MAX_SCAN_POSITIONS_PER_TICK
                && removed < maxRemoved
                && changedSections < maxChangedSections) {
            if ((processed & 15) == 0 && System.nanoTime() >= deadline) break;

            ChunkSection section = sections[task.sectionIndex];
            // Palette-level check: if none of the lost block types exists in this
            // 16x16x16 section, skip all 4096 coordinates in one cheap operation.
            if (section == null || (task.blockCursor == 0 && !section.maybeHas(containsDestroyedBlock))) {
                if (task.sectionChanged) {
                    changedSections++;
                    task.sectionChanged = false;
                }
                task.sectionIndex++;
                task.blockCursor = 0;
                continue;
            }

            int index = task.blockCursor++;
            int localX = index & 15;
            int localZ = (index >>> 4) & 15;
            int localY = (index >>> 8) & 15;
            BlockState state = section.getBlockState(localX, localY, localZ);
            if (destroyedBlocks.contains(state.getBlock())) {
                blockPos.set(pos.getMinBlockX() + localX, section.bottomBlockY() + localY, pos.getMinBlockZ() + localZ);
                if (world.setBlock(blockPos, Blocks.AIR.defaultBlockState(), 2)) {
                    removed++;
                    task.sectionChanged = true;
                }
            }
            processed++;
            if (task.blockCursor >= 4096) {
                if (task.sectionChanged) {
                    changedSections++;
                    task.sectionChanged = false;
                }
                task.sectionIndex++;
                task.blockCursor = 0;
            }
        }

        if (task.sectionIndex >= sections.length) {
            ACTIVE_PURGE.remove(world);
            if (queued != null) queued.remove(task.packedChunk);
            purgeTileEntityInventories(world, pos, data);
            purgeDroppedItemsInChunk(world, pos, data);
        }
    }

    private static Set<Item> destroyedItemSet(ServerWorld world, CasinoSavedData data) {
        return DESTROYED_ITEM_CACHE.computeIfAbsent(world, w -> {
            Set<Item> items = ConcurrentHashMap.newKeySet();
            for (String idString : data.getDestroyedItems()) {
                Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(idString));
                if (item != null) items.add(item);
            }
            return items;
        });
    }

    private static void purgeTileEntityInventories(ServerWorld world, ChunkPos pos, CasinoSavedData data) {
        net.minecraft.world.chunk.IChunk chunk = world.getChunkSource().getChunk(pos.x, pos.z, ChunkStatus.FULL, false);
        if (chunk == null || data.getDestroyedItems().isEmpty()) return;
        Set<Item> destroyedItems = destroyedItemSet(world, data);
        if (destroyedItems.isEmpty()) return;
        for (BlockPos tilePos : chunk.getBlockEntitiesPos()) {
            TileEntity tile = world.getBlockEntity(tilePos);
            if (tile == null) continue;
            tile.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY).ifPresent(handler -> clearHandler(handler, destroyedItems));
        }
    }

    private static void purgeDroppedItemsInChunk(ServerWorld world, ChunkPos pos, CasinoSavedData data) {
        if (data.getDestroyedItems().isEmpty()) return;
        Set<Item> destroyedItems = destroyedItemSet(world, data);
        if (destroyedItems.isEmpty()) return;
        net.minecraft.util.math.AxisAlignedBB area = new net.minecraft.util.math.AxisAlignedBB(
                pos.getMinBlockX(), 0, pos.getMinBlockZ(), pos.getMinBlockX() + 16, world.getMaxBuildHeight(), pos.getMinBlockZ() + 16);
        for (ItemEntity entity : world.getEntitiesOfClass(ItemEntity.class, area,
                item -> destroyedItems.contains(item.getItem().getItem()))) {
            entity.remove();
        }
    }

    private static void purgePlayerInventories(ServerWorld world) {
        CasinoSavedData data = CasinoSavedData.get(world);
        if (data.getDestroyedItems().isEmpty()) return;
        Set<Item> destroyedItems = destroyedItemSet(world, data);
        if (destroyedItems.isEmpty()) return;
        for (PlayerEntity player : world.players()) {
            for (int i = 0; i < player.inventory.getContainerSize(); i++) {
                ItemStack stack = player.inventory.getItem(i);
                if (!stack.isEmpty() && destroyedItems.contains(stack.getItem())) {
                    player.inventory.setItem(i, ItemStack.EMPTY);
                }
            }
        }
    }

    private static void clearHandler(IItemHandler handler, Set<Item> destroyedItems) {
        // Each inventory slot is inspected once, regardless of how many block
        // types have been lost. This avoids the former nested O(slots * itemTypes) scan.
        for (int i = 0; i < handler.getSlots(); i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (!stack.isEmpty() && destroyedItems.contains(stack.getItem())) {
                handler.extractItem(i, stack.getCount(), false);
            }
        }
    }

}
