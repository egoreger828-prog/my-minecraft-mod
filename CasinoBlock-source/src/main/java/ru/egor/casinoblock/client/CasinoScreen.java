package ru.egor.casinoblock.client;

import com.mojang.blaze3d.matrix.MatrixStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.SimpleSound;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.StringTextComponent;
import net.minecraft.util.text.ITextComponent;
import ru.egor.casinoblock.game.GameType;
import ru.egor.casinoblock.network.CasinoNetwork;
import ru.egor.casinoblock.network.ResolveCasinoMessage;
import ru.egor.casinoblock.sound.CasinoSounds;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Luxury casino UI. The player makes decisions during each game; the final block result is sent once. */
public class CasinoScreen extends Screen {
    // Bright, chunky cartoon-casino palette. All drawing stays on vanilla GUI APIs.
    private static final int GOLD = 0xFFFFD84D;
    private static final int PALE_GOLD = 0xFFFFF4B8;
    private static final int RED = 0xFFEF476F;
    private static final int PANEL = 0xF51D1740;
    private static final int FELT = 0xFF14745E;
    private static final int CREAM = 0xFFFFF4D6;
    private static final int[] EUROPEAN_WHEEL_ORDER = {0, 32, 15, 19, 4, 21, 2, 25, 17, 34, 6, 27, 13, 36, 11, 30, 8, 23, 10, 5, 24, 16, 33, 1, 20, 14, 31, 9, 22, 18, 29, 7, 28, 12, 35, 3, 26};

    private final BlockPos pos;
    private final ResourceLocation blockId;
    private final GameType game;
    private final Random random = new Random();
    private final int games, wins, losses;
    private final int[] gameWins, gameLosses;
    private boolean resolved, resultSent, resultWon, showStats, openingSoundPlayed;
    private int lossCountdownTicks, animationTicks, visualTicks;
    private int visualA, visualB, visualC;
    private String message = "Выбери действие и сыграй.";
    private String pendingDetail = "";

    // Blackjack state
    private final List<Integer> playerCards = new ArrayList<>();
    private final List<Integer> dealerCards = new ArrayList<>();
    private final List<Integer> blackjackDeck = new ArrayList<>();
    private boolean blackjackStarted, blackjackPlayerTurn;
    // Selected predictions for the other games
    private int rouletteBet = 0; // 0 red, 1 black, 2 even, 3 odd
    private int diceBet = 0; // 0 under, 1 over, 2 exact seven
    private boolean coinHeads = true;
    private boolean russianSpun;
    private int russianSpinTicks;
    private int slotMode = 0; // 0 standard triple, 1 jackpot 777

    public CasinoScreen(BlockPos pos, ResourceLocation blockId, GameType game, int games, int wins, int losses, int[] gameWins, int[] gameLosses) {
        super(new StringTextComponent("CasinoBlock"));
        this.pos = pos; this.blockId = blockId; this.game = game;
        this.games = games; this.wins = wins; this.losses = losses;
        this.gameWins = gameWins; this.gameLosses = gameLosses;
    }

