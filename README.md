# Bluetooth Chess · شطرنج بلوتوث

Two-player chess between two Android phones over Bluetooth Low Energy — no internet, no pairing,
no account, no ads. Android 8.0 or newer.

**[Download the APK](../../releases/latest/download/BluetoothChess.apk)** ·
[All releases](../../releases) · [Privacy](PRIVACY.md) · [Changelog](CHANGELOG.md)

<div dir="rtl">

شطرنج دونفره بین دو گوشی اندرویدی با بلوتوث؛ بدون اینترنت، بدون جفت‌سازی، بدون حساب کاربری و
بدون تبلیغ. اندروید ۸ به بالا. برنامه را روی هر دو گوشی نصب کنید، نامتان را بنویسید، یکی
«ساختن بازی» و دیگری «پیوستن» را بزند.

</div>

## How to play
1. Install the app on both phones and turn Bluetooth on.
2. On one phone: enter your name, choose colour and time, tap **Create game**.
3. On the other: tap **Join game** and pick the first player's name.

Android asks for the Bluetooth permission the first time (on Android 11 and older it is called
*Location*; the app does not read your position).

## Features
- Full rules: castling, en passant, promotion, checkmate, stalemate, 50 moves, repetition,
  insufficient material
- Clocks with increment, take back, draw offer, resign, rematch with swapped colours
- Reconnects and resumes the game after a dropped link
- Game review (accuracy, move classes, evaluation graph), history with PGN sharing and results per
  opponent
- Pass-and-play on one phone, English and Persian
- Rules engine verified with perft counts

## Build
Android Studio, or `./gradlew assembleDebug` (JDK 17). Every push runs the tests, lint and builds the
APKs on GitHub Actions. Pushes to `main` also publish an unofficial
[test build](../../releases/tag/latest). Official releases are described in
[RELEASING.md](RELEASING.md).

## Layout
Sources are in `app/src/main/java/app/btchess/`; the rules between these layers are in
[ARCHITECTURE.md](ARCHITECTURE.md).

| Folder | What is in it |
|---|---|
| `engine/` | chess rules and the light analyser (plain Java) |
| `game/` | the running game: controller, clocks, replay, models |
| `match/` | lobby, connection events, leaving and resuming |
| `net/` | the line protocol and the connection (heartbeat, reconnect) |
| `bt/` | Bluetooth LE: host, scanner, client, chunked link |
| `review/` | post-game analysis state |
| `data/` | settings, history, PGN |
| `audio/` | sounds and vibration |
| `ui/` | Compose screens and the board |

The wire protocol is in `net/Protocol.kt`; unit tests are in `app/src/test/`.

## Reporting a problem
Open an [issue](../../issues) and attach the text from **Scan report** on the *Join game*
screen if it is about connecting.

## License
Code: [MIT](LICENSE). Third-party parts: [THIRD-PARTY.md](THIRD-PARTY.md).
