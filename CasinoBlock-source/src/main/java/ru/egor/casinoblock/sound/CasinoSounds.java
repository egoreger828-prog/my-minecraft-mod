package ru.egor.casinoblock.sound;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.fml.RegistryObject;
import ru.egor.casinoblock.CasinoBlock;

public final class CasinoSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, CasinoBlock.MOD_ID);

    public static final RegistryObject<SoundEvent> OPEN = sound("casino_open");
    public static final RegistryObject<SoundEvent> BUTTON = sound("casino_button");
    public static final RegistryObject<SoundEvent> CARDS = sound("cards_shuffle");
    public static final RegistryObject<SoundEvent> ROULETTE = sound("roulette_spin");
    public static final RegistryObject<SoundEvent> REVOLVER = sound("revolver_spin");
    public static final RegistryObject<SoundEvent> DICE = sound("dice_roll");
    public static final RegistryObject<SoundEvent> COIN = sound("coin_flip");
    public static final RegistryObject<SoundEvent> SLOTS = sound("slot_spin");
    public static final RegistryObject<SoundEvent> WIN = sound("casino_win");
    public static final RegistryObject<SoundEvent> LOSE = sound("casino_lose");

    private CasinoSounds() {}

    private static RegistryObject<SoundEvent> sound(String name) {
        ResourceLocation id = new ResourceLocation(CasinoBlock.MOD_ID, name);
        return SOUNDS.register(name, () -> new SoundEvent(id));
    }

    public static void register() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        SOUNDS.register(bus);
    }
}