    @Override protected void init() {
        if (!openingSoundPlayed) { play(CasinoSounds.OPEN.get(), 1.0F); openingSoundPlayed = true; }
        buttons.clear(); children.clear();
        int cx = width / 2;
        int y = height / 2 + 37;
        if (showStats) {
            addLuxuryButton(cx - 100, y + 27, 200, "НАЗАД", b -> { clickSound(); showStats = false; init(); });
            return;
        }
        if (resolved) {
            if (resultSent) addLuxuryButton(cx - 100, y + 27, 200, "ПРОДОЛЖИТЬ", b -> minecraft.setScreen(null));
            return;
        }

        switch (game) {
            case BLACKJACK:
                if (!blackjackStarted) {
                    addLuxuryButton(cx - 100, y, 200, "НАЧАТЬ РАЗДАЧУ", b -> startBlackjack());
                } else if (blackjackPlayerTurn) {
                    addLuxuryButton(cx - 100, y, 96, "ЕЩЁ КАРТУ", b -> hitBlackjack());
                    addLuxuryButton(cx + 4, y, 96, "СТОП", b -> standBlackjack());
                }
                break;
            case RUSSIAN_ROULETTE:
                addLuxuryButton(cx - 100, y, 200, russianSpun ? "НАЖАТЬ НА КУРОК" : "ВРАЩАТЬ БАРАБАН", b -> {
                    clickSound(); if (!russianSpun) { russianSpun = true; russianSpinTicks = 20; visualB = random.nextInt(6); play(CasinoSounds.REVOLVER.get(), 1.0F); message = "Барабан прокручен. Решайся нажать."; init(); }
                    else russianRoulette();
                });
                break;
            case EUROPEAN_ROULETTE:
                String[] rouletteLabels = {"КРАСН.", "ЧЁРН.", "ЧЁТ", "НЕЧЁТ"};
                for (int i = 0; i < 4; i++) {
                    final int bet = i;
                    addLuxuryButton(cx - 100 + i * 51, y, 47, rouletteLabels[i], b -> { clickSound(); rouletteBet = bet; init(); });
                }
                addLuxuryButton(cx - 100, y + 27, 200, "КРУТИТЬ РУЛЕТКУ", b -> roulette());
                break;
            case DICE:
                addLuxuryButton(cx - 100, y, 64, "МЕНЬШЕ", b -> { clickSound(); diceBet = 0; init(); });
                addLuxuryButton(cx - 32, y, 64, "БОЛЬШЕ", b -> { clickSound(); diceBet = 1; init(); });
                addLuxuryButton(cx + 36, y, 64, "РОВНО 7", b -> { clickSound(); diceBet = 2; init(); });
                addLuxuryButton(cx - 100, y + 27, 200, "БРОСИТЬ КОСТИ", b -> dice());
                break;
            case COIN:
                addLuxuryButton(cx - 100, y, 96, "ОРЁЛ", b -> { clickSound(); coinHeads = true; init(); });
                addLuxuryButton(cx + 4, y, 96, "РЕШКА", b -> { clickSound(); coinHeads = false; init(); });
                addLuxuryButton(cx - 100, y + 27, 200, "ПОДБРОСИТЬ МОНЕТУ", b -> coin());
                break;
            case SLOTS:
                addLuxuryButton(cx - 100, y, 96, "ТРИ ОДИНАКОВЫХ", b -> { clickSound(); slotMode = 0; init(); });
                addLuxuryButton(cx + 4, y, 96, "ДЖЕКПОТ 777", b -> { clickSound(); slotMode = 1; init(); });
                addLuxuryButton(cx - 100, y + 27, 200, "ЗАПУСТИТЬ АВТОМАТ", b -> slots());
                break;
        }
        addLuxuryButton(cx - 100, y + 58, 96, "СТАТИСТИКА", b -> { clickSound(); showStats = true; init(); });
        addLuxuryButton(cx + 4, y + 58, 96, "СДАТЬСЯ", b -> onClose());
    }

    private void addLuxuryButton(int x, int y, int w, String label, Button.IPressable action) {
        addButton(new LuxuryButton(x, y, w, 20, new StringTextComponent(label), action));
    }
    private void clickSound() { play(CasinoSounds.BUTTON.get(), 1.0F); }
    private void play(SoundEvent sound, float pitch) {
        if (minecraft != null && minecraft.getSoundManager() != null) minecraft.getSoundManager().play(SimpleSound.forUI(sound, 0.85F, pitch));
    }

