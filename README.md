# CraftKings — Minecraft Fabric 26.3 Sportsbook Mod

Build single bets and multi-leg parlays on real-life **NFL, NBA, MLB, and NHL** games directly inside Minecraft using **Copper, Iron, Gold, Emeralds, Diamonds, or Netherite** — powered out of the box by ESPN's live public scoreboard & DraftKings odds feed (zero API keys required).

## Features

- **CraftKings Smartphone (`craftkings:craftkings_phone`)**:
  - Craftable portable sportsbook (`_ I _` / `G E G` / `I R I` using Iron Ingots, Glass Panes, Redstone, and an Emerald).
  - Right-click anywhere to open the live **CraftKings Sportsbook GUI**.
- **CraftKings Betting Terminal (`craftkings:sportsbook_terminal`)**:
  - Craftable casino kiosk block (`I G I` / `G E G` / `I R I` using Iron Ingots, Gold Ingots, Emerald, and Redstone).
  - Right-click to open the custom **CraftKings Sportsbook GUI**.
- **Real-Time Sports & Odds (NFL, NBA, MLB, NHL)**:
  - Pulls upcoming games, live scores, final scores, and DraftKings/Vegas **Moneyline**, **Point Spread**, and **Over/Under Total** lines from ESPN's public endpoints.
  - Auto-refreshes every 3 minutes while players are online (or on demand with the **Refresh** button / `/craftkings refresh`).
- **Parlay Builder & Same-Material Payouts**:
  - Combine up to 10 legs across leagues into a single parlay with live American & decimal multiplier odds.
  - Bet **Copper, Iron, Gold, Emeralds, Diamonds, or Netherite** (both ingots/gems and 9× blocks are automatically counted, broken down with change when wagering, and compacted into blocks on large payouts).
- **Physical Bet Slips (`craftkings:bet_slip`)**:
  - Every wager prints an itemized physical Bet Slip with live leg status in its tooltip and an enchanted shimmer when it wins.
  - Backed by world-saved server ledger storage (`BetSlipStorage`) so slips cannot be duped.
  - Right-click a winning Bet Slip (or click **Claim Payout** in **My Bets**) for fireworks, particles, and your payout.
  - **Pre-Game Cancel & Refund (1:1)**: Before any game on a slip kicks off, **Shift + Right-Click** your Bet Slip (or click **Cancel & Refund** in **My Bets**) for a full 1:1 refund.
  - **Losing Slip Fizzle**: Busted slips automatically fizzle out of your inventory with Nether portal, witch potion, and smoke effects so dead slips never clutter your bags.

## Server Economy Config (`config/craftkings.json`)

Auto-generated on first boot and hot-reloadable via `/ck reload`. Payouts are floored (never rounded up) and require at least `+1` whole item of profit so 1-unit heavy-favorite bets can't be abused.

| Currency | Default Min Odds | Default Max Wager | Default Max Payout |
| :--- | :---: | :---: | :---: |
| Copper / Iron / Gold | None | 576 | 5,000 |
| Emerald | `-200` | 256 | 2,500 |
| Diamond | `-125` | 32 | 256 |
| Netherite | `+1000` | 4 | 64 |

Each currency also supports `"enabled": true/false` and `"minLegs"` in `config/craftkings.json`. Server limits are synced automatically to connecting clients.

## Commands

- `/craftkings` (or `/ck`) — Open the CraftKings Sportsbook UI
- `/craftkings refresh` — Force-refresh live ESPN lines and settle finished games
- `/craftkings slips` — View your active and settled slips in chat
- `/craftkings reload` *(OP)* — Reload `config/craftkings.json` live without restarting
- `/craftkings demo spawn` *(OP)* — Spawn 2 simulated games (`LAL @ BOS`, `KC @ BUF`) to test parlays immediately
- `/craftkings demo settle` *(OP)* — Settle the simulated games so you can immediately test winning & cashing out a physical Bet Slip
- `/craftkings demo clear` *(OP)* — Remove simulated demo games

## Building & Running

Requires **Java 25**, **Minecraft 26.3**, **Fabric Loader 0.20.1+**, and **Fabric API `0.169.0+26.3`**.

```bash
# Build the mod JAR (outputs to build/libs/craftkings-1.0.0.jar)
./gradlew build

# Launch a dev Minecraft 26.3 client with CraftKings loaded
./gradlew runClient
```

*(On macOS with Homebrew OpenJDK 25, prefix with `JAVA_HOME=$(brew --prefix openjdk@25)/libexec/openjdk.jdk/Contents/Home` if Java 25 is not already your default JDK.)*
