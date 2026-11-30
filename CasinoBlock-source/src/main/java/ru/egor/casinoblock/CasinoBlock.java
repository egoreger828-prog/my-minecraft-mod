package ru.egor.casinoblock;

import net.minecraftforge.fml.common.Mod;
import ru.egor.casinoblock.network.CasinoNetwork;
import ru.egor.casinoblock.sound.CasinoSounds;

@Mod(CasinoBlock.MOD_ID)
public class CasinoBlock {
    public static final String MOD_ID = "casinoblock";

    public CasinoBlock() {
        CasinoNetwork.register();
        CasinoSounds.register();
    }
}
