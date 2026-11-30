package ru.egor.casinoblock.data;

import net.minecraft.nbt.CompoundNBT;
import net.minecraft.nbt.ListNBT;
import net.minecraft.nbt.StringNBT;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraft.world.server.ServerWorld;
import ru.egor.casinoblock.game.GameType;
import java.util.HashMap;
import java.util.Map;

import java.util.HashSet;
import java.util.Set;

public class CasinoSavedData extends WorldSavedData {
    private static final String NAME = "casinoblock_progress";
    private final Set<String> unlocked = new HashSet<>();
    private final Set<String> destroyed = new HashSet<>();
    private final Set<String> destroyedItems = new HashSet<>();
    private final Map<String, int[]> perGame = new HashMap<>();
    private int games, wins, losses;

    public CasinoSavedData() { super(NAME); }
    public static CasinoSavedData get(ServerWorld world) {
        return world.getServer().overworld().getDataStorage().computeIfAbsent(CasinoSavedData::new, NAME);
    }
    public boolean isUnlocked(ResourceLocation id) { return unlocked.contains(id.toString()); }
    public boolean isDestroyed(ResourceLocation id) { return destroyed.contains(id.toString()); }
    public void win(ResourceLocation id, GameType game) {
        unlocked.add(id.toString()); games++; wins++; recordGame(game, true); setDirty();
    }
    public void lose(ResourceLocation id, ResourceLocation itemId, GameType game) {
        destroyed.add(id.toString());
        if (itemId != null) destroyedItems.add(itemId.toString());
        games++; losses++; recordGame(game, false); setDirty();
    }
    private void recordGame(GameType game, boolean won) {
        int[] counts = perGame.computeIfAbsent(game.name(), k -> new int[2]);
        counts[won ? 0 : 1]++;
    }
    public int getGameWins(GameType game) { int[] c = perGame.get(game.name()); return c == null ? 0 : c[0]; }
    public int getGameLosses(GameType game) { int[] c = perGame.get(game.name()); return c == null ? 0 : c[1]; }
    public Set<String> getDestroyed() { return destroyed; }
    public Set<String> getDestroyedItems() { return destroyedItems; }
    public int getGames() { return games; }
    public int getWins() { return wins; }
    public int getLosses() { return losses; }

    @Override public void load(CompoundNBT nbt) {
        unlocked.clear(); destroyed.clear(); destroyedItems.clear();
        readSet(nbt.getList("Unlocked", 8), unlocked);
        readSet(nbt.getList("Destroyed", 8), destroyed);
        readSet(nbt.getList("DestroyedItems", 8), destroyedItems);
        games = nbt.getInt("Games"); wins = nbt.getInt("Wins"); losses = nbt.getInt("Losses");
        perGame.clear();
        CompoundNBT stats = nbt.getCompound("PerGame");
        for (GameType game : GameType.values()) {
            if (stats.contains(game.name(), 10)) {
                CompoundNBT entry = stats.getCompound(game.name());
                perGame.put(game.name(), new int[]{entry.getInt("Wins"), entry.getInt("Losses")});
            }
        }
    }
    private void readSet(ListNBT list, Set<String> target) { for (int i=0;i<list.size();i++) target.add(list.getString(i)); }
    @Override public CompoundNBT save(CompoundNBT nbt) {
        ListNBT u = new ListNBT(), d = new ListNBT();
        for (String id : unlocked) u.add(StringNBT.valueOf(id));
        for (String id : destroyed) d.add(StringNBT.valueOf(id));
        ListNBT di = new ListNBT();
        for (String id : destroyedItems) di.add(StringNBT.valueOf(id));
        nbt.put("Unlocked", u); nbt.put("Destroyed", d); nbt.put("DestroyedItems", di);
        nbt.putInt("Games", games); nbt.putInt("Wins", wins); nbt.putInt("Losses", losses);
        CompoundNBT stats = new CompoundNBT();
        for (Map.Entry<String, int[]> entry : perGame.entrySet()) {
            CompoundNBT value = new CompoundNBT();
            value.putInt("Wins", entry.getValue()[0]); value.putInt("Losses", entry.getValue()[1]);
            stats.put(entry.getKey(), value);
        }
        nbt.put("PerGame", stats);
        return nbt;
    }
}
