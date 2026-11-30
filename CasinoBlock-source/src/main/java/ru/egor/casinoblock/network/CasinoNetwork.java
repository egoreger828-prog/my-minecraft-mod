package ru.egor.casinoblock.network;

import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.network.NetworkRegistry;
import net.minecraftforge.fml.network.simple.SimpleChannel;
import ru.egor.casinoblock.CasinoBlock;

public final class CasinoNetwork {
    private static final String VERSION = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(CasinoBlock.MOD_ID, "main"), () -> VERSION, VERSION::equals, VERSION::equals);
    private static int id = 0;
    private CasinoNetwork() {}
    public static void register() {
        CHANNEL.registerMessage(id++, OpenCasinoMessage.class, OpenCasinoMessage::encode, OpenCasinoMessage::decode, OpenCasinoMessage::handle);
        CHANNEL.registerMessage(id++, ResolveCasinoMessage.class, ResolveCasinoMessage::encode, ResolveCasinoMessage::decode, ResolveCasinoMessage::handle);
        CHANNEL.registerMessage(id++, CasinoOutcomeMessage.class, CasinoOutcomeMessage::encode, CasinoOutcomeMessage::decode, CasinoOutcomeMessage::handle);
    }
}
