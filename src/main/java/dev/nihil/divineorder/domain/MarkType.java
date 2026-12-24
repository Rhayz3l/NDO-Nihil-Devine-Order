package dev.nihil.divineorder.domain;

/** Stable catalog of blessings and curses. The platform decides how each one acts on Minecraft. */
public enum MarkType {
    BLESSING_ELOAH("blessing_eloah", Divinity.ELOAH, Kind.BLESSING),
    BLESSING_PTAH("blessing_ptah", Divinity.PTAH, Kind.BLESSING),
    BLESSING_TET("blessing_tet", Divinity.TET, Kind.BLESSING),
    BLESSING_TYCHE("blessing_tyche", Divinity.TYCHE, Kind.BLESSING),
    BLESSING_ERIS("blessing_eris", Divinity.ERIS, Kind.BLESSING),
    BLESSING_AETHON("blessing_aethon", Divinity.AETHON, Kind.BLESSING),
    CURSE_ELOAH("curse_eloah", Divinity.ELOAH, Kind.CURSE),
    CURSE_PTAH("curse_ptah", Divinity.PTAH, Kind.CURSE),
    CURSE_TET("curse_tet", Divinity.TET, Kind.CURSE),
    CURSE_TYCHE("curse_tyche", Divinity.TYCHE, Kind.CURSE),
    CURSE_ERIS("curse_eris", Divinity.ERIS, Kind.CURSE),
    CURSE_AETHON("curse_aethon", Divinity.AETHON, Kind.CURSE);

    public enum Kind { BLESSING, CURSE }
    private final String path;
    private final Divinity divinity;
    private final Kind kind;
    MarkType(String path, Divinity divinity, Kind kind) { this.path = path; this.divinity = divinity; this.kind = kind; }
    public String id() { return "nihil:" + path; }
    public String path() { return path; }
    public Divinity divinity() { return divinity; }
    public Kind kind() { return kind; }
    public static MarkType of(Kind kind, Divinity divinity) {
        for (var type : values()) if (type.kind == kind && type.divinity == divinity) return type;
        throw new IllegalArgumentException("Unknown mark");
    }
    public static MarkType byId(String id) {
        for (var type : values()) if (type.id().equals(id)) return type;
        throw new IllegalArgumentException("Unknown mark: " + id);
    }
}
