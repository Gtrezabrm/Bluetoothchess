# Bluetooth Chess · شطرنج بلوتوث

Two-player chess between two Android phones over Bluetooth Low Energy — no internet and no pairing.
A modern rebuild of the old "Bluetooth Chess" idea: enter a name, then **Create game** or **Join game**.

## Features
- One phone hosts, the other sees it by player name and joins
- Full rules: castling, en passant, promotion, checkmate, stalemate, 50 moves, repetition, insufficient material
- Clocks with increment, take back, draw offer, resign, rematch with swapped colours
- Reconnects and resumes the game after a dropped link
- Game review (accuracy, move classes, evaluation graph), history with PGN sharing and results per opponent
- Pass-and-play on one phone, English and Persian
- Rules engine verified with perft counts

## Build
Every push runs the tests and builds the APKs; pushes to `main` publish
[BluetoothChess.apk](../../releases/download/latest/BluetoothChess.apk).
Locally: Android Studio, or `./gradlew assembleDebug` (JDK 17).

## Layout
Sources are in `app/src/main/java/app/btchess/`:

| Folder | What is in it |
|---|---|
| `engine/` | chess rules and the light analyser (plain Java) |
| `game/` | the running game: controller, clocks, replay, models |
| `net/` | the line protocol and the connection (heartbeat, reconnect) |
| `bt/` | Bluetooth LE: host, scanner, client, chunked link |
| `review/` | post-game analysis state |
| `data/` | settings, history, PGN |
| `audio/` | sounds and vibration |
| `ui/` | Compose screens and the board |

`ChessViewModel.kt` only connects the screens to these parts. The wire protocol is documented by
`net/Protocol.kt`; unit tests are in `app/src/test/`.

## License
Code: [MIT](LICENSE). Vazirmatn font: [OFL](FONT-LICENSE-Vazirmatn-OFL.txt).
