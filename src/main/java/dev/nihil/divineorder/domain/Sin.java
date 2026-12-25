package dev.nihil.divineorder.domain;

/**
 * One of the seven sins that a Sin-bearer can carry. The identifiers are the conventional names of the seven deadly
 * sins, used as stable technical ids; no further narrative definition is attached to them here.
 */
public enum Sin {
    PRIDE("pride", "Pride"),
    GREED("greed", "Greed"),
    LUST("lust", "Lust"),
    ENVY("envy", "Envy"),
    GLUTTONY("gluttony", "Gluttony"),
    WRATH("wrath", "Wrath"),
    SLOTH("sloth", "Sloth");

    public final String id, title;
    Sin(String id, String title) { this.id = id; this.title = title; }

    public static Sin byId(String id) {
        for (var sin : values()) if (sin.id.equals(id)) return sin;
        throw new IllegalArgumentException("Unknown sin: " + id);
    }
}
