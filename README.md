# Minesweeper Solver & Android Bot

Offline **Rust + Bevy** Minesweeper solver (**Tank / CSP exact probability engine**) and **Android Accessibility overlay bot** built for classic Minesweeper (`Draziw.Button.Mines`).

Companion to [Sayyat/sudoku_solver](https://github.com/Sayyat/sudoku_solver) and [Sayyat/killer_sudoku_solver](https://github.com/Sayyat/killer_sudoku_solver).

## Highlights

- **3-tier Rust solver (`minesweeper-core`)**:
  1. **Basic deterministic rules** (`flags == digit` / `flags + covered == digit`) + mine-count endgames.
  2. **Connected-component Tank / CSP exact enumerator** — solves `1-2-1`, `1-2-2-1`, coupled edges, and exact constraints with zero mistakes.
  3. **Minimum-mine-probability guess fallback** when a true forced `50/50` occurs.
- **100% offline Android overlay (`MinesweeperBotAssistant.apk`)**:
  - Zero-OCR pixel-exact beveled grid & classic Windows 95 RGB digit reader (`1..8`, `Flag`, `Covered`, `Exploded`).
  - Auto-detects `ButtonMineFlag` state (`Dig` vs `Flag` mode) and always flags deduced mines before opening safe cells at Turbo speed (`42 ms`).
  - Batches all safe/flag taps per scan with Android 11 screenshot throttling (`>= 1080 ms`).
  - **Zero-flicker single-button overlay**: only `▶ Start` / `■ Stop` tucked neatly inside the top display cutout strip — never hides during screenshots, never overlaps the board or header, and leaves the Victory screen completely clean.
- **Desktop visualizer (`minesweeper-desktop`)**: Bevy 0.20 UI for stepping through the Tank/CSP bot.

## Verified Results (`Draziw.Button.Mines`, Difficulty = Easy)

| Mode | Board | Mines / Flags | In-game Timer | Bot Time | Guesses | Engine Time |
|---|---|---:|---:|---:|---:|---:|
| Easy 9×9 | 9×9 (81) | 12 / 12 | 0:08 | 9.62s | 1 | 376 µs |
| Medium 16×16 | 16×16 (256) | 38 / 38 | 0:15 | 16.71s | **0** | 971 µs |
| Standard | 13×26 (338) | 50 / 50 | 0:18 | 19.58s | **0** | 1.29 ms |
| Expert 16×30 | 16×30 (480) | 72 / 72 | 0:22 | 23.45s | **0** | 1.62 ms |

*(Total: 172/172 flags across 4 modes in 69.36s with **4.26 ms** total Rust engine time.)*

## Quick Start

```bash
cargo test -p minesweeper-core
cargo run -p minesweeper-desktop
./scripts/build-android.sh
adb install -r dist/android/MinesweeperBotAssistant.apk
./scripts/record-phone.sh minesweeper_run
```

## License

[MIT](LICENSE)

---

## Қазақша (Kazakh)

**Rust + Bevy** стекінде жасалған **Minesweeper (Сапер)** шешушісі (**Tank / CSP** дәл ықтималдық ядросы) және **Android Accessibility оверлей-боты** (`Draziw.Button.Mines`).

### Негізгі мүмкіндіктері

- **3 деңгейлі Rust ядросы (`minesweeper-core`)**: қарапайым детерминистік ережелер, байланысқан компоненттер бойынша дәл **Tank/CSP** талдау (`1-2-1`, `1-2-2-1`), және мәжбүрлі `50/50` кезінде ең төменгі мина ықтималдығын таңдау.
- **100% офлайн Android оверлей (`MinesweeperBotAssistant.apk`)**:
  - OCR-сыз Windows 95 түстік + bevel классификациясы (`0..8`, жалау, жабық ұяшық).
  - `ButtonMineFlag` режимін автоматты танып, миналарға жалау қойып, қауіпсіз ұяшықтарды топтап ашады.
  - **Лыпылдамайтын жалғыз кнопкалы оверлей**: жоғарғы бос жолаққа (камера ойығының оң жағына) орналастырылған **`▶ Start` / `■ Stop`** — скриншот кезінде жоғалмайды, тақтаны да, жеңіс экранын да жаппайды.

### Іске қосу

```bash
cargo test -p minesweeper-core
cargo run -p minesweeper-desktop
./scripts/build-android.sh
adb install -r dist/android/MinesweeperBotAssistant.apk
./scripts/record-phone.sh minesweeper_run
```

### Лицензия

[MIT](LICENSE)
