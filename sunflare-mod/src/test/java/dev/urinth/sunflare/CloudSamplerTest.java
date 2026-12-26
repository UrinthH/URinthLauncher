package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** The noise sampler: it reads the field like a texture unit does (smooth between texels, repeating, blurred copies at a higher level). */
class CloudSamplerTest {
    private static final int N = 64;

    private static float[] noise(long seed) {
        float[] f = new float[N * N];
        Random r = new Random(seed);
        for (int i = 0; i < f.length; i++) f[i] = r.nextFloat();
        return f;
    }

    private static CloudSampler loaded(float[] f) {
        CloudSampler s = new CloudSampler(N);
        s.load(f);
        return s;
    }

    @Test
    void theSizeMustBeAPowerOfTwoBigEnoughForAllTheLevels() {
        assertEquals(N, new CloudSampler(N).size());
        for (int bad : new int[] {0, 3, 24, 48, 100, 16}) {
            boolean refused = false;
            try {
                new CloudSampler(bad);
            } catch (IllegalArgumentException e) {
                refused = true;
            }
            assertTrue(refused, "size " + bad + " is refused");
        }
        boolean refused = false;
        try {
            new CloudSampler(N).load(new float[N * N + 1]);
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        assertTrue(refused, "a field of the wrong size is refused");
    }

    @Test
    void atTheCentreOfATexelTheValueIsTheTexelsOwn() {
        float[] f = noise(1L);
        CloudSampler s = loaded(f);
        for (int y = 0; y < N; y += 7) {
            for (int x = 0; x < N; x += 5) {
                assertEquals(f[y * N + x], s.sample((x + 0.5f) / N, (y + 0.5f) / N, 0.0f), 1.0e-5f, "texel " + x + "," + y);
            }
        }
    }

    @Test
    void betweenTwoTexelsTheValueIsBlendedLikeATextureUnitDoesIt() {
        float[] f = noise(2L);
        CloudSampler s = loaded(f);
        int x = 10;
        int y = 20;
        // halfway between the centres of texels (x, y) and (x + 1, y)
        float half = s.sample((x + 1.0f) / N, (y + 0.5f) / N, 0.0f);
        assertEquals(0.5f * (f[y * N + x] + f[y * N + x + 1]), half, 1.0e-5f);
        // in the middle of four texels: the average of the four
        float mid = s.sample((x + 1.0f) / N, (y + 1.0f) / N, 0.0f);
        float avg = 0.25f * (f[y * N + x] + f[y * N + x + 1] + f[(y + 1) * N + x] + f[(y + 1) * N + x + 1]);
        assertEquals(avg, mid, 1.0e-5f);
    }

    @Test
    void theFieldRepeatsInEveryDirection() {
        CloudSampler s = loaded(noise(3L));
        Random r = new Random(9L);
        for (int i = 0; i < 200; i++) {
            float u = r.nextFloat();
            float v = r.nextFloat();
            float lod = r.nextFloat() * 4.0f;
            float base = s.sample(u, v, lod);
            assertEquals(base, s.sample(u + 1.0f, v, lod), 2.0e-4f);
            assertEquals(base, s.sample(u, v + 1.0f, lod), 2.0e-4f);
            assertEquals(base, s.sample(u - 2.0f, v + 3.0f, lod), 2.0e-4f);
        }
        // and across the seam the values go on smoothly
        float left = s.sample(0.9999f, 0.3f, 0.0f);
        float right = s.sample(0.0001f, 0.3f, 0.0f);
        assertEquals(left, right, 0.02f);
    }

    @Test
    void theNextLevelHoldsTheAverageOfTwoByTwoTexels() {
        float[] f = noise(4L);
        CloudSampler s = loaded(f);
        for (int y = 0; y < N; y += 8) {
            for (int x = 0; x < N; x += 8) {
                float avg = 0.25f * (f[y * N + x] + f[y * N + x + 1] + f[(y + 1) * N + x] + f[(y + 1) * N + x + 1]);
                // the centre of that block of four, as a point of the whole picture
                assertEquals(avg, s.sample((x + 1.0f) / N, (y + 1.0f) / N, 1.0f), 1.0e-5f);
            }
        }
    }

    @Test
    void aBetweenLevelBlendsTheTwoAround() {
        CloudSampler s = loaded(noise(5L));
        float u = 0.377f;
        float v = 0.611f;
        float a = s.sample(u, v, 1.0f);
        float b = s.sample(u, v, 2.0f);
        assertEquals(0.5f * (a + b), s.sample(u, v, 1.5f), 1.0e-5f);
        assertEquals(a + 0.25f * (b - a), s.sample(u, v, 1.25f), 1.0e-5f);
    }

    @Test
    void moreBlurKeepsTheAverageAndTakesOutTheSpread() {
        CloudSampler s = loaded(noise(6L));
        double[] sd = new double[5];
        double[] mean = new double[5];
        int count = 0;
        for (int j = 0; j < 64; j++) {
            for (int i = 0; i < 64; i++) {
                float u = (i + 0.37f) / 64.0f;
                float v = (j + 0.61f) / 64.0f;
                for (int l = 0; l < 5; l++) {
                    float x = s.sample(u, v, l);
                    mean[l] += x;
                    sd[l] += x * x;
                }
                count++;
            }
        }
        for (int l = 0; l < 5; l++) {
            mean[l] /= count;
            sd[l] = Math.sqrt(sd[l] / count - mean[l] * mean[l]);
        }
        for (int l = 1; l < 5; l++) {
            assertEquals(mean[0], mean[l], 0.02, "the average at blur " + l);
            assertTrue(sd[l] < sd[l - 1], "blur " + l + " is calmer than blur " + (l - 1) + ": " + sd[l] + " vs " + sd[l - 1]);
        }
        assertTrue(sd[4] < 0.4 * sd[0]);
    }

    @Test
    void aBlurBeyondTheLastLevelIsTheLastLevel() {
        CloudSampler s = loaded(noise(7L));
        float last = s.sample(0.3f, 0.8f, CloudSampler.LEVELS - 1);
        assertEquals(last, s.sample(0.3f, 0.8f, 50.0f), 1.0e-6f);
        assertEquals(s.sample(0.3f, 0.8f, 0.0f), s.sample(0.3f, 0.8f, -3.0f), 1.0e-6f, "a blur below zero is no blur");
    }
}
