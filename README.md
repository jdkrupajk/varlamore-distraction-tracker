# Varlamore Distraction Tracker

A RuneLite plugin that remembers **when the urchin distraction last fired on every world you visit**,
so you can hop to one that is about to fire instead of standing around waiting.

## Why this exists

Pickpocketing wealthy citizens in Civitas illa Fortis is gated by a distraction that fires every
**84–99 seconds** and gives 100% success with auto-pickpocket for about 20 seconds. The wiki's
[Stealing valuables](https://oldschool.runescape.wiki/w/Stealing_valuables) page is explicit about
what happens if you turn up late:

> "If the player is not present to notice an urchin begin a distraction (for example, due to world
> hopping), they will auto-pickpocket at a much slower rate for approximately 15 seconds, receiving
> the chat message *Your hands are sweaty and keep dropping the items in the Citizen's pockets.*"

So hopping **into** a running distraction is worthless. The only winning move is to arrive on a world
shortly **before** its next one fires — which means knowing each world's phase. Existing Varlamore
thieving plugins time a single world and reset when you leave it. This one keeps every world you have
seen recently, side by side.

## What it does

A sidebar listing each tracked world, most urgent first, counting up from its last distraction:

| Elapsed | Colour | Shows | Meaning |
|---|---|---|---|
| 0–23s | Green | `12s left` | The distraction is running — stay put and pickpocket |
| 24–69s | White | `45s` | Plenty of time; safe to be elsewhere |
| 70–89s | Orange | `75s` | The window is opening — go now |
| 90–99s | Red | `93s` | Firing now, or already fired |
| past 99s | Gray | `99+` | Missed it; phase unknown until re-observed |
| past 120s | — | — | Dropped from the list |

Every threshold and colour is configurable. Click a row to hop to that world. The world you are
standing on is pinned to the top and marked `(current)`.

**The green band counts down; every other band counts up.** That asymmetry is deliberate: a
distraction ends a fixed interval after it starts, so the time left in it can be stated exactly,
while the *next* one is random across 84–99s and could only ever be guessed. Showing both as the
same kind of number would imply a precision the other bands do not have.

Optionally, a notification when a world you are *not* on crosses into the orange band. **Off by
default** — the plugin sends no notifications at all unless you turn it on, and it fires once on the
crossing rather than repeatedly.

The timer freezes rather than rolling over because a distraction you did not witness restarts the
cycle at an unknown instant — past that point the count genuinely tells you nothing, and pretending
otherwise would be worse than showing nothing.

There is also an optional in-game overlay, **off by default** so it does not draw a second timer on
top of other Varlamore thieving plugins.

## How a world gets timed

| Signal | Precision |
|---|---|
| The chat message as a distraction begins | Exact |
| Watching a citizen become distracted while you were already watching it | Exact |
| Watching a distraction end (start is worked backwards from its length) | ~2s, shown as `~` |
| A citizen already distracted when you arrive | ~12s, shown as `~` |
| The "hands are sweaty" message | ~12s, shown as `~` |

Estimates are always replaced by a real observation of the same distraction. They exist so that a
badly timed hop still teaches you something about the world you landed on. Turn them off with
*Estimate missed distractions*.

## Sharing (optional, off by default)

Tick **Share distraction timings** and the plugin pools timings with other players running it, so the
list can include worlds you have not personally visited. It sends **only the world number** of a
distraction you saw — never anything about you or any other player.

The service is at [`../varlamore-distraction-service`](../varlamore-distraction-service): a single
Cloudflare Durable Object holding an in-memory map that expires after two minutes. There is no
database and nothing is persisted. See its README for the contract and the abuse handling.

Note that a shared datum dies in under 99 seconds, so the board only ever shows worlds someone is
standing in the bazaar on **right now**. Its usefulness scales with concurrent users, not installs.

## Requirements

50 Thieving and Children of the Sun, per the wiki — the plugin itself has no requirements, but there
is nothing to track without them.

## Building

```bash
./gradlew test
```

Java 11, Gradle wrapper included. To try it in a client, from the parent folder:

```bash
install-plugin.cmd varlamore-distraction-tracker
```

then start **RuneLite (Dev)**. Sideloading does not work through the Jagex Launcher — developer mode
is forced off there, silently.

## Limits worth knowing

- You can only time a world while standing in the bazaar on it, so the list fills one world per visit.
- About 20 seconds of reward per ~91.5 second cycle, and a world goes blind the moment you leave it.
  A well-phased three or four world rotation is the realistic ceiling; this improves uptime, it does
  not make distractions continuous.
- Because the interval is random within 84–99s, a world showing 85s **may already have fired**. The
  red band is a warning, not a promise.
