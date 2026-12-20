# FAQ & Troubleshooting

Quick answers for common gameplay questions, villager quirks, map/Wayfinder issues, and datapack troubleshooting.

---

## Gameplay & Villager Questions

### Why does sneak-right-clicking a villager no longer open quests?
That old `1.0.0` shortcut was removed because intercepting sneak-right-click conflicted with MCA's own villager editor book, inventory/trading shortcuts, and third-party mods. Instead, right-click the villager normally and click the injected **Quests** button on MCA's interaction or dialogue screen.

### How do I hand in items for an item-delivery quest?
1. Return to the recipient, open **Quests**, and click **Deliver** (or **Deliver & complete**) on the quest card — or open MCA's **Gift** action while holding the requested items to hand them over one at a time.
2. Partial deliveries count immediately and are stored in a persistent server-side delivery ledger — even if you log out or bring the rest the next day.
3. Once the full amount is delivered, talk to the eligible villager and click **Complete** (unless you already clicked **Deliver & complete**).
4. **Fallback**: If a modpack disables MCA Gift hooking, server owners can temporarily set `legacyInteractDelivery = true` in `config/mcaquests-common.toml`.

### Why is a villager offering no quests or fewer than 3 quests?
Villagers only offer quests they currently pass conditions for. Common reasons include:
- The villager already has `1` active quest anchored (`maxActiveQuestsPerVillager = 1`), or you already reached `maxActiveQuestsPerPlayer = 10`.
- The quest is on cooldown or you previously declined it (`offerRefreshTicks = 24000`, `defaultQuestCooldownTicks = 24000`).
- All quests matching that profession are gated behind higher hearts, village reputation tiers, adult status, or a companion mod that isn't installed.
- If **MCA: Crime** is installed, guards (`responderRefusesWanted = true`) or all villagers (`allGiversRefuseWanted = true`) refuse Wanted players.

**How to check**: Stand within `10` blocks of the villager and run `/mcaquests debug villager` or `/mcaquests debug quest <id>` (requires OP level 2). Admins can force fresh rolls with `/mcaquests debug offers reroll`.

### My quest giver died or disappeared before I could turn in!
- By default (`failQuestIfGiverDies = false`), active quests stay alive instead of failing immediately.
- If `requireOriginalVillagerForTurnIn = true` and `allowTurnInToSameProfessionIfOriginalMissing = false`, no other villager can accept turn-in automatically unless an admin helps or changes config.
- **Admin recovery options**:
  - Enable `allowTurnInToSameProfessionIfOriginalMissing = true` in `mcaquests-common.toml`, OR
  - Rebind a quest destination using `/mcaquests quest repair <player> <instance> rebind <objective> here confirm`, OR
  - For an escort villager stuck in follow mode, run `/mcaquests escort release <targets>`.

### What does it mean when a quest says "rebasing needed" or rewards are "held"?
- **Definition drift**: If a pack update modified a quest's objectives after you accepted it, your progress is preserved safely until an admin previews and accepts the update with `/mcaquests quest rebase <player> <id>` (`confirm`).
- **Held delivery lock / reward failure**: If a reward threw an exception or a delivery transaction failed verification, MCA: Quests puts the copy or reward on hold (non-evicting queue) instead of wiping items/rewards. Admins can inspect with `/mcaquests rewards held <player>`, retry via `/mcaquests rewards retry <player> <n>` (returns `1` on confirmed payout or `0` on refusal / operator-review entries marked `UNCERTAIN_EXTERNAL` with localized guidance), dismiss via `/mcaquests rewards dismiss <player> <n>`, or release locks via `/mcaquests quest release <player> <id> confirm`.

---

## Wayfinder, Maps & Compat Issues

### I don't see Wayfinder 3D markers or my map pins on JourneyMap / Xaero / Map Atlases
1. Verify your quest is actually **tracked** (pin/track it in the Quest Log — bind **Open Quest Log** in Controls; `J` toggles the HUD tracker — or set `mapWaypointsFollowedOnly = false` in `mcaquests-client.toml` if you want all active quests on your map).
2. Confirm `showQuestMarker = true` (Wayfinder 3D markers) and `mapWaypoints = true` + the specific mod toggle (`journeyMapWaypoints`, `xaeroWaypoints`, `mapAtlasesWaypoints`) are enabled in `config/mcaquests-client.toml`.
3. For **Map Atlases**: pins may be hidden by `mapAtlasesCoverage = "EXPLORED_PIXELS"` (only drawn chunks show pins) or `mapAtlasesSlicePolicy = "STRICT_SLICE"` (pins above/below your Y-level tolerance hide).
4. Run `/mcaquestsclient waypoints status` and `/mcaquestsclient waypoints probe` in-game to confirm live map backend binding, or `/mcaquests debug guidance` to see what destination Wayfinder has resolved so far.

