# Sample 11: Emergent Grain Shortage Arc (MCA: Quests 2.0.0)

Demonstrates a complete emergent multi-role story arc in `shortage_arc`:

1. **`circumstances/granary_blight.json`** defines a persistent settlement circumstance with escalation rules from stage 1 to stage 2 and reality checks (`contradiction_checks: ["surplus_food"]`).
2. **`story_archetypes/granary_relief_arc.json`** links the circumstance to competing/cooperative player opportunities plus an `autonomous_resolution` fallback if NPCs resolve it themselves.
3. **`quests/emergency_grain_shipment.json`** embeds a full 2.0.0 `"narrative"` block with a DAG `"graph"` supporting parallel/sequential stages, interactive player choices (`negotiate_surplus` with skill check, `donate_harvest`), dynamic objective substitution if the crisis escalates, negotiated/partial/full outcomes, and a delayed narrative consequence.
4. **`narrative_dialogue/shortage_rumors.json`** provides role- and knowledge-scoped dialogue templates (`direct_witness`, `settlement_resident`, `rumor_hearsay`).
5. **`assets/shortage_arc/lang/en_us.json`** provides localizable strings (copy pack to `resourcepacks/` to load `assets/` in-game).
