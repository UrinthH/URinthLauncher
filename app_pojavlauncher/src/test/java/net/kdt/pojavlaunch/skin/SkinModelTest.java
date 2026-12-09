package net.kdt.pojavlaunch.skin;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class SkinModelTest {
    private static SkinTexture skin(int w, int h, boolean slim) {
        int[] pixels = new int[w * h];
        Arrays.fill(pixels, 0xFF808080);
        if (slim) {
            int s = w / 64;
            for (int[] a : new int[][] {{50, 16, 2, 4}, {54, 20, 2, 12}, {42, 48, 2, 4}, {46, 52, 2, 12}}) {
                for (int y = a[1] * s; y < (a[1] + a[3]) * s; y++)
                    for (int x = a[0] * s; x < (a[0] + a[2]) * s; x++) pixels[y * w + x] = 0;
            }
        }
        return SkinTexture.of(pixels, w, h);
    }

    private static SkinModel.Face find(SkinModel model, int part, boolean overlay, float nx, float ny, float nz) {
        for (SkinModel.Face f : model.faces) {
            if (f.part == part && f.overlay == overlay && f.nx == nx && f.ny == ny && f.nz == nz) return f;
        }
        return null;
    }

    @Test
    public void aNormalSkinHasTwoLayersOfSixParts() {
        SkinModel model = SkinModel.of(skin(64, 64, false));
        assertEquals(72, model.faces.length);
        assertEquals(36, model.baseCount);
        for (int i = 0; i < model.faces.length; i++) assertEquals(i >= model.baseCount, model.faces[i].overlay);
    }

    @Test
    public void anOldSkinOnlyHasTheHatOnTop() {
        SkinModel model = SkinModel.of(skin(64, 32, false));
        assertEquals(36, model.baseCount);
        assertEquals(42, model.faces.length);
    }

    @Test
    public void everyFaceLooksOutwardAsItsCornersAreOrdered() {
        // Corners run top-left, top-right, bottom-right, bottom-left, so (bottom-left - top-left) x (top-right - top-left)
        // is the outward direction. If that disagreed, the texture would show mirrored from outside.
        for (SkinModel model : new SkinModel[] {
                SkinModel.of(skin(64, 64, false)), SkinModel.of(skin(64, 64, true)), SkinModel.of(skin(64, 32, false))}) {
            for (SkinModel.Face f : model.faces) {
                float[] c = f.corners;
                float e1x = c[3] - c[0], e1y = c[4] - c[1], e1z = c[5] - c[2];
                float e2x = c[9] - c[0], e2y = c[10] - c[1], e2z = c[11] - c[2];
                float cx = e2y * e1z - e2z * e1y, cy = e2z * e1x - e2x * e1z, cz = e2x * e1y - e2y * e1x;
                float dot = cx * f.nx + cy * f.ny + cz * f.nz;
                assertTrue("a face of part " + f.part + " faces inward", dot > 0);
            }
        }
    }

    @Test
    public void theHeadFrontIsTheEightByEightSquareAtEightEight() {
        SkinModel.Face f = find(SkinModel.of(skin(64, 64, false)), SkinModel.PART_HEAD, false, 0, 0, 1);
        assertNotNull(f);
        assertArrayEquals(new float[] {8, 8, 16, 8, 16, 16, 8, 16}, f.uv, 0f);
    }

    @Test
    public void theHatIsLargerThanTheHead() {
        SkinModel.Face base = find(SkinModel.of(skin(64, 64, false)), SkinModel.PART_HEAD, false, 0, 0, 1);
        SkinModel.Face hat = find(SkinModel.of(skin(64, 64, false)), SkinModel.PART_HEAD, true, 0, 0, 1);
        assertEquals(4f, base.corners[2], 0f);
        assertEquals(4.5f, hat.corners[2], 0f);
        assertArrayEquals(new float[] {40, 8, 48, 8, 48, 16, 40, 16}, hat.uv, 0f);
    }

    @Test
    public void slimArmsAreThreeWideAndClassicArmsFour() {
        SkinModel.Face classic = find(SkinModel.of(skin(64, 64, false)), SkinModel.PART_RIGHT_ARM, false, 0, 0, 1);
        SkinModel.Face slim = find(SkinModel.of(skin(64, 64, true)), SkinModel.PART_RIGHT_ARM, false, 0, 0, 1);
        assertEquals(4f, classic.corners[3] - classic.corners[0], 0f);
        assertEquals(3f, slim.corners[3] - slim.corners[0], 0f);
        assertEquals(-8f, classic.corners[0], 0f);
        assertEquals(-7f, slim.corners[0], 0f);
    }

    @Test
    public void thePlayerStandsOnTheFloorAndIsThirtyTwoUnitsTall() {
        SkinModel model = SkinModel.of(skin(64, 64, false));
        float low = 99, high = -99;
        for (int i = 0; i < model.baseCount; i++) {
            for (int k = 1; k < 12; k += 3) {
                low = Math.min(low, model.faces[i].corners[k]);
                high = Math.max(high, model.faces[i].corners[k]);
            }
        }
        assertEquals(0f, low, 0f);
        assertEquals(32f, high, 0f);
    }

    @Test
    public void anOldSkinMirrorsTheRightArmOntoTheLeftArm() {
        SkinModel.Face right = find(SkinModel.of(skin(64, 32, false)), SkinModel.PART_RIGHT_ARM, false, 0, 0, 1);
        SkinModel.Face left = find(SkinModel.of(skin(64, 32, false)), SkinModel.PART_LEFT_ARM, false, 0, 0, 1);
        // the same rectangle of the picture, read from the other side
        assertEquals(right.uv[0], left.uv[2], 0f);
        assertEquals(right.uv[2], left.uv[0], 0f);
        assertEquals(right.uv[1], left.uv[1], 0f);
    }

    @Test
    public void highResolutionSkinsScaleTheTextureCoordinates() {
        SkinModel.Face f = find(SkinModel.of(skin(128, 128, false)), SkinModel.PART_HEAD, false, 0, 0, 1);
        assertArrayEquals(new float[] {16, 16, 32, 16, 32, 32, 16, 32}, f.uv, 0f);
    }

    @Test
    public void theCardIsOneFlatFaceWithTheWholePicture() {
        SkinModel card = SkinModel.card(256, 256);
        assertEquals(1, card.faces.length);
        assertEquals(0, card.baseCount);
        assertTrue(card.faces[0].flat);
        assertTrue(card.faces[0].overlay);
        assertArrayEquals(new float[] {0, 0, 256, 0, 256, 256, 0, 256}, card.faces[0].uv, 0f);
    }
}
