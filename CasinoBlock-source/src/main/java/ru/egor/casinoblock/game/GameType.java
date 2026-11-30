package ru.egor.casinoblock.game;

import java.util.Random;

public enum GameType {
    BLACKJACK("БЛЭКДЖЕК"), RUSSIAN_ROULETTE("РУССКАЯ РУЛЕТКА"), EUROPEAN_ROULETTE("ЕВРОПЕЙСКАЯ РУЛЕТКА"),
    DICE("КОСТИ"), COIN("МОНЕТКА"), SLOTS("ИГРОВЫЕ АВТОМАТЫ");

    public final String title;
    GameType(String title) { this.title = title; }
    public static GameType random(Random random) { return values()[random.nextInt(values().length)]; }
    public static GameType byId(int id) { GameType[] values = values(); return values[Math.floorMod(id, values.length)]; }
}