    // -------------------- Blackjack: hit / stand with a dealer turn --------------------
    private void startBlackjack() {
        clickSound(); play(CasinoSounds.CARDS.get(), 1.0F);
        blackjackStarted = true; blackjackPlayerTurn = true;
        playerCards.clear(); dealerCards.clear(); blackjackDeck.clear();
        // A standard 52-card deck: four copies of each rank, shuffled once per hand.
        for (int suit = 0; suit < 4; suit++) for (int rank = 1; rank <= 13; rank++) blackjackDeck.add(suit * 13 + rank - 1);
        Collections.shuffle(blackjackDeck, random);
        playerCards.add(card()); playerCards.add(card());
        dealerCards.add(card()); dealerCards.add(card());
        if (handValue(playerCards) == 21) standBlackjack(); else init();
    }
    private int card() {
        if (blackjackDeck.isEmpty()) return random.nextInt(52);
        return blackjackDeck.remove(blackjackDeck.size() - 1);
    }
    private int handValue(List<Integer> hand) {
        int total = 0, aces = 0;
        for (int value : hand) { int rank = value % 13 + 1; if (rank == 1) { total += 11; aces++; } else total += Math.min(rank, 10); }
        while (total > 21 && aces-- > 0) total -= 10;
        return total;
    }
    private void hitBlackjack() {
        if (!blackjackPlayerTurn || resolved) return;
        clickSound(); play(CasinoSounds.CARDS.get(), 1.0F); playerCards.add(card());
        int total = handValue(playerCards);
        if (total > 21) finish(false, "Перебор: " + total + ". Дилер забирает ставку.");
        else if (total == 21) standBlackjack();
        else { message = "У тебя " + total + ". Взять ещё карту или остановиться?"; init(); }
    }
    private void standBlackjack() {
        if (resolved) return;
        blackjackPlayerTurn = false; play(CasinoSounds.CARDS.get(), 0.9F);
        while (handValue(dealerCards) < 17) dealerCards.add(card());
        int p = handValue(playerCards), d = handValue(dealerCards);
        boolean won = p <= 21 && (d > 21 || p > d);
        boolean push = p == d;
        finish(won, "Твоя рука: " + p + "  •  Дилер: " + d + (push ? "  •  НИЧЬЯ — СТАВКА СГОРЕЛА" : ""));
    }

    private void russianRoulette() {
        clickSound(); play(CasinoSounds.REVOLVER.get(), 1.0F);
        // One chamber is loaded; the trigger selects one of six chambers.
        visualA = random.nextInt(6);
        boolean survived = visualA != visualB;
        finish(survived, survived ? "Щелчок. Камера оказалась пустой." : "Выстрел. Патрон оказался в стволе.");
    }
    private void roulette() {
        clickSound(); play(CasinoSounds.ROULETTE.get(), 1.0F);
        int n = random.nextInt(37); boolean red = isRed(n);
        visualA = n;
        boolean won = rouletteBet == 0 ? red : rouletteBet == 1 ? n != 0 && !red : rouletteBet == 2 ? n != 0 && n % 2 == 0 : n != 0 && n % 2 == 1;
        finish(won, "Шарик остановился на " + n + " — " + (n == 0 ? "ЗЕЛЁНОЕ" : red ? "КРАСНОЕ" : "ЧЁРНОЕ") + ".");
    }
    private boolean isRed(int n) {
        // European roulette red pockets (18 numbers); all remaining non-zero pockets are black.
        return n == 1 || n == 3 || n == 5 || n == 7 || n == 9 || n == 12 || n == 14 || n == 16 || n == 18 || n == 19 || n == 21 || n == 23 || n == 25 || n == 27 || n == 30 || n == 32 || n == 34 || n == 36;
    }
    private void dice() {
        clickSound(); play(CasinoSounds.DICE.get(), 1.0F);
        int a = random.nextInt(6) + 1, b = random.nextInt(6) + 1, total = a + b;
        visualA = a; visualB = b;
        boolean won = diceBet == 0 ? total < 7 : diceBet == 1 ? total > 7 : total == 7;
        finish(won, "Выпало " + a + " + " + b + " = " + total + (won ? ". Прогноз верный." : ". Прогноз не сбылся."));
    }
    private void coin() {
        clickSound(); play(CasinoSounds.COIN.get(), 1.0F);
        boolean heads = random.nextBoolean(); visualA = heads ? 1 : 0;
        finish(heads == coinHeads, "Монета: " + (heads ? "ОРЁЛ" : "РЕШКА") + ". Ты выбрал " + (coinHeads ? "орла" : "решку") + ".");
    }
    private void slots() {
        clickSound(); play(CasinoSounds.SLOTS.get(), 1.0F);
        visualA = random.nextInt(5); visualB = random.nextInt(5); visualC = random.nextInt(5);
        boolean won = slotMode == 0 ? visualA == visualB && visualB == visualC : visualA == 2 && visualB == 2 && visualC == 2;
        finish(won, "Барабаны: " + symbol(visualA) + "  |  " + symbol(visualB) + "  |  " + symbol(visualC));
    }
    private String symbol(int n) { return new String[]{"♠", "♦", "7", "★", "♣"}[n]; }

