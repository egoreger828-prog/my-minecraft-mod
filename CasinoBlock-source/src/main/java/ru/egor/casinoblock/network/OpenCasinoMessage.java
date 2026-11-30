package ru.egor.casinoblock.network;

import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.network.NetworkEvent;
import ru.egor.casinoblock.client.CasinoScreen;
import ru.egor.casinoblock.game.GameType;
import ru.egor.casinoblock.data.CasinoSavedData;

import java.util.function.Supplier;

public class OpenCasinoMessage {
    public final BlockPos pos; public final ResourceLocation blockId; public final GameType game;
    public final int games, wins, losses; public final int[] gameWins, gameLosses;
    public OpenCasinoMessage(BlockPos pos, ResourceLocation blockId, GameType game, CasinoSavedData data) {
        this.pos=pos; this.blockId=blockId; this.game=game; this.games=data.getGames(); this.wins=data.getWins(); this.losses=data.getLosses();
        this.gameWins=new int[GameType.values().length]; this.gameLosses=new int[GameType.values().length];
        for (GameType type : GameType.values()) { gameWins[type.ordinal()] = data.getGameWins(type); gameLosses[type.ordinal()] = data.getGameLosses(type); }
    }
    private OpenCasinoMessage(BlockPos pos, ResourceLocation blockId, GameType game, int games, int wins, int losses, int[] gameWins, int[] gameLosses) {
        this.pos=pos; this.blockId=blockId; this.game=game; this.games=games; this.wins=wins; this.losses=losses; this.gameWins=gameWins; this.gameLosses=gameLosses;
    }
    public static void encode(OpenCasinoMessage m, PacketBuffer b) {
        b.writeBlockPos(m.pos); b.writeResourceLocation(m.blockId); b.writeVarInt(m.game.ordinal());
        b.writeVarInt(m.games); b.writeVarInt(m.wins); b.writeVarInt(m.losses);
        for (int i=0;i<m.gameWins.length;i++) { b.writeVarInt(m.gameWins[i]); b.writeVarInt(m.gameLosses[i]); }
    }
    public static OpenCasinoMessage decode(PacketBuffer b) {
        BlockPos pos=b.readBlockPos(); ResourceLocation id=b.readResourceLocation(); GameType game=GameType.byId(b.readVarInt());
        int games=b.readVarInt(), wins=b.readVarInt(), losses=b.readVarInt();
        int[] gw=new int[GameType.values().length], gl=new int[GameType.values().length];
        for (int i=0;i<gw.length;i++) { gw[i]=b.readVarInt(); gl[i]=b.readVarInt(); }
        return new OpenCasinoMessage(pos,id,game,games,wins,losses,gw,gl);
    }
    public static void handle(OpenCasinoMessage m, Supplier<NetworkEvent.Context> c) {
        c.get().enqueueWork(() -> Minecraft.getInstance().setScreen(new CasinoScreen(m.pos, m.blockId, m.game, m.games, m.wins, m.losses, m.gameWins, m.gameLosses)));
        c.get().setPacketHandled(true);
    }
}
