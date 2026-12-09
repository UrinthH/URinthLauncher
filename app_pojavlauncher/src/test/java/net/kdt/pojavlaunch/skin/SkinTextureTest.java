package net.kdt.pojavlaunch.skin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class SkinTextureTest {
    private static int[] opaque(int width, int height) {
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, 0xFF336699);
        return pixels;
    }

    private static void clear(int[] pixels, int width, int x, int y, int w, int h) {
        for (int j = y; j < y + h; j++) for (int i = x; i < x + w; i++) pixels[j * width + i] = 0;
    }

    /** Empties the four areas a slim skin leaves unused, for a skin of the given scale. */
    private static void makeSlim(int[] pixels, int width, int s) {
        clear(pixels, width, 50 * s, 16 * s, 2 * s, 4 * s);
        clear(pixels, width, 54 * s, 20 * s, 2 * s, 12 * s);
        clear(pixels, width, 42 * s, 48 * s, 2 * s, 4 * s);
        clear(pixels, width, 46 * s, 52 * s, 2 * s, 12 * s);
    }

    @Test
    public void onlySkinSizesAreAccepted() {
        assertTrue(SkinTexture.isSkinSize(64, 64));
        assertTrue(SkinTexture.isSkinSize(64, 32));
        assertTrue(SkinTexture.isSkinSize(128, 128));
        assertTrue(SkinTexture.isSkinSize(128, 64));
        assertFalse(SkinTexture.isSkinSize(64, 48));
        assertFalse(SkinTexture.isSkinSize(32, 32));
        assertFalse(SkinTexture.isSkinSize(100, 100));
        assertFalse(SkinTexture.isSkinSize(2048, 2048));
        assertFalse(SkinTexture.isSkinSize(0, 0));
    }

    @Test
    public void aWrongSizedOrMissingPictureGivesNothing() {
        assertNull(SkinTexture.of(null, 64, 64));
        assertNull(SkinTexture.of(opaque(48, 48), 48, 48));
        assertNull("fewer pixels than the size says", SkinTexture.of(new int[100], 64, 64));
    }

    @Test
    public void scaleAndLayoutFollowTheSize() {
        SkinTexture normal = SkinTexture.of(opaque(64, 64), 64, 64);
        SkinTexture old = SkinTexture.of(opaque(64, 32), 64, 32);
        SkinTexture hd = SkinTexture.of(opaque(128, 128), 128, 128);
        assertEquals(1, normal.scale());
        assertFalse(normal.legacy());
        assertTrue(old.legacy());
        assertEquals(2, hd.scale());
    }

    @Test
    public void aSkinWithFullArmsIsClassic() {
        assertFalse(SkinTexture.of(opaque(64, 64), 64, 64).slim);
    }

    @Test
    public void emptyFourthArmColumnsMeanSlim() {
        int[] pixels = opaque(64, 64);
        makeSlim(pixels, 64, 1);
        assertTrue(SkinTexture.of(pixels, 64, 64).slim);
    }

    @Test
    public void oneEmptyAreaIsNotEnough() {
        int[] pixels = opaque(64, 64);
        clear(pixels, 64, 50, 16, 2, 4);
        assertFalse(SkinTexture.of(pixels, 64, 64).slim);
    }

    @Test
    public void highResolutionSkinsAreCheckedAtTheirOwnScale() {
        int[] pixels = opaque(128, 128);
        makeSlim(pixels, 128, 2);
        assertTrue(SkinTexture.of(pixels, 128, 128).slim);
    }

    @Test
    public void oldSkinsAreNeverSlim() {
        int[] pixels = new int[64 * 32];
        assertNotNull(SkinTexture.of(pixels, 64, 32));
        assertFalse(SkinTexture.of(pixels, 64, 32).slim);
    }
}
