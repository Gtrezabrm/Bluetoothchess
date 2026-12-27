# Architecture Contract

## Layers (under `app/src/main/java/app/btchess`)

| Layer | Job | May use |
|---|---|---|
| `engine` | chess rules and analysis, pure Java | nothing |
| `data` | stored records and settings (`Disk` hides the files) | engine |
| `bt` | Bluetooth LE transport behind the `Radio` interface | resources |
| `net` | protocol and session (connect, reconnect, heartbeat) | bt |
| `audio` | sound and vibration | game (`Cue`), resources |
| `game` | state and rules of the running game, no Android | engine, net, data |
| `match` | lobby, connection events, leaving and resuming, no Android | engine, game, net, data, bt, resources |
| `review` | post-game analysis state | engine, game |
| `ui` | Compose screens, stateless about the game | engine, game, review, data, bt (`Peer`), resources |
| root (`ChessViewModel`, `MainActivity`) | builds the parts; settings, review, navigation | everything |

The table is enforced by `ArchitectureTest`.

## Rules
- State flows down (`StateFlow`), actions go up (callbacks or `GameActions`). `ui` never sees the view model type.
- Only `GameController` changes the game; only `GameStore` changes history and the unfinished game.
- Chess rules live in `engine`, never in screens or the view model.
- A new message goes into `Protocol.kt` with a wire round-trip test. Both phones must update.
- A change in `game`, `net` or `match` comes with a two-phone test in `MatchTest`.
- Silence never ends a connection; only a broken link does.
- Spacing and corners come from `Tokens.kt`, colours from `Theme.kt`. No emoji as icons.
- No new third-party dependency, layer or navigation library without agreeing on it first.
