package dev.nihil.divineorder.domain;

/** Stable catalog identifiers. Effects are implemented separately. */
public enum ManifestationType {
    ELOAH_CROP_GROWTH("eloah_crop_growth", Divinity.ELOAH, Category.ENVIRONMENT),
    ELOAH_ANIMAL_RESTORATION("eloah_animal_restoration", Divinity.ELOAH, Category.ENTITY),
    PTAH_ASSISTED_COMPOST("ptah_assisted_compost", Divinity.PTAH, Category.ENVIRONMENT),
    PTAH_TOOL_REPAIR("ptah_tool_repair", Divinity.PTAH, Category.ENTITY),
    TET_COPPER_TRANSITION("tet_copper_transition", Divinity.TET, Category.ENVIRONMENT),
    TET_LAST_BREATH("tet_last_breath", Divinity.TET, Category.ENTITY),
    TYCHE_ORE_OPPORTUNITY("tyche_ore_opportunity", Divinity.TYCHE, Category.ENVIRONMENT),
    TYCHE_FISHING_LUCK("tyche_fishing_luck", Divinity.TYCHE, Category.ENTITY),
    ERIS_WEB_CLEARING("eris_web_clearing", Divinity.ERIS, Category.ENVIRONMENT),
    ERIS_HOSTILE_WEAKNESS("eris_hostile_weakness", Divinity.ERIS, Category.ENTITY),
    AETHON_CRYSTAL_TRANSITION("aethon_crystal_transition", Divinity.AETHON, Category.ENVIRONMENT),
    AETHON_FIRE_RELEASE("aethon_fire_release", Divinity.AETHON, Category.ENTITY);

    public enum Category { ENVIRONMENT, ENTITY }
    private final String id;
    private final Divinity divinity;
    private final Category category;
    ManifestationType(String id, Divinity divinity, Category category) {
        this.id = "nihil:" + id;
        this.divinity = divinity;
        this.category = category;
    }
    public String id() { return id; }
    public Divinity divinity() { return divinity; }
    public Category category() { return category; }
}
