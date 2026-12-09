# Bluetooth Chess · شطرنج بلوتوث

Two-player chess between two Android phones over classic Bluetooth (RFCOMM) — no internet needed.
A modern rebuild of the old "Bluetooth Chess" idea: enter a name, then **Create game** or **Join game**.

## Features
- Host / join flow over Bluetooth; the joining phone discovers the host automatically (no manual pairing needed)
- Full chess rules: castling, en passant, promotion, check, checkmate, stalemate, 50-move rule, threefold repetition, insufficient material
- Resign, draw offers, rematch (colors swap), move list in algebraic notation, captured pieces
- Material 3 dark UI, English + Persian (RTL) strings, board stays left-to-right
- Pass-and-play mode on one phone
- Rules engine verified with standard perft counts (see `app/src/test/.../PerftTest.java`)

## Build
Push to GitHub: the **Build APK** workflow runs the engine tests and uploads the debug APK as an artifact.
Locally: open in Android Studio (Koala+) or run `gradle assembleDebug` (Gradle 8.9, JDK 17). Debug builds use the standard local Android debug key.\n\nRelease signing is intentionally not configured with credentials in source control. To sign a release, provide `BTCHESS_STORE_FILE`, `BTCHESS_STORE_PASSWORD`, `BTCHESS_KEY_ALIAS`, and `BTCHESS_KEY_PASSWORD` as Gradle properties or environment variables. Without these values, `assembleRelease` produces an unsigned APK suitable for build verification only.

## Using it
1. Both phones: install, allow the Bluetooth permissions, turn Bluetooth on.
2. Phone A: enter a name → **Create game** (accept the "make discoverable" prompt).
3. Phone B: enter a name → **Join game** → tap phone A in the list.
4. The host's color is random. Back on the home screen after the game, or tap **Rematch**.

## Protocol (one line per message)
`HI|name`, `START|1/0`, `MV|e2e4q`, `PING`, `PONG`, `RES`, `DRW`, `DOK`, `DNO`, `RMT`.

## Layout
- `engine/Board.java` – rules engine (plain Java)
- `bt/` – RFCOMM host/join/discovery and the line link
- `ChessViewModel.kt` – game + connection state
- `ui/` – Compose screens and the board