### Why didn't Townstead / Capitals / Bountiful / Ice and Fire quests load?
Optional compatibility packs only activate when **both** the host mod is loaded **and** its toggle in `config/mcaquests-common.toml` is `true` (`bountiful.mode` not `OFF`, `enableDefaultQuestPack = true`, etc.). Run `/mcaquests compat status` and `/mcaquests validate` to confirm which optional packs loaded and why any were skipped.

### Why did `/mcaquests circumstance spawn` refuse my generated circumstance or why am I kicked on join?
- **Authoritative world-state contradiction checks (`CircumstanceManager.ContradictionEvaluator`):** `GENERATED_NARRATIVE` settlement circumstances check live world state before opening — for instance rejecting `"food_shortage"` / `"failed_harvest"` / `"surplus_food"` style food shortages when `McaCompat.getVillageFoodCount` already reports `>= 64`, rejecting raid circumstances when no raid is active nearby, or honoring a `WorldCircumstanceContributor` veto.
- **Protocol `"25"` mismatch:** Both `1.20.1` Forge `2.0.3` and `1.21.1` NeoForge `2.0.3` use network protocol `"25"` (upgraded from `"24"` in `2.0.2` and `"21"` in `1.9.x`). Update both client and server to `2.0.3` so handshake succeeds cleanly.

### How do the 4 Quest Book tabs, `NarrativeToast`, and `J` keybind work?
- **4 Quest Book tabs:** Opening your Quest Book exposes **Log**, **World & Opportunities** (emergent circumstances and claimable opportunities), **Journal** (reputation, earned titles, completed quests), and **World Chronicle** (confirmed facts vs. rumors).
- **Narrative notifications:** Use `[client] narrativeNotificationsMode` (`ALL`, `IMPORTANT_ONLY` default, or `OFF`) in `config/mcaquests-client.toml` to tune `NarrativeToast` popups for opportunity claims and choice outcomes.
- **Default `J` keybind conflict:** Both **MCA: Quests** (`key.mcaquests.toggle_hud` HUD tracker toggle) and **MCA: Conversations `2.0.0+`** (`key.mcaconversations.open_journal`) bind **`J`** by default. Rebind either key in Options → Controls → Key Binds if both mods are installed.

---

## Configuration & Server Setup

### I edited `mcaquests-common.toml` or put it in `defaultconfigs/`, why didn't it apply?
- **Not a `SERVER` config**: MCA: Quests uses a `COMMON` spec at `config/mcaquests-common.toml` — Minecraft/Forge does **not** copy `defaultconfigs/mcaquests-common.toml` into saves. Edit or ship `config/mcaquests-common.toml` directly.
- **`/reload` does not reload TOMLs**: `/reload` reloads datapack JSON definitions only. Restart the client/server to apply changes in `config/mcaquests-common.toml`. (Changes to `config/mcaquests-client.toml` hot-reload on save.)

### My quest objectives don't work with Townstead Village Storage
`townstead_village_storage` is **not** an implemented objective or delivery type in MCA: Quests. Use standard `mcaquests:item_delivery` / `deliver_to_villager`, `townstead_stock`, or `mcaquests:donate_item` (for projects) instead.

---

## Bug-Report Checklist

When reporting an issue or unexpected quest behavior, include:

1. **Versions**: Minecraft version, mod loader (Forge / NeoForge / Fabric) + loader version, MCA: Quests version, and MCA Reborn version.
2. **Relevant compat mods**: Versions of Townstead, MCA Capitals, Bountiful, Ice and Fire, FTB Quests, JourneyMap, Xaero, or Map Atlases if installed.
3. **Diagnostic output**:
   - Output of `/mcaquests compat status`
   - Output of `/mcaquests debug hooks` (for MCA, Bountiful, or Map Atlases hook/mixin issues)
   - Output of `/mcaquests validate`
   - Output of `/mcaquests debug quest <id>` (standing near the villager) or `/mcaquests debug active <player>`
   - Output of `/mcaquestsclient waypoints status` (for map/Wayfinder bugs)
4. **Logs**: Your `logs/latest.log` (turning on `debugLogging = true` in `config/mcaquests-common.toml` if reproducing an offer or delivery issue).