    private void finish(boolean won, String detail) {
        if (resolved) return;
        resolved = true; resultWon = won; pendingDetail = detail; animationTicks = 32; visualTicks = 0;
        buttons.clear(); children.clear();
    }
    private void commitResult() {
        if (resultSent) return;
        message = pendingDetail + (resultWon ? "  —  ПОБЕДА!" : "  —  ПОРАЖЕНИЕ!");
        if (resultWon) {
            play(CasinoSounds.WIN.get(), 1.0F);
            CasinoNetwork.CHANNEL.sendToServer(new ResolveCasinoMessage(pos, blockId, true, game));
            resultSent = true; init();
        } else {
            play(CasinoSounds.LOSE.get(), 0.9F); lossCountdownTicks = 60;
        }
    }
    @Override public void tick() {
        super.tick(); visualTicks++;
        if (russianSpinTicks > 0) russianSpinTicks--;
        if (resolved && !resultSent && animationTicks > 0) {
            animationTicks--; if (animationTicks == 0) commitResult();
        } else if (resolved && !resultSent && lossCountdownTicks > 0) {
            lossCountdownTicks--;
            if (lossCountdownTicks == 0) {
                CasinoNetwork.CHANNEL.sendToServer(new ResolveCasinoMessage(pos, blockId, false, game));
                resultSent = true; init();
            }
        }
    }
    /** Called when another player has already won/lost this shared block type. */
    public void onOtherPlayerOutcome(ResourceLocation resolvedBlockId, boolean won) {
        if (!blockId.equals(resolvedBlockId) || resultSent) return;
        resultSent = true;
        resolved = true;
        resultWon = won;
        animationTicks = 0;
        lossCountdownTicks = 0;
        pendingDetail = won
                ? "Другой игрок уже выиграл. Этот тип блока теперь разблокирован для всех."
                : "Другой игрок проиграл. Этот тип блока исчезает у всех игроков.";
        message = pendingDetail;
        play(won ? CasinoSounds.WIN.get() : CasinoSounds.LOSE.get(), 1.0F);
        init();
    }

    @Override public void onClose() {
        if (!resultSent) {
            resultSent = true; resolved = true; play(CasinoSounds.LOSE.get(), 0.9F);
            CasinoNetwork.CHANNEL.sendToServer(new ResolveCasinoMessage(pos, blockId, false, game));
        }
        super.onClose();
    }
    @Override public boolean isPauseScreen() { return false; }

    @Override public void render(MatrixStack matrix, int mouseX, int mouseY, float partialTicks) {
        renderBackground(matrix);
        int panelW = Math.min(390, Math.max(210, width - 16));
        int panelH = 270;
        matrix.pushPose();
        int left = (width - panelW) / 2, top = (height - panelH) / 2, right = left + panelW, bottom = top + panelH;
        fill(matrix, left - 4, top - 3, right + 4, bottom + 4, 0xCC09071A);
        fill(matrix, left - 2, top - 2, right + 2, bottom + 2, 0xFFFFD84D);
        fill(matrix, left, top, right, bottom, PANEL);
        fill(matrix, left + 2, top + 2, right - 2, top + 4, 0xFF63E6D0);
        fill(matrix, left + 2, bottom - 4, right - 2, bottom - 2, 0xFF8D55D9);
        fill(matrix, left + 8, top + 8, right - 8, top + 34, 0xFF39205F);
        fill(matrix, left + 10, top + 10, left + 15, top + 15, 0xFFFFD84D);
        fill(matrix, right - 15, top + 10, right - 10, top + 15, 0xFFFFD84D);
        drawCenteredString(matrix, font, "★ LUCKY BLOCK ★", width / 2, top + 11, PALE_GOLD);
        drawCenteredString(matrix, font, "CARTOON CASINO", width / 2, top + 24, 0xFF8DF2E1);
        fill(matrix, left + 8, top + 39, right - 8, top + 40, 0xFF8D55D9);
        if (showStats) renderStats(matrix, top);
        else renderGame(matrix, top);
        super.render(matrix, mouseX, mouseY, partialTicks);
        matrix.popPose();
    }

