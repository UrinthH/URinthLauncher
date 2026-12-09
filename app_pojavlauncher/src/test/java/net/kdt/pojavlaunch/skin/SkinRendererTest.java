package net.kdt.pojavlaunch.skin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class SkinRendererTest {
    private static final int W = 160, H = 200;
    private static final int RED = 0xFFFF0000, GREEN = 0xFF00FF00, BLUE = 0xFF0000FF, YELLOW = 0xFFFFFF00,
            MAGENTA = 0xFFFF00FF, CYAN = 0xFF00FFFF, ORANGE = 0xFFFF8000, WHITE = 0xFFFFFFFF, PINK = 0xFFFF0080;

    private static final String[] NAMES = {"RED", "GREEN", "BLUE", "YELLOW", "MAGENTA", "CYAN", "ORANGE", "WHITE", "PINK"};
    private static final int[] COLOURS = {RED, GREEN, BLUE, YELLOW, MAGENTA, CYAN, ORANGE, WHITE, PINK};

    private final SkinRenderer renderer = new SkinRenderer();
    private int[] out;
    private SkinModel model;
    private float lift;

    private static void fill(int[] px, int x, int y, int w, int h, int colour) {
        for (int j = y; j < y + h; j++) for (int i = x; i < x + w; i++) px[j * 64 + i] = colour;
    }

    /** A skin whose base layer is painted in recognisable colours. The second layer is empty. */
    private static int[] markers() {
        int[] px = new int[64 * 64];
        fill(px, 8, 8, 4, 8, RED);        // head front, the half on the viewer's left
        fill(px, 12, 8, 4, 8, BLUE);      // head front, the other half
        fill(px, 24, 8, 8, 8, WHITE);     // head back
        fill(px, 20, 20, 8, 12, GREEN);   // body front
        fill(px, 32, 20, 8, 12, PINK);    // body back
        fill(px, 44, 20, 4, 12, YELLOW);  // right arm front
        fill(px, 36, 52, 4, 12, MAGENTA); // left arm front
        fill(px, 4, 20, 4, 12, CYAN);     // right leg front
        fill(px, 20, 52, 4, 12, ORANGE);  // left leg front
        fill(px, 0, 8, 4, 8, GREEN);      // head, the player's right side: the back half of it
        fill(px, 4, 8, 4, 8, YELLOW);     // and the front half
        return px;
    }

    private void render(int[] px, int th, float yaw, float pitch, float swing) {
        model = SkinModel.of(SkinTexture.of(px, 64, th));
        out = new int[W * H];
        renderer.render(model, px, 64, th, yaw, pitch, swing, lift, out, new float[W * H], W, H);
    }

    private int at(float x, float y, float z) {
        float[] p = new float[2];
        renderer.project(model, x, y, z, lift, p);
        return out[Math.round(p[1] - 0.5f) * W + Math.round(p[0] - 0.5f)];
    }

    /** The palette colour this pixel is closest to once the light and shade are divided out. */
    private static String name(int argb) {
        int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        int max = Math.max(r, Math.max(g, b));
        if (max < 30) return "DARK";
        r = r * 255 / max;
        g = g * 255 / max;
        b = b * 255 / max;
        String best = "?";
        int bestDistance = Integer.MAX_VALUE;
        for (int i = 0; i < COLOURS.length; i++) {
            int dr = r - (COLOURS[i] >> 16 & 255), dg = g - (COLOURS[i] >> 8 & 255), db = b - (COLOURS[i] & 255);
            int d = dr * dr + dg * dg + db * db;
            if (d < bestDistance) {
                bestDistance = d;
                best = NAMES[i];
            }
        }
        return best;
    }

    @Test
    public void theFrontShowsTheFrontOfEveryPartTheRightWayRound() {
        render(markers(), 64, 0, 0, 0);
        assertEquals("head, viewer's left half", "RED", name(at(-2, 28, 4)));
        assertEquals("head, viewer's right half", "BLUE", name(at(2, 28, 4)));
        assertEquals("body", "GREEN", name(at(0, 18, 2)));
        assertEquals("right arm is on the viewer's left", "YELLOW", name(at(-6, 18, 2)));
        assertEquals("left arm is on the viewer's right", "MAGENTA", name(at(6, 18, 2)));
        assertEquals("right leg", "CYAN", name(at(-2, 6, 2)));
        assertEquals("left leg", "ORANGE", name(at(2, 6, 2)));
    }

    @Test
    public void turningAroundShowsTheBack() {
        render(markers(), 64, 180, 0, 0);
        assertEquals("head back", "WHITE", name(at(0, 28, -4)));
        assertEquals("body back", "PINK", name(at(0, 18, -2)));
    }

    @Test
    public void theSideReadsFromTheBackToTheFront() {
        render(markers(), 64, 90, 0, 0); // looking at the player's right side
        assertEquals("back half of the head", "GREEN", name(at(-4, 28, -2)));
        assertEquals("front half of the head", "YELLOW", name(at(-4, 28, 2)));
    }

    @Test
    public void facesLookingAwayAreNotDrawn() {
        render(markers(), 64, 0, 0, 0);
        assertNotEquals("PINK", name(at(0, 18, 2)));
        assertNotEquals("WHITE", name(at(0, 28, 4)));
    }

    @Test
    public void theSecondLayerCoversTheFirstWhereItHasPixels() {
        int[] px = markers();
        fill(px, 40, 8, 4, 8, 0xFF000000); // hat front, the viewer's left half; the other half stays empty
        render(px, 64, 0, 0, 0);
        assertEquals("DARK", name(at(-2, 28, 4.5f)));
        assertEquals("BLUE", name(at(2, 28, 4.5f)));
    }

    @Test
    public void aHalfTransparentLayerBlendsWithTheOneBelow() {
        int[] px = markers();
        fill(px, 40, 8, 8, 8, 0x80FFFFFF); // hat front: half-transparent white over the red and blue
        render(px, 64, 0, 0, 0);
        int p = at(-2, 28, 4.5f);
        assertEquals(255, p >>> 24);
        int g = p >> 8 & 255;
        assertTrue("white mixed into red should lift the green channel, got " + g, g > 60 && g < 220);
        assertTrue((p >> 16 & 255) > (p & 255));
    }

    @Test
    public void whatNothingCoversStaysTransparent() {
        render(markers(), 64, 0, 0, 0);
        assertEquals(0, out[0] >>> 24);
        assertEquals(0, out[W * H - 1] >>> 24);
    }

    @Test
    public void swingMovesTheLimbsButNotTheBody() {
        render(markers(), 64, 0, 0, 0);
        int[] still = out.clone();
        render(markers(), 64, 0, 0, 30);
        int bodyIndex = Math.round(projectY(0, 18, 2)) * W + Math.round(projectX(0, 18, 2));
        assertEquals(still[bodyIndex], out[bodyIndex]);
        assertTrue("the picture should change when the limbs swing", !Arrays.equals(still, out));
    }

    private float projectX(float x, float y, float z) {
        float[] p = new float[2];
        renderer.project(model, x, y, z, lift, p);
        return p[0] - 0.5f;
    }

    private float projectY(float x, float y, float z) {
        float[] p = new float[2];
        renderer.project(model, x, y, z, lift, p);
        return p[1] - 0.5f;
    }

    @Test
    public void theCardShowsThePictureTheRightWayUp() {
        int[] picture = {RED, GREEN, BLUE, YELLOW}; // 2 x 2
        SkinModel card = SkinModel.card(2, 2);
        int[] pixels = new int[W * H];
        renderer.render(card, picture, 2, 2, 0, 0, 0, 0, pixels, new float[W * H], W, H);
        float[] p = new float[2];
        float middle = (card.faces[0].corners[1] + card.faces[0].corners[7]) / 2f; // the card hovers above the floor
        renderer.project(card, 0, middle, 0, 0, p);
        int cx = Math.round(p[0]), cy = Math.round(p[1]), d = 12;
        assertEquals("RED", name(pixels[(cy - d) * W + cx - d]));
        assertEquals("GREEN", name(pixels[(cy - d) * W + cx + d]));
        assertEquals("BLUE", name(pixels[(cy + d) * W + cx - d]));
        assertEquals("YELLOW", name(pixels[(cy + d) * W + cx + d]));
        // flat: drawn without shading, so the colours come out exactly
        assertEquals(RED, pixels[(cy - d) * W + cx - d]);
    }
}
