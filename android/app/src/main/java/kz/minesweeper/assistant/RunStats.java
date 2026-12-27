package kz.minesweeper.assistant;

import java.util.ArrayList;
import java.util.List;

/** Tracks Minesweeper bot wins, losses, elapsed times, and solver speed for YouTube/Reels. */
final class RunStats {
  static final class GameRecord {
    final boolean won;
    final long elapsedMs;
    final long totalSolveUs;
    final int safeOpened;
    final int minesFlagged;
    final int guesses;

    GameRecord(
        boolean won,
        long elapsedMs,
        long totalSolveUs,
        int safeOpened,
        int minesFlagged,
        int guesses) {
      this.won = won;
      this.elapsedMs = elapsedMs;
      this.totalSolveUs = totalSolveUs;
      this.safeOpened = safeOpened;
      this.minesFlagged = minesFlagged;
      this.guesses = guesses;
    }
  }

  private final List<GameRecord> records = new ArrayList<>();

  void add(
      boolean won,
      long elapsedMs,
      long totalSolveUs,
      int safeOpened,
      int minesFlagged,
      int guesses) {
    records.add(new GameRecord(won, elapsedMs, totalSolveUs, safeOpened, minesFlagged, guesses));
  }

  void clear() {
    records.clear();
  }

  int totalGames() {
    return records.size();
  }

  int wins() {
    int w = 0;
    for (GameRecord r : records) if (r.won) w++;
    return w;
  }

  long avgWinMs() {
    long sum = 0;
    int w = 0;
    for (GameRecord r : records) {
      if (r.won) {
        sum += r.elapsedMs;
        w++;
      }
    }
    return w == 0 ? 0 : sum / w;
  }

  long bestWinMs() {
    long best = Long.MAX_VALUE;
    for (GameRecord r : records) {
      if (r.won && r.elapsedMs < best) best = r.elapsedMs;
    }
    return best == Long.MAX_VALUE ? 0 : best;
  }

  List<GameRecord> all() {
    return records;
  }

  static String formatUs(long us) {
    if (us >= 1000) return String.format("%.2f ms", us / 1000.0);
    return us + " us";
  }

  static String formatSec(long ms) {
    return String.format("%.1fs", ms / 1000.0);
  }

  String toClipboardText() {
    StringBuilder sb = new StringBuilder();
    sb.append("Minesweeper Bot Summary\n");
    sb.append("-----------------------\n");
    for (int i = 0; i < records.size(); i++) {
      GameRecord r = records.get(i);
      sb.append(
          String.format(
              "Game %d: %s | %s | safe=%d flags=%d guesses=%d | engine=%s\n",
              i + 1,
              r.won ? "WIN" : "LOSS (50/50)",
              formatSec(r.elapsedMs),
              r.safeOpened,
              r.minesFlagged,
              r.guesses,
              formatUs(r.totalSolveUs)));
    }
    sb.append("-----------------------\n");
    sb.append(
        String.format(
            "Wins: %d/%d | Avg Win: %s | Best: %s\n",
            wins(), totalGames(), formatSec(avgWinMs()), formatSec(bestWinMs())));
    return sb.toString();
  }
}
