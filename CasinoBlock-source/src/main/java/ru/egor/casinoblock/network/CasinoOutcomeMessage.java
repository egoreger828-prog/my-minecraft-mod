package ru.egor.casinoblock.network;

import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.network.NetworkEvent;
import ru.egor.casinoblock.client.CasinoScreen;

import java.util.function.Supplier;

/** Server-authoritative notification that another player has resolved this block type. */
public final class CasinoOutcomeMessage {
    public final ResourceLocation blockId;
    public final boolean won;

    public CasinoOutcomeMessage(ResourceLocation blockId, boolean won) {
        this.blockId = blockId;
        this.won = won;
    }

    public static void encode(CasinoOutcomeMessage message, PacketBuffer buffer) {
        buffer.writeResourceLocation(message.blockId);
        buffer.writeBoolean(message.won);
    }

    public static CasinoOutcomeMessage decode(PacketBuffer buffer) {
        return new CasinoOutcomeMessage(buffer.readResourceLocation(), buffer.readBoolean());
    }

    public static void handle(CasinoOutcomeMessage message, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            if (Minecraft.getInstance().screen instanceof CasinoScreen) {
                ((CasinoScreen) Minecraft.getInstance().screen).onOtherPlayerOutcome(message.blockId, message.won);
            }
        });
        context.get().setPacketHandled(true);
    }
}
