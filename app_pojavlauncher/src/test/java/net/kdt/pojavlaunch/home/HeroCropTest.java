package net.kdt.pojavlaunch.home;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HeroCropTest {
    private static final float IMAGE_W = 1877f;
    private static final float IMAGE_H = 838f;
    private static final float MARGIN = 8f;
    private static final float CONTROLS = 56f;

    private static float top(float viewW, float viewH) {
        float scale = HeroCrop.scale(viewW, viewH, IMAGE_W, IMAGE_H);
        return HeroCrop.top(viewH, IMAGE_H * scale, HeroCrop.LOGO_TOP, HeroCrop.LOGO_BOTTOM, MARGIN, CONTROLS);
    }

    @Test
    public void scaleCoversTheCard() {
        // A wide card is limited by its width, a tall one by its height.
        assertEquals(400f / 1877f, HeroCrop.scale(400f, 100f, IMAGE_W, IMAGE_H), 1e-6f);
        assertEquals(300f / 838f, HeroCrop.scale(300f, 300f, IMAGE_W, IMAGE_H), 1e-6f);
    }

    @Test
    public void aCardShapedLikeThePhotoIsNotCropped() {
        assertEquals(0f, top(IMAGE_W, IMAGE_H), 0f);
        // 448 x 200 is the photo's shape to within a fraction of a pixel: nothing worth cropping.
        assertEquals(0f, top(448f, 200f), 0.5f);
    }

    @Test
    public void aNarrowerCardKeepsTheLogoWholeAndAboveTheControls() {
        for (float width : new float[] {364f, 392f, 440f, 497f, 560f}) {
            float height = 144f;
            float scaledHeight = IMAGE_H * HeroCrop.scale(width, height, IMAGE_W, IMAGE_H);
            float top = top(width, height);
            // Never moves past the edges of the scaled photo.
            assertTrue(width + ": top is not negative", top >= 0f);
            assertTrue(width + ": top stays inside the photo", top <= Math.max(0f, scaledHeight - height) + 1e-3f);
            // The logo block is not cut at the top.
            assertTrue(width + ": logo not cut", HeroCrop.LOGO_TOP * scaledHeight - top >= MARGIN - 1e-3f
                    || top == 0f);
            // The tagline ends above the strip the controls cover (these shapes all allow both; wider ones are
            // covered by whenBothCannotBeMetTheLogoWins).
            float logoBottomInView = HeroCrop.LOGO_BOTTOM * scaledHeight - top;
            assertTrue(width + ": tagline above the controls", logoBottomInView <= height - CONTROLS + 1e-3f);
        }
    }

    @Test
    public void aShortWideCardKeepsTheBottomOfThePhoto() {
        // At 392 x 144 there is only 31 of crop room, and the controls need all of it: the crop is the most the photo allows.
        float scaledHeight = IMAGE_H * HeroCrop.scale(392f, 144f, IMAGE_W, IMAGE_H);
        assertEquals(scaledHeight - 144f, top(392f, 144f), 1e-3f);
    }

    @Test
    public void whenBothCannotBeMetTheLogoWins() {
        // A very wide card makes the photo so tall that the tagline cannot clear the controls.
        float width = 900f;
        float height = 144f;
        float scaledHeight = IMAGE_H * HeroCrop.scale(width, height, IMAGE_W, IMAGE_H);
        float top = top(width, height);
        assertEquals(HeroCrop.LOGO_TOP * scaledHeight - MARGIN, top, 1e-3f);
    }
}
