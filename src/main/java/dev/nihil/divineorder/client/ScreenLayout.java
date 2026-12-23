package dev.nihil.divineorder.client;

/** Pixel layout in GUI-scaled coordinates. */
public record ScreenLayout(int width, int height, int left, int top, int rows) {
    public static ScreenLayout fit(int screenWidth, int screenHeight) {
        int w = Math.max(1, Math.min(420, screenWidth - 12));
        int h = Math.max(1, Math.min(320, screenHeight - 12));
        int rows = Math.min(6, Math.max(1, (h - 48 - 28) / 22));
        if (rows < 6) rows = Math.min(6, Math.max(1, (h - 48 - 48) / 22));
        return new ScreenLayout(w, h, (screenWidth - w) / 2, (screenHeight - h) / 2, rows);
    }
    public boolean paged() { return rows < 6; }
    public int pages() { return (6 + rows - 1) / rows; }
    public int rowY(int index) { return top + 48 + index * 22; }
    public int footerY() { return top + height - 24; }
    public int navigationY() { return top + height - 46; }
}
