package org.homebrew;

import java.awt.Component;
import java.awt.Graphics;
import java.awt.Image;
import java.awt.image.ImageObserver;
import java.awt.image.ImageProducer;
import java.awt.image.PixelGrabber;

public final class BdFont {
    private static final String[] ROWS = {
        "ABCDEFGHIJKLMNOPQRSTUVWYXZ",
        "abcdefghijklmnopqrstuvyxwz",
        "~!?<>.,;:\"=+-_@#$%^&*()",
        "1234567890"
    };
    private static final int[][] ROW_Y = {
        {2, 46}, {50, 93}, {97, 141}, {145, 188}
    };

    private final Image sheet;
    private final int sheetW;
    private final int sheetH;
    private final int[][] x1 = new int[4][];
    private final int[][] x2 = new int[4][];

    public BdFont(Image sheet, Component observer) {
        this.sheet = sheet;
        int w = (sheet != null) ? sheet.getWidth(observer) : -1;
        int h = (sheet != null) ? sheet.getHeight(observer) : -1;
        this.sheetW = w;
        this.sheetH = h;
        if (sheet == null || w <= 0 || h <= 0) return;

        ImageProducer producer = sheet.getSource();
        if (producer == null) return;

        int[] px = new int[w * h];
        PixelGrabber pg = new PixelGrabber(producer, 0, 0, w, h, px, 0, w);
        try {
            if (!pg.grabPixels() && (pg.getStatus() & ImageObserver.ALLBITS) == 0) return;
        } catch (InterruptedException e) {
            return;
        }

        for (int r = 0; r < 4; r++) {
            int y1 = Math.max(0, Math.min(h, ROW_Y[r][0]));
            int y2 = Math.max(y1, Math.min(h, ROW_Y[r][1]));
            scanRowAdaptive(px, w, r, y1, y2, ROWS[r].length());
        }
    }

    private void scanRowAdaptive(int[] px, int w, int row, int y1, int y2, int expectedCount) {
        boolean[] colHasInk = new boolean[w];
        for (int x = 0; x < w; x++) {
            for (int y = y1; y < y2; y++) {
                int alpha = (px[y * w + x] >>> 24) & 0xFF;
                if (alpha > 90) {
                    colHasInk[x] = true;
                    break;
                }
            }
        }

        int[] bestStarts = null;
        int[] bestEnds = null;
        int bestDiff = 9999;
        int bestFound = 0;

        for (int minGap = 1; minGap <= 6; minGap++) {
            int[] starts = new int[w];
            int[] ends = new int[w];
            int found = 0;
            boolean inGlyph = false;
            int glyphStart = 0;
            int gapRun = 0;

            for (int x = 0; x < w; x++) {
                if (colHasInk[x]) {
                    if (!inGlyph) {
                        inGlyph = true;
                        glyphStart = x;
                    }
                    gapRun = 0;
                } else if (inGlyph) {
                    gapRun++;
                    if (gapRun >= minGap) {
                        starts[found] = glyphStart;
                        ends[found] = x - gapRun + 1;
                        found++;
                        inGlyph = false;
                        gapRun = 0;
                    }
                }
            }
            if (inGlyph) {
                starts[found] = glyphStart;
                ends[found] = w;
                found++;
            }

            int diff = Math.abs(found - expectedCount);
            if (diff < bestDiff) {
                bestDiff = diff;
                bestFound = found;
                bestStarts = starts;
                bestEnds = ends;
            }
            if (found == expectedCount) {
                break;
            }
        }

        x1[row] = new int[expectedCount];
        x2[row] = new int[expectedCount];
        int copyCount = Math.min(bestFound, expectedCount);
        if (copyCount > 0) {
            System.arraycopy(bestStarts, 0, x1[row], 0, copyCount);
            System.arraycopy(bestEnds, 0, x2[row], 0, copyCount);
        }

        applyManualOverrides(row);
    }

    private void setGlyphBounds(int row, char ch, int leftX, int rightX) {
        int idx = ROWS[row].indexOf(ch);
        if (idx >= 0 && idx < x1[row].length) {
            x1[row][idx] = leftX;
            x2[row][idx] = rightX;
        }
    }

    private void applyManualOverrides(int row) {
        if (row == 0) {
            // Optional: remove the leading // and plug in Paint.NET leftX and leftX + width
            // setGlyphBounds(0, 'W', 610, 646);
            // setGlyphBounds(0, 'X', 647, 675);
            // setGlyphBounds(0, 'Y', 676, 704);
            // setGlyphBounds(0, 'Z', 705, 735);
        }
    }


    public void drawString(Graphics g, String text, int destX, int destY, int spacing, ImageObserver obs) {
        drawStringScaled(g, text, destX, destY, spacing, -1, obs);
    }

    public void drawStringScaled(Graphics g, String text, int destX, int destY, int spacing, int targetHeight, ImageObserver obs) {
        if (sheet == null || text == null || sheetW <= 0 || sheetH <= 0) return;
        int cx = destX;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == ' ') {
                cx += (targetHeight > 0) ? Math.max(6, (14 * targetHeight) / 48) : 14;
                continue;
            }
            int row = -1, idx = -1;
            for (int r = 0; r < 4; r++) {
                idx = ROWS[r].indexOf(ch);
                if (idx != -1) { row = r; break; }
            }
            if (row == -1 || x1[row] == null || idx >= x1[row].length) continue;

            int sx1 = x1[row][idx];
            int sx2 = x2[row][idx];
            int sy1 = Math.max(0, Math.min(sheetH, ROW_Y[row][0]));
            int sy2 = Math.max(sy1, Math.min(sheetH, ROW_Y[row][1]));
            int cw = sx2 - sx1;
            int sh = sy2 - sy1;
            if (cw <= 0 || sh <= 0) continue;

            int dh = (targetHeight > 0) ? targetHeight : sh;
            int dw = (targetHeight > 0) ? Math.max(1, (cw * targetHeight) / sh) : cw;

            g.drawImage(sheet, cx, destY, cx + dw, destY + dh, sx1, sy1, sx2, sy2, obs);
            int adv = (targetHeight > 0) ? Math.max(1, (spacing * targetHeight) / sh) : spacing;
            cx += dw + adv;
        }
    }
}
