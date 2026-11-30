package ru.egor.casinoblock.network;

import net.minecraft.network.PacketBuffer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.server.ServerWorld;
import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.fml.network.NetworkEvent;
import ru.egor.casinoblock.data.CasinoSavedData;
import ru.egor.casinoblock.event.CasinoEvents;
import ru.egor.casinoblock.game.GameType;

import java.util.function.Supplier;

public class ResolveCasinoMessage {
    public final BlockPos pos; public final ResourceLocation blockId; public final boolean won; public final GameType game;
    public ResolveCasinoMessage(BlockPos pos, ResourceLocation blockId, boolean won, GameType game) { this.pos=pos; this.blockId=blockId; this.won=won; this.game=game; }
    public static void encode(ResolveCasinoMessage m, PacketBuffer b) { b.writeBlockPos(m.pos); b.writeResourceLocation(m.blockId); b.writeBoolean(m.won); b.writeVarInt(m.game.ordinal()); }
    public static ResolveCasinoMessage decode(PacketBuffer b) { return new ResolveCasinoMessage(b.readBlockPos(), b.readResourceLocation(), b.readBoolean(), GameType.byId(b.readVarInt())); }
    public static void handle(ResolveCasinoMessage m, Supplier<NetworkEvent.Context> c) {
        c.get().enqueueWork(() -> {
            if (c.get().getSender() == null) return;
            ServerWorld world = c.get().getSender().getLevel();
            if (!world.hasChunkAt(m.pos)) return;
            ResourceLocation actual = world.getBlockState(m.pos).getBlock().getRegistryName();
            if (actual == null || !actual.equals(m.blockId)) return;
            if (!CasinoEvents.consumePending(c.get().getSender().getUUID(), m.blockId, m.game)) return;
            CasinoSavedData data = CasinoSavedData.get(world);
            if (data.isUnlocked(m.blockId) || data.isDestroyed(m.blockId)) return;
            if (m.won) {
                data.win(m.blockId, m.game);
                CasinoEvents.broadcastOutcome(c.get().getSender().getServer(), c.get().getSender().getUUID(), m.blockId, true);
                c.get().getSender().sendMessage(new net.minecraft.util.text.StringTextComponent("§6CASINOBLOCK: §aТы выиграл! Этот тип блока разблокирован."), c.get().getSender().getUUID());
            } else {
                Block block = ForgeRegistries.BLOCKS.getValue(m.blockId);
                Item blockItem = block == null ? net.minecraft.item.Items.AIR : block.asItem();
                ResourceLocation itemId = blockItem == net.minecraft.item.Items.AIR ? null : blockItem.getRegistryName();
                data.lose(m.blockId, itemId, m.game);
                CasinoEvents.broadcastOutcome(c.get().getSender().getServer(), c.get().getSender().getUUID(), m.blockId, false);
                // Remove the block that triggered this game immediately. The rest of
                // the already-loaded world is cleaned in small server-tick batches.
                world.setBlock(m.pos, net.minecraft.block.Blocks.AIR.defaultBlockState(), 2);
                CasinoEvents.purgeLoadedWorld(c.get().getSender().getServer(), m.blockId);
                c.get().getSender().sendMessage(new net.minecraft.util.text.StringTextComponent("§cCASINOBLOCK: Ты проиграл. Тип блока обречён."), c.get().getSender().getUUID());
            }
        });
        c.get().setPacketHandled(true);
    }
}
