# Sample 12: Artisan Commissions (MCA: Quests 2.0.0)

Demonstrates non-combat professional questing and item-quality inspection:

1. **`profession_categories/master_smith.json`** registers a custom specialist blacksmith category linking vanilla weaponsmith/armorer/toolsmith villagers and smithing skills.
2. **`story_archetypes/guild_masterwork_commission.json`** generates informal or commission-channel craftsmanship contracts driven by smith ambition/professional need.
3. **`quests/masterwork_blade_order.json`** combines `mcaquests:profession_commission` (with `min_condition: 0.9` fallback plus optional quality/maker checks when Immersive Smithing / Lorecraft / Runic Skills is present) and `mcaquests:negotiate_agreement`, awarding `mcaquests:professional_recognition`, `mcaquests:apprenticeship_grant`, and `mcaquests:trade_agreement`.
4. **`assets/artisan_commissions/lang/en_us.json`** supplies localizable strings.
