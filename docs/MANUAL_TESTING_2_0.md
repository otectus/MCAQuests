# MCA: Quests 2.0.0 Manual Testing Procedures

Use these reproducible verification passes on singleplayer and dedicated multiplayer servers running **Minecraft `1.20.1` (`Forge 47.4.10+`)** or **Minecraft `1.21.1` (`NeoForge 21.1.268+`)** with **MCA Reborn `7.7.x`/`7.8.x`**.

---

## 1. Standalone MCA Reborn Verification (Zero Optional Mods)

1. Launch with **only** MCA Reborn + MCA: Quests installed.
2. Run `/mcaquests compat status` and verify:
   - `mca` reports bound (`FULL`).
   - `townstead`, `mcacrime`, `mcareputation`, `runicskills`, `immersive_crafting`, and `contract_only` SPI providers report `ABSENT` (plus `mcakingdoms` on Forge `1.20.1`) without log spam or stack traces.
3. Run `/mcaquests validate`: confirm `0` errors across all `275` bundled standalone/Townstead-gated definitions and all `24` circumstances / `16` profession categories / `24` story archetypes / `6` dialogue templates.
4. Spawn/locate an MCA village (`64+` bread in granary/storage vs empty food):
   - Test contradiction protection: standing near a well-fed village (`>= 64` food), run `/mcaquests circumstance spawn mcaquests:food_shortage 60` and confirm rejection by world contradiction rules.
   - Spawn a valid non-contradicting circumstance (`/mcaquests circumstance spawn mcaquests:resource_shortage 55`) and run `/mcaquests narrative reevaluate`.
   - Open the Quest Book -> **World & Opportunities** tab -> filter **Commissions** / **Settlement** / **Personal** / **Invitations** and verify matching opportunities render cleanly without revealing hidden future graph outcomes.

---

## 2. 4-Tab Quest Book UI, Branching Choices & Rumor Verification

1. Install sample datapacks from `datapack_samples/11_emergent_shortage_arc` and `datapack_samples/12_artisan_commissions` into `<world>/datapacks/` and run `/mcaquests reload`.
2. Accept the shortage arc opportunity (`shortage_arc:relief_dispatch`) from the **World & Opportunities** tab:
   - Verify `[IMPORTANT_ONLY]` / `[ALL]` toast display matches `[client] narrativeNotificationsMode` (`mcaquests-client.toml`).
   - Open Quest **Details** -> verify interactive **Narrative Decisions** buttons appear and send server-validated `C2SSelectQuestChoicePacket`.
   - Test an unavailable/locked choice and confirm helpful lock text without crash or client override.
3. Complete the quest and verify **World Chronicle** tab shows a `Confirmed` (`VERIFIED_FACT`) entry vs `Rumor` filtering, plus check `/mcaquests history list` and `/mcaquests npc profile <villager_uuid>`.
4. Switch GUI scale (1x..4x) across **Log**, **Opportunities**, **Journal**, and **Chronicle** tabs to verify scrollbars, clipped card wells, and button bounds never overlap.

---

## 3. Multiplayer Concurrency & Exploit Resistance

1. Connect **Player A** and **Player B** to a dedicated server:
   - Verify Player A and Player B can jointly join a `shared_cooperative` opportunity up to `maxCooperativeParticipants` (`4`), and a `5th` claim is cleanly refused.
   - Verify when Player A accepts one opportunity inside a shared `competing_group`, Player B attempting to claim a rival opportunity in that group sees an unavailable toast and cannot duplicate rewards.
   - Check reward idempotency: verify reload/relog mid-turnin or spamming completion packets never double-pays `mcaquests:professional_recognition`, `mcaquests:apprenticeship_grant`, or `mcaquests:currency`.
   - Check `/mcaquests project` updates across players >256 blocks apart vs nearby/participant players (verify no global stall).

---

## 4. Reload Drift, Repair & Optional Mod Removal

1. Hold an active branching quest, edit its datapack JSON to remove or shift a node, run `/mcaquests reload`, then run `/mcaquests graph inspect <player>` and `/mcaquests repair narrative`: confirm orphaned references clear safely without crashing or wiping valid quests.
2. Load an existing `1.9.3` world on `2.0.0`: verify existing quests, projects, situations, reputation, and titles continue untouched.
3. Add or remove optional mods (`Townstead`, `MCA: Crime`, `Runic Skills`, `Immersive Smithing`) across restarts: verify `ItemQualityRegistry` degrades cleanly to vanilla condition/enchantment checks and active optional quests pause safely rather than corrupting saves.