    private void renderGame(MatrixStack matrix, int top) {
        int cx = width / 2;
        drawCenteredString(matrix, font, game.title, cx, top + 49, PALE_GOLD);
        drawCenteredString(matrix, font, "СТАВКА: " + shortBlockName(blockId), cx, top + 64, 0xFFC9BCA8);
        fill(matrix, cx - 120, top + 81, cx + 120, top + 141, 0xFFFFD84D);
        fill(matrix, cx - 118, top + 83, cx + 118, top + 139, FELT);
        fill(matrix, cx - 116, top + 85, cx + 116, top + 87, 0xFF4ED6A9);
        fill(matrix, cx - 116, top + 135, cx + 116, top + 137, 0xFF0C4F43);
        drawGameVisual(matrix, cx, top + 85);
        String status = resolved ? (animationTicks > 0 ? "ИДЁТ РОЗЫГРЫШ..." : message) : gameStatus();
        drawFittedCentered(matrix, status, cx, top + 143, resolved && !resultWon ? 0xFFFF7777 : GOLD, 220);
        if (resolved && animationTicks > 0) drawCenteredString(matrix, font, animationTicks % 8 < 4 ? "◆  ◆  ◆" : "◇  ◇  ◇", cx, top + 160, PALE_GOLD);
        else if (resolved && !resultWon && !resultSent) drawCenteredString(matrix, font, "УНИЧТОЖЕНИЕ ЧЕРЕЗ: " + ((lossCountdownTicks + 19) / 20) + " СЕК.", cx, top + 160, 0xFFFF7777);
        else if (!resolved) drawCenteredString(matrix, font, "ЗАКРЫТИЕ ОКНА = ПОРАЖЕНИЕ", cx, top + 160, 0xFFB45D5D);
    }
    private String gameStatus() {
        switch (game) {
            case BLACKJACK: return !blackjackStarted ? "ПОЛУЧИ ДВЕ КАРТЫ И РЕШИ, ЧТО ДЕЛАТЬ" : "ТВОЯ СУММА: " + handValue(playerCards) + "  •  ДИЛЕР: " + cardLabel(dealerCards.get(0)) + " + ?";
            case RUSSIAN_ROULETTE: return russianSpun ? "БАРАБАН ПРОКРУЧЕН • ШАНС ВЫЖИТЬ 5/6" : "СНАЧАЛА ПРОКРУТИ БАРАБАН • ЗАТЕМ ВЫСТРЕЛ";
            case EUROPEAN_ROULETTE: return "СТАВКА: " + new String[]{"КРАСНОЕ 18/37", "ЧЁРНОЕ 18/37", "ЧЁТНОЕ 18/37", "НЕЧЁТНОЕ 18/37"}[rouletteBet];
            case DICE: return "ПРОГНОЗ: " + new String[]{"МЕНЬШЕ 7 • 15/36", "БОЛЬШЕ 7 • 15/36", "РОВНО 7 • 6/36"}[diceBet];
            case COIN: return "ВЫБОР: " + (coinHeads ? "ОРЁЛ" : "РЕШКА") + " • ШАНС 1/2";
            case SLOTS: return slotMode == 0 ? "ТРИ ОДИНАКОВЫХ • ШАНС 5/125" : "ДЖЕКПОТ 777 • ШАНС 1/125";
            default: return "СДЕЛАЙ ВЫБОР";
        }
    }

