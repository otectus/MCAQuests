# MCA: Quests documentation

MCA: Quests is a server-authoritative, datapack-driven quest, village project, emergent narrative, reputation, and Wayfinder guidance add-on for **Minecraft Comes Alive: Reborn**.

## For players

Read **Getting Started** first to install and run your first quest; the remaining guides stand on their own.

| Page | What it covers |
|---|---|
| [Getting Started](GETTING_STARTED.md) | Overview, supported Minecraft versions and loaders (`2.0.3` on Forge `1.20.1` & NeoForge `1.21.1`), dependencies, 4-tab Quest Book, keybinds, and your first 10 minutes |
| [Quests, Boards & Delivery](QUESTS_AND_DELIVERY.md) | Offer sessions, `2.0.0` Dynamic Opportunities, branching DAG choices, new objectives, chains, deadlines, and Gift/Deliver rules |
| [Wayfinder, Tracker & Maps](WAYFINDER_AND_MAPS.md) | Auto/Following/Off guidance, Task Details, Ask a Villager, Action Lens, HUD tracker, world markers, and JourneyMap, Xaero, or Map Atlases pins |
| [Villages, Projects & Progression](LIVING_VILLAGE_AND_PROGRESSION.md) | Shared Village Projects, Situations, `2.0.0` World Affairs & Chronicle, Reputation tiers, titles, hearts pacing, and currencies |
| [FAQ & Troubleshooting](FAQ.md) | Common player questions, contradiction checks, Protocol `26`, `J` keybind conflict, delivery/marker troubleshooting, and bug-report checklist |

## For server owners, pack makers, and mod developers

| Page | What it covers |
|---|---|
| [Commands](COMMANDS.md) | Every `/mcaquests` operator command (including `/mcaquests narrative` & `repair`) and `/mcaquestsclient` diagnostic command |
| [Configuration](CONFIGURATION.md) | File locations, reload timing, exact TOML table paths, and every setting in `mcaquests-common.toml` (`[narrative]`) and `mcaquests-client.toml` |
| [Compatibility](COMPATIBILITY.md) | Integrations with Townstead, Capitals, Bountiful, Ice & Fire, FTB Quests, Reputation, Crime, Conversations, Kingdoms, Runic/Immersive bridges, maps, and currencies |
| [Pack Authors](PACK_AUTHORS.md) | Datapack and resource-pack structure, `pack_format` (`48` data / `34` resource on `1.21.1`), inline JSON examples, type tables, bundled counts, and schemas |
| [Ports & Migration](PORTS_AND_MIGRATION.md) | Feature differences across Forge `1.20.1` (`2.0.3`), NeoForge `1.21.1` (`2.0.3`), Fabric `1.20.1`, and Fabric `26.2`, plus cross-loader migration |
| [Architecture (2.0.3)](ARCHITECTURE_2_0.md) | Emergent narrative topology, data ownership boundaries, persistence layout, tick budgets, and Protocol `25` syncing |
| [Circumstances & Narrative](CIRCUMSTANCES_AND_NARRATIVE.md) | Persistent circumstances, contradiction protection, 13-axis narrative weighting, branching DAGs, NPC autonomy, and scoped rumors |
| [Integration API](INTEGRATION_API.md) | `NarrativeApi`, `16` `IntegrationContracts` SPIs, Forge/NeoForge domain events, `ExternalContractApi`, and `McaQuestsClientApi` |
| [Events & Consequences](EVENT_AND_CONSEQUENCE_CONTRACTS.md) | Versioned narrative events, anti-loop/backpressure guarantees, and immediate/delayed consequence contracts |
| [Migration (2.0.3)](MIGRATION_2_0.md) | Upgrading `1.9.x`–`2.0.2` saves, `PlayerQuestData` v3, `ForgeCaps` → `neoforge:attachments`, rollback procedure, optional mod removal, and datapacks |
