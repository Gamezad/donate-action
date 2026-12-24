# DonateAction

A Paper/Purpur Minecraft plugin (Java 21, Maven) created by [ColdGame](https://coldgame.ir) that connects to [Donofa](https://donofa.com) in real time via WebSocket and runs sequential in-game commands when paid donations meet or exceed configured thresholds.

## Features

- **Real-time Donofa WebSocket** (`wss://ws.donofa.com`, Laravel Reverb / Pusher protocol) using Java 21's built-in `HttpClient` WebSocket with automatic exponential-backoff reconnection.
- **Sequential delayed commands** using structured YAML objects (`command` + `delay-seconds`). Each step waits `delay-seconds` **after the previous step** finishes.
- **Live placeholders** evaluated at the moment each command executes:
  - `[player]` — target player name
  - `[pos]` — target player's live integer block position formatted as `x y z`
  - `[world]` — target player's current world name
  - `[donor]` — donor name (fallback: `Anonymous`)
  - `[amount]` — donation amount
  - `[currency]` — donation currency/type (e.g. `IRT`, `USD`)
  - `[message]` — donation message (sanitized)
- **Rule matching modes** (`match-mode`):
  - `highest` (default): only the highest rule with `min-amount <= donation amount` executes.
  - `all`: every rule with `min-amount <= donation amount` executes.
- **Paid-only filtering & deduplication** by donation ID with a configurable bounded LRU cache.
- **Offline queue**: if the target player is offline when a donation arrives, it is queued and executed automatically when they join.
- **Admin commands** with tab completion.

## Requirements

- Minecraft Paper or Purpur **1.21.x**
- **Java 21**

## Installation

1. Download `DonateAction-*.jar` from the latest GitHub Actions workflow artifact (or Releases), or build it locally with `mvn -B package`.
2. Place the JAR into your server's `plugins/` folder and start the server.
3. Edit `plugins/DonateAction/config.yml`:
   - Set `api-key` to your Donofa API key.
   - Set `target-player` to the Minecraft username who should receive donation actions.
   - Configure your `rules`.
4. Run `/donateaction reload`.

## Commands & Permissions

Permission: `donateaction.admin` (default: `op`)  
Alias: `/da`

| Command | Description |
| --- | --- |
| `/donateaction reload` | Reload `config.yml` and reconnect WebSocket if connection settings changed |
| `/donateaction status` | Show WebSocket connection state, target player status, rules, and queue count |
| `/donateaction test <amount> [player]` | Simulate a paid donation to test your rules |
| `/donateaction target <player>` | Update and save `target-player` in `config.yml` |

## Example Rule

```yaml
rules:
  medium_donation:
    min-amount: 50000
    currency: "IRT" # Optional per-rule override (defaults to global currency)
    commands:
      - command: "say [donor] just donated [amount] [currency]: [message]"
        delay-seconds: 0
      - command: "give [player] minecraft:diamond 3"
        delay-seconds: 0
      - command: "execute at [player] run summon minecraft:lightning_bolt [pos]"
        delay-seconds: 5
```

## Building Locally

```bash
mvn -B package
```

The compiled plugin JAR will be created at `target/DonateAction-1.0.0.jar`.

## GitHub Actions Build

Every push to `main`, pull request, and manual dispatch automatically runs `mvn -B package` on JDK 21 (Temurin) and uploads `target/DonateAction-*.jar` as a downloadable artifact named `DonateAction-JAR`. Pushing a tag matching `v*` (e.g. `v1.0.0`) also creates a GitHub Release with the JAR attached.

## Credits

- **Created by:** [ColdGame](https://coldgame.ir)
- **Donation platform:** [Donofa](https://donofa.com) ([API Docs](https://donofa.com/docs))

