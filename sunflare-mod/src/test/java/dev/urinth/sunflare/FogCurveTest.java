package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The soft fog: where it starts, and that it only ever starts closer than the game's own fog (so nothing is drawn further out). */
class FogCurveTest {
    @Test
    void clearWeatherStartsAtTheSetShareOfTheEnd() {
        assertEquals(FogCurve.CLEAR_START, FogCurve.startFraction(0.0, 0.0), 1.0e-9);
        assertEquals(23.04, FogCurve.start(32.0f, 100.0f, 0.0, 0.0), 1.0e-4, "render distance 2: end 32");
    }

    @Test
    void rainAndSunsetBringTheFogCloser() {
        double clear = FogCurve.startFraction(0.0, 0.0);
        double sunset = FogCurve.startFraction(0.0, 1.0);
        double rain = FogCurve.startFraction(1.0, 0.0);
        assertTrue(sunset < clear);
        assertTrue(rain < sunset);
        assertEquals(clear - FogCurve.WARM_SHIFT, sunset, 1.0e-9);
        assertEquals(clear - FogCurve.RAIN_SHIFT, rain, 1.0e-9);
    }

    @Test
    void neverStartsLaterThanTheGamesFogAndNeverBeforeTheLeastShare() {
        for (double rain = 0.0; rain <= 1.0; rain += 0.25) {
            for (double warm = 0.0; warm <= 1.0; warm += 0.5) {
                double f = FogCurve.startFraction(rain, warm);
                assertTrue(f >= FogCurve.LEAST_START - 1.0e-9 && f <= 1.0);
                for (float end : new float[] {32.0f, 96.0f, 256.0f}) {
                    float vanillaStart = end - Math.max(4.0f, Math.min(64.0f, end / 10.0f));
                    assertTrue(FogCurve.start(end, vanillaStart, rain, warm) <= vanillaStart + 1.0e-4);
                }
            }
        }
    }

    @Test
    void outOfRangeInputsAreCut() {
        assertEquals(FogCurve.startFraction(1.0, 1.0), FogCurve.startFraction(7.0, 9.0), 1.0e-9);
        assertEquals(FogCurve.startFraction(0.0, 0.0), FogCurve.startFraction(-3.0, -1.0), 1.0e-9);
    }
}
