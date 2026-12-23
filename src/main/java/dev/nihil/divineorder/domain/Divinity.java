package dev.nihil.divineorder.domain;

public enum Divinity {
    ELOAH("Eloah", "Life", "Seed", "male", "he/him", 0x398CE8, 0x398CE8),
    PTAH("Ptah", "Work", "Anvil", "male", "he/him", 0x90949C, 0x90949C),
    TET("Tet", "Destiny", null, "femboy", "it/its", 0xEF80B5, 0xEF80B5),
    TYCHE("Tyche", "Fortune", "Emerald", "female", "she/her", 0x36B866, 0x36B866),
    ERIS("Eris", "Conflict", "Shield", "female", "she/her", 0xDB4248, 0xDB4248),
    AETHON("Aethon", null, "Droplet", "androgynous", "it/its", 0x8946C4, 0x18131F);

    public final String title, principle, symbol, identity, pronouns;
    public final int color, secondaryColor;
    Divinity(String title, String principle, String symbol, String identity, String pronouns, int color, int secondaryColor) {
        this.title = title; this.principle = principle; this.symbol = symbol;
        this.identity = identity; this.pronouns = pronouns; this.color = color; this.secondaryColor = secondaryColor;
    }
}