    private void drawGameVisual(MatrixStack matrix, int cx, int y) {
        if (resolved && animationTicks > 0) { drawGameAnimation(matrix, cx, y); return; }
        switch (game) {
            case BLACKJACK:
                if (blackjackStarted) {
                    int playerSpacing = playerCards.size() < 2 ? 0 : Math.min(18, 80 / (playerCards.size() - 1));
                    int start = cx - 112;
                    for (int i = 0; i < playerCards.size(); i++) drawCard(matrix, start + i * playerSpacing, y + 8, cardLabel(playerCards.get(i)), cardIsRed(playerCards.get(i)), cardSuit(playerCards.get(i)));
                    drawCenteredString(matrix, font, "ТВОИ", cx - 78, y + 46, CREAM);
                    if (resolved) {
                        int dealerSpacing = dealerCards.size() < 2 ? 0 : Math.min(18, 80 / (dealerCards.size() - 1));
                        int dealerStart = cx + 8;
                        for (int i = 0; i < dealerCards.size(); i++) drawCard(matrix, dealerStart + i * dealerSpacing, y + 8, cardLabel(dealerCards.get(i)), cardIsRed(dealerCards.get(i)), cardSuit(dealerCards.get(i)));
                    } else {
                        drawCard(matrix, cx + 35, y + 8, cardLabel(dealerCards.get(0)), cardIsRed(dealerCards.get(0)), cardSuit(dealerCards.get(0)));
                        drawCardBack(matrix, cx + 62, y + 8);
                    }
                    drawCenteredString(matrix, font, "ДИЛЕР", cx + 70, y + 46, CREAM);
                } else {
                    drawCard(matrix, cx - 34, y + 7, "A", false, "♠"); drawCard(matrix, cx + 7, y + 7, "K", true, "♥");
                    drawCenteredString(matrix, font, "BLACKJACK", cx + 91, y + 22, GOLD);
                }
                break;
            case RUSSIAN_ROULETTE:
                drawRevolver(matrix, cx, y + 28, russianSpinTicks > 0 ? 20 - russianSpinTicks : 0);
                drawCenteredString(matrix, font, "6 КАМОР • 1 ПАТРОН", cx + 88, y + 22, GOLD);
                break;
            case EUROPEAN_ROULETTE:
                drawRouletteWheel(matrix, cx - 72, y + 28, resolved ? visualTicks : 0, resolved && animationTicks == 0 ? visualA : -1);
                drawCenteredString(matrix, font, resolved ? "ВЫПАЛО " + visualA : "0–36", cx + 64, y + 22, GOLD);
                break;
            case DICE:
                drawDie(matrix, cx - 39, y + 10, resolved ? visualA : 5);
                drawDie(matrix, cx + 10, y + 10, resolved ? visualB : 2);
                break;
            case COIN:
                drawCoin(matrix, cx - 25, y + 2, resolved ? visualA == 1 : coinHeads, false);
                drawCenteredString(matrix, font, "ОРЁЛ / РЕШКА", cx + 87, y + 22, GOLD);
                break;
            case SLOTS:
                fill(matrix, cx - 74, y + 1, cx + 74, y + 55, 0xFFB48A46);
                fill(matrix, cx - 70, y + 5, cx + 70, y + 51, 0xFF541B26);
                for (int i = 0; i < 3; i++) {
                    int x = cx - 62 + i * 43;
                    fill(matrix, x - 2, y + 3, x + 40, y + 51, 0xFFB48A46);
                    fill(matrix, x, y + 5, x + 38, y + 49, 0xFFEEE3CA);
                    String s = resolved ? symbol(i == 0 ? visualA : i == 1 ? visualB : visualC) : symbol((i + 2) % 5);
                    drawCenteredString(matrix, font, s, x + 19, y + 20, 0xFF8D1F2F);
                }
                break;
        }
    }
    private String cardLabel(int value) {
        int rank = value % 13 + 1;
        return rank == 1 ? "A" : rank == 11 ? "J" : rank == 12 ? "Q" : rank == 13 ? "K" : String.valueOf(rank);
    }
    private String cardSuit(int value) { return new String[]{"♣", "♦", "♠", "♥"}[value / 13]; }
    private boolean cardIsRed(int value) { int suit = value / 13; return suit == 1 || suit == 3; }
    private void drawCard(MatrixStack m, int x, int y, String value, boolean redSuit) {
        drawCard(m, x, y, value, redSuit, redSuit ? "♥" : "♠");
    }
    private void drawCard(MatrixStack m, int x, int y, String value, boolean redSuit, String suit) {
        fill(m, x - 2, y - 2, x + 26, y + 43, 0xFFB58B49); fill(m, x, y, x + 24, y + 41, CREAM);
        drawCenteredString(m, font, value, x + 12, y + 8, redSuit ? 0xFF9D2435 : 0xFF24201D);
        drawCenteredString(m, font, suit, x + 12, y + 25, redSuit ? 0xFF9D2435 : 0xFF24201D);
    }
    private void drawCardBack(MatrixStack m, int x, int y) {
        fill(m, x - 2, y - 2, x + 26, y + 43, 0xFFB58B49); fill(m, x, y, x + 24, y + 41, 0xFF6B1725);
        fill(m, x + 3, y + 3, x + 21, y + 38, 0xFFB58B49); fill(m, x + 5, y + 5, x + 19, y + 36, 0xFF6B1725);
    }
    private void drawRevolver(MatrixStack m, int cx, int cy, int phase) {
        // Compact side-on revolver silhouette with a six-chamber cylinder.
        fill(m, cx - 58, cy - 5, cx - 24, cy + 5, 0xFF8C8C86);
        fill(m, cx - 55, cy - 3, cx - 24, cy + 3, 0xFF282522);
        fill(m, cx - 32, cy - 22, cx + 32, cy + 22, 0xFF9B7338);
        fill(m, cx - 27, cy - 17, cx + 27, cy + 17, 0xFF27201C);
        for (int i = 0; i < 6; i++) { double a = i * Math.PI / 3 + phase * 0.18; int x = cx + (int)(Math.cos(a) * 15), y = cy + (int)(Math.sin(a) * 15); fill(m, x - 4, y - 4, x + 4, y + 4, 0xFF090909); }
        fill(m, cx - 5, cy - 5, cx + 5, cy + 5, GOLD);
        fill(m, cx + 10, cy + 9, cx + 24, cy + 31, 0xFF6A452A);
        fill(m, cx + 12, cy + 11, cx + 22, cy + 28, 0xFF35251B);
    }
    private void drawRouletteWheel(MatrixStack m, int cx, int cy, int phase, int result) {
        fill(m, cx - 27, cy - 27, cx + 27, cy + 27, 0xFFB58B49); fill(m, cx - 23, cy - 23, cx + 23, cy + 23, 0xFF171411);
        // 37 pockets, matching the European wheel (0–36), with real red/black mapping.
        for (int i = 0; i < EUROPEAN_WHEEL_ORDER.length; i++) {
            int number = EUROPEAN_WHEEL_ORDER[i];
            double a = i * Math.PI * 2.0 / 37.0 + phase * 0.12;
            int x = cx + (int)(Math.cos(a) * 18), y = cy + (int)(Math.sin(a) * 18);
            int pocket = number == 0 ? 0xFF2E8B57 : (isRed(number) ? RED : 0xFF171411);
            fill(m, x - 1, y - 1, x + 2, y + 2, pocket);
        }
        fill(m, cx - 5, cy - 5, cx + 5, cy + 5, 0xFFB58B49);
        if (result >= 0) {
            int resultIndex = 0;
            for (int i = 0; i < EUROPEAN_WHEEL_ORDER.length; i++) if (EUROPEAN_WHEEL_ORDER[i] == result) { resultIndex = i; break; }
            double a = resultIndex * Math.PI * 2.0 / 37.0 + phase * 0.12;
            int bx = cx + (int)(Math.cos(a) * 23), by = cy + (int)(Math.sin(a) * 23);
            fill(m, bx - 2, by - 2, bx + 3, by + 3, 0xFFF7F0D8);
        }
    }
    private void drawCoin(MatrixStack m, int x, int y, boolean heads, boolean edge) {
        fill(m, x - 2, y, x + 27, y + 50, 0xFF8A642D);
        if (!edge) { fill(m, x + 1, y + 3, x + 24, y + 47, 0xFFE0B85D); drawCenteredString(m, font, heads ? "О" : "Р", x + 12, y + 20, 0xFF563A1C); }
        else fill(m, x + 9, y + 3, x + 16, y + 47, 0xFFE0B85D);
    }
    private void drawGameAnimation(MatrixStack matrix, int cx, int y) {
        int phase = visualTicks;
        if (game == GameType.BLACKJACK) {
            if (!playerCards.isEmpty()) for (int i = 0; i < playerCards.size(); i++) drawCard(matrix, cx - 60 + i * 24, y + 8, cardLabel(playerCards.get(i)), cardIsRed(playerCards.get(i)), cardSuit(playerCards.get(i)));
            drawCardBack(matrix, cx + 28 + (phase % 5), y + 8);
            drawCenteredString(matrix, font, "РАЗДАЧА КАРТ", cx, y + 48, GOLD);
        } else if (game == GameType.EUROPEAN_ROULETTE) drawRouletteWheel(matrix, cx, y + 28, phase, -1);
        else if (game == GameType.RUSSIAN_ROULETTE) drawRevolver(matrix, cx, y + 28, phase);
        else if (game == GameType.DICE) { drawDie(matrix, cx - 39, y + 10, phase % 6 + 1); drawDie(matrix, cx + 10, y + 10, (phase + 3) % 6 + 1); }
        else if (game == GameType.COIN) drawCoin(matrix, cx - 12, y + 2, phase % 2 == 0, phase % 4 < 2);
        else { for (int i = 0; i < 3; i++) { int x = cx - 62 + i * 43; fill(matrix, x, y + 5, x + 38, y + 49, CREAM); drawCenteredString(matrix, font, symbol((phase + i * 2) % 5), x + 19, y + 20, RED); } }
    }
    private void drawDie(MatrixStack matrix, int x, int y, int value) {
        fill(matrix, x - 2, y - 2, x + 34, y + 34, 0xFFB48A46); fill(matrix, x, y, x + 32, y + 32, CREAM);
        int[][] pips = {{16,16},{8,8},{24,24},{8,24},{24,8},{8,16},{24,16}};
        int[][] patterns = {{0},{0,1},{0,1,2},{1,2,3,4},{0,1,2,3,4},{1,2,3,4,5,6}};
        for (int index : patterns[Math.max(1, Math.min(6, value)) - 1]) fill(matrix, x + pips[index][0] - 2, y + pips[index][1] - 2, x + pips[index][0] + 2, y + pips[index][1] + 2, 0xFF28201B);
    }
    private void renderStats(MatrixStack matrix, int top) {
        int cx = width / 2;
        drawCenteredString(matrix, font, "СТАТИСТИКА КАЗИНО", cx, top + 51, PALE_GOLD);
        drawFittedCentered(matrix, "ИГР: " + games + "   ПОБЕДЫ: " + wins + "   ПОРАЖЕНИЯ: " + losses, cx, top + 72, CREAM, 230);
        drawCenteredString(matrix, font, "ПРОЦЕНТ ПОБЕД: " + (games == 0 ? 0 : wins * 100 / games) + "%", cx, top + 90, GOLD);
        fill(matrix, cx - 120, top + 108, cx + 120, top + 109, 0xFF60431F);
        int line = top + 117;
        for (GameType type : GameType.values()) { drawFittedCentered(matrix, type.title + "   " + gameWins[type.ordinal()] + " / " + gameLosses[type.ordinal()], cx, line, 0xFFD8CBB7, 230); line += 13; }
    }
    private void drawFittedCentered(MatrixStack matrix, String value, int centerX, int y, int color, int maxWidth) {
        if (font.width(value) <= maxWidth) { drawCenteredString(matrix, font, value, centerX, y, color); return; }
        String text = value;
        while (text.length() > 4 && font.width(text + "…") > maxWidth) text = text.substring(0, text.length() - 2);
        drawCenteredString(matrix, font, text + "…", centerX, y, color);
    }
    private String shortBlockName(ResourceLocation id) {
        String value = id.toString(); return value.length() > 34 ? "…" + value.substring(value.length() - 33) : value;
    }
    private static class LuxuryButton extends Button {
        LuxuryButton(int x, int y, int width, int height, ITextComponent text, IPressable action) { super(x, y, width, height, text, action); }
        @Override public void renderButton(MatrixStack matrix, int mouseX, int mouseY, float partialTicks) {
            boolean hovered = isMouseOver(mouseX, mouseY);
            int background = !active ? 0xFF514A65 : hovered ? 0xFFB72D67 : 0xFF56318A;
            int border = hovered ? 0xFFFFF4B8 : 0xFF63E6D0;
            fill(matrix, x - 1, y - 1, x + width + 1, y + height + 2, 0xFF160F32);
            fill(matrix, x - 1, y - 1, x + width + 1, y + height + 1, border);
            fill(matrix, x, y, x + width, y + height, background);
            fill(matrix, x + 2, y + 2, x + width - 2, y + 4, 0xFF9B72D2);
            String label = getMessage().getString();
            float scale = Math.min(1.0F, (width - 8.0F) / Math.max(1, Minecraft.getInstance().font.width(label)));
            matrix.pushPose(); matrix.translate(x + width / 2.0F, y + height / 2.0F - 4.0F * scale, 0); matrix.scale(scale, scale, 1.0F);
            Minecraft.getInstance().font.drawShadow(matrix, getMessage(), -Minecraft.getInstance().font.width(getMessage()) / 2.0F, 0, active ? (hovered ? 0xFFFFE9B2 : 0xFFFFD36A) : 0xFF77716A);
            matrix.popPose();
        }
    }
}
