# CraftKings — Live Minecraft Sportsbook

**CraftKings** brings a full-featured, real-time sportsbook to your Minecraft **Fabric 26.3** world or SMP server! Browse live upcoming **NFL, NBA, MLB, and NHL** games, build single bets or multi-leg parlays with real Vegas/DraftKings lines, and wager your hard-earned **Copper, Iron, Gold, Emeralds, Diamonds, or Netherite**.

> **100% In-Game Items Only:** CraftKings is purely a fictional Minecraft economy mod using vanilla metals and gems. There is **no real money, no microtransactions, no cryptocurrency, and no external accounts**.

---

## Features

### CraftKings Smartphone
- Craft a portable **CraftKings Smartphone** (`Iron Ingots`, `Glass Panes`, `Redstone`, and an `Emerald`) to carry the sportsbook in your pocket.
- **Right-click** the phone anywhere to open the live Sportsbook GUI.

### CraftKings Betting Terminal
- Craft and place a physical **CraftKings Betting Terminal** kiosk block (`Iron Ingots`, `Gold Ingots`, `Redstone`, and an `Emerald`) in your town hall, casino, or base.
- Right-click the terminal to open the sportsbook.

### Real-Time NFL, NBA, MLB & NHL Odds (Zero Setup)
- Automatically pulls upcoming schedules, live scores, final scores, and **Moneyline**, **Point Spread**, and **Over/Under Total** lines straight from ESPN's public scoreboard endpoints — **no API keys required**.
- Auto-refreshes every 3 minutes while players are online (or on demand via the **Refresh** button / `/ck refresh`).

### Multi-Leg Parlays & Physical Bet Slips
- Combine up to **10 legs** across leagues into a single parlay with live American & decimal multiplier odds.
- Every bet prints a physical **CraftKings Bet Slip** item showing every leg, odds, wager, and live status in its tooltip.
- **Anti-Dupe Ledger:** All slips are tracked server-side in world storage (`SavedData`), so duplicated slip items can never pay out twice.
- **Winning Slips:** Glow with an enchanted shimmer! Right-click the slip (or click **Claim Payout** in **My Bets**) for celebratory sounds, particles, and your same-material payout (large payouts automatically compact into Blocks + remainder ingots/gems).
- **Losing Slip Fizzle:** Busted slips automatically vanish from your inventory in a burst of Nether portal, witch potion, and smoke effects so dead slips never clutter your bags.
- **1:1 Pre-Game Cancel & Refund:** Changed your mind before kickoff? As long as none of the games on your slip have started, **Shift + Right-Click** your Bet Slip (or click **Cancel & Refund** in **My Bets**) for a full 1:1 refund.

---

## Server-Friendly Economy Controls (`config/craftkings.json`)

CraftKings is designed for multiplayer SMP servers without creating infinite-money exploits:
- Payouts are **floored** (never rounded up in the player's favor) and require at least `+1` real profit to place.
- Auto-generates `config/craftkings.json` on first boot (hot-reloadable live with `/ck reload`) with per-currency **min odds**, **min parlay legs**, **max wager**, **max payout**, and **enable/disable** toggles:

| Currency | Default Min Odds | Default Max Wager | Default Max Payout |
| :--- | :---: | :---: | :---: |
| **Copper / Iron / Gold** | None | 576 | 5,000 |
| **Emerald** | `-200` | 256 | 2,500 |
| **Diamond** | `-125` | 32 | 256 |
| **Netherite** | `+1000` | 4 | 64 |

Server rules are automatically synced to connecting players and displayed directly inside the Bet Slip UI.

---

## Commands

- `/craftkings` (or `/ck`) — Open the Sportsbook UI
- `/ck refresh` — Force-refresh live ESPN games and settle finished bets
- `/ck slips` — View your active and settled slips in chat
- `/ck reload` *(OP)* — Reload `config/craftkings.json` without restarting the server
- `/ck demo spawn` / `/ck demo settle` / `/ck demo clear` *(OP)* — Spawn and settle 2 simulated games to test parlays and payouts immediately

---

## Installation

1. Install **Minecraft 26.3** with **Fabric Loader 0.20.1+** and **Fabric API (`0.169.0+26.3` or newer)**.
2. Drop `craftkings-1.0.0.jar` into the `mods/` folder on **both the client and server**.

---

## Network & Privacy Disclosure

CraftKings makes read-only HTTP `GET` requests exclusively to ESPN's public scoreboard and event summary endpoints (`https://site.api.espn.com/apis/site/v2/sports/...`) to retrieve live sports schedules, betting lines, and final scores. **No player data, server info, or personal information is ever sent or collected.**

*Disclaimer: CraftKings is an unofficial fan/parody Minecraft mod and is not affiliated with, endorsed by, or sponsored by DraftKings, ESPN, the NFL, NBA, MLB, or NHL.*
