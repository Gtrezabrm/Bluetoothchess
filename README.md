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
Locally: Android Studio, or `gradle assembleDebug` (Gradle 8.9, JDK 17).

## Protocol (one line per message)
`HI|name`, `START|hostWhite|minutes|increment`, `MV|e2e4q`, `RES`, `DRW`, `DOK`, `DNO`,
`TKB|n|size`, `TOK|n|size`, `TNO`, `RMT`, `TMO`, `PING|plies`, `NEED`, `ALL|uci,...`, `CLK|white|black`, `BYE`.

## Layout
- `engine/` – rules (`Board`) and the light analyser used by game review (`Review`)
- `bt/` – BLE host, scan, connect and the line link
- `ChessViewModel.kt` – game and connection state; `History.kt` – saved games and PGN
- `ui/` – Compose screens and the board
