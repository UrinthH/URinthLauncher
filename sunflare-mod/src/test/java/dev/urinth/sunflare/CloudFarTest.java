package dev.urinth.sunflare;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What Cloud Fix decides (clouds back on below render distance 4) and the far-plane arithmetic behind it. The game's own objects are the mixins'; these are plain numbers. */
class CloudFarTest {
    private static final float NEAR = 0.05f;

    @BeforeEach
    @AfterEach
    void reset() {
        CloudFar.resetReports();
        CloudFar.setEnabled(true);
    }

    /** Depth of a point d blocks in front of the camera, after the divide: -1 at the near plane, 1 at the far plane, beyond that is cut. */
    private static double ndc(float m22, float m32, double d) {
        return (-m22 * d + m32) / d;
    }

    @Test
    void thePlanesComeBackOutOfTheMatrixEntries() {
        float[] fars = {64f, 128f, 192f, 256f, 320f, 512f, 768f};
        for (float far : fars) {
            float m22 = CloudFar.m22For(NEAR, far);
            float m32 = CloudFar.m32For(NEAR, far);
            assertTrue(CloudFar.isPerspective(m22, -1f, m32, 0f), "perspective at " + far);
            assertEquals(far, CloudFar.farOf(m22, m32), far * 0.01f, "far " + far);
            assertEquals(NEAR, CloudFar.nearOf(m22, m32), 0.002f, "near with far " + far);
        }
    }

    @Test
    void matchesWhatTheGameAndJomlMakeForRenderDistanceTwo() {
        // JOML: m22 = (far + near) / (near - far), m32 = 2 * far * near / (near - far); 2 chunks = 32 blocks, far plane 4x = 128
        float m22 = -1.00078201f;
        float m32 = -0.10003907f;
        assertEquals(128f, CloudFar.farOf(m22, m32), 0.5f);
        assertEquals(0.05f, CloudFar.nearOf(m22, m32), 0.001f);
        assertEquals(CloudFar.REACH, CloudFar.farFor(CloudFar.farOf(m22, m32)));
    }

    @Test
    void onlyOrdinaryPerspectiveMatricesCount() {
        float m22 = CloudFar.m22For(NEAR, 128f);
        float m32 = CloudFar.m32For(NEAR, 128f);
        assertTrue(CloudFar.isPerspective(m22, -1f, m32, 0f));
        assertFalse(CloudFar.isPerspective(m22, 0f, m32, 1f), "orthographic");
        assertFalse(CloudFar.isPerspective(1f, 0f, 0f, 1f), "identity");
        assertFalse(CloudFar.isPerspective(0f, 0f, 0f, 0f), "zeros");
        assertFalse(CloudFar.isPerspective(-1f, -1f, -0.1f, 0f), "no far plane (infinite projection)");
        assertFalse(CloudFar.isPerspective(Float.NaN, -1f, m32, 0f));
        assertFalse(CloudFar.isPerspective(m22, -1f, Float.NaN, 0f));
        assertFalse(CloudFar.isPerspective(m22, -1f, m32, 0.5f), "m33 of a perspective matrix is 0");
        assertFalse(CloudFar.isPerspective(m22, -1f, 0.1f, 0f), "a positive m32 is not a depth range");
    }

    @Test
    void theCloudsNeverReachLessThanTheCameraDoes() {
        assertEquals(CloudFar.REACH, CloudFar.farFor(128f));
        assertEquals(CloudFar.REACH, CloudFar.farFor(192f));
        assertEquals(CloudFar.REACH, CloudFar.farFor(256f));
        assertEquals(CloudFar.REACH, CloudFar.farFor(271.9f));
        assertEquals(CloudFar.REACH, CloudFar.farFor(320f));
        assertEquals(CloudFar.REACH, CloudFar.farFor(384f));
        assertEquals(CloudFar.REACH, CloudFar.farFor(CloudFar.REACH - 0.1f));
        assertEquals(CloudFar.REACH, CloudFar.farFor(CloudFar.REACH));
        assertEquals(512f, CloudFar.farFor(512f));
        assertEquals(768f, CloudFar.farFor(768f));
        assertEquals(4096f, CloudFar.farFor(4096f));
    }

    @Test
    void aFarPlaneThatIsNotADistanceIsLeftAlone() {
        assertTrue(Float.isNaN(CloudFar.farFor(Float.NaN)));
        assertEquals(Float.POSITIVE_INFINITY, CloudFar.farFor(Float.POSITIVE_INFINITY));
        assertEquals(0f, CloudFar.farFor(0f));
        assertEquals(-5f, CloudFar.farFor(-5f));
    }

    @Test
    void theReachIsPastWhereSodiumsCloudsHaveFadedIntoTheFog() {
        // Sodium: the clouds are drawn 32 cells out at the least, and its fog ends at 8 blocks per cell.
        assertTrue(CloudFar.REACH > 32 * 8);
        // Its cloud shader fades over four times the width of the fog: full strength to 230.4 blocks, gone at 332.8 (sideways).
        double fogEnd = 32 * 8;
        double fogStart = fogEnd - Math.min(64.0, Math.max(4.0, fogEnd / 10.0));
        double goneAt = fogStart + 4.0 * (fogEnd - fogStart);
        assertEquals(332.8, goneAt, 0.01);
        // A cloud that far out and 250 blocks above a camera deep underground is the farthest the camera ever has to reach.
        double farthest = Math.sqrt(goneAt * goneAt + 250.0 * 250.0);
        assertTrue(CloudFar.REACH > farthest, "no visible edge at " + farthest);
        // and it is still a short distance, not "everything": the clouds are not drawn a long way farther than they are seen
        assertTrue(CloudFar.REACH < 512f);
    }

    @Test
    void theLongerCameraKeepsTheNearPlaneAndShowsCloudsTheOldOneCutOff() {
        float oldM22 = CloudFar.m22For(NEAR, 128f);
        float oldM32 = CloudFar.m32For(NEAR, 128f);
        float far = CloudFar.farOf(oldM22, oldM32);
        float near = CloudFar.nearOf(oldM22, oldM32);
        float wanted = CloudFar.farFor(far);
        float m22 = CloudFar.m22For(near, wanted);
        float m32 = CloudFar.m32For(near, wanted);

        assertEquals(wanted, CloudFar.farOf(m22, m32), 1.0f);
        assertEquals(near, CloudFar.nearOf(m22, m32), 0.002f);
        assertTrue(CloudFar.isPerspective(m22, -1f, m32, 0f));

        // 250 blocks along the view is cut by the old camera (depth past 1) and drawn by the new one
        assertTrue(ndc(oldM22, oldM32, 250.0) > 1.0, "the old camera cuts it off");
        assertTrue(ndc(m22, m32, 250.0) < 1.0, "the new camera draws it");
        assertTrue(ndc(m22, m32, 420.0) < 1.0, "the farthest cloud that is still visible is drawn");
        assertTrue(ndc(m22, m32, CloudFar.REACH + 5.0) > 1.0, "beyond the reach nothing is drawn");
        // what both cameras draw is still drawn, and in the same order front to back
        double previous = -2.0;
        for (double d = 1.0; d <= 250.0; d += 7.0) {
            double depth = ndc(m22, m32, d);
            assertTrue(depth > -1.0 && depth < 1.0, "inside the depth range at " + d);
            assertTrue(depth > previous, "farther is deeper at " + d);
            previous = depth;
        }
    }

    @Test
    void aCameraThatAlreadyReachesFarEnoughIsNotChanged() {
        float m22 = CloudFar.m22For(NEAR, 768f);
        float m32 = CloudFar.m32For(NEAR, 768f);
        float far = CloudFar.farOf(m22, m32);
        assertEquals(far, CloudFar.farFor(far));
    }

    @Test
    void theFeatureIsOnUntilTheSettingTurnsItOff() {
        assertTrue(CloudFar.enabled());
        CloudFar.setEnabled(false);
        assertFalse(CloudFar.enabled());
        CloudFar.setEnabled(true);
        assertTrue(CloudFar.enabled());
    }

    @Test
    void cloudsTheGameSwitchedOffComeBackOnlyWhenThePlayerChoseThem() {
        // the game answers OFF (render distance below 4) and the player chose Fast or Fancy: the choice is given back
        assertTrue(CloudFar.switchBackOn(true, true));
        // the player chose Off: it stays Off
        assertFalse(CloudFar.switchBackOn(true, false));
        // the game's answer was not Off: nothing to give back
        assertFalse(CloudFar.switchBackOn(false, true));
        assertFalse(CloudFar.switchBackOn(false, false));
    }

    @Test
    void theSettingSwitchesBothHalvesAndEachHalfHasItsOwnSwitch() {
        assertTrue(CloudFar.keepOn());
        assertTrue(CloudFar.enabled());

        CloudFar.setEnabled(false);
        assertFalse(CloudFar.keepOn());
        assertFalse(CloudFar.enabled());
        assertFalse(CloudFar.switchBackOn(true, true), "off means the game's own answer");

        CloudFar.setHalves(false, true);
        assertTrue(CloudFar.switchBackOn(true, true));
        assertFalse(CloudFar.enabled());

        CloudFar.setHalves(true, false);
        assertFalse(CloudFar.switchBackOn(true, true));
        assertTrue(CloudFar.enabled());

        CloudFar.setEnabled(true);
        assertTrue(CloudFar.keepOn());
        assertTrue(CloudFar.enabled());
    }

    @Test
    void theGameDrawsNoCloudsBelowRenderDistanceFour() {
        assertEquals(4, CloudFar.VANILLA_MIN_RENDER_DISTANCE);
    }

    @Test
    void theLogHearsWhichRenderDistanceHidTheCloudsOnceAndOnlyAFewTimes() {
        String first = CloudFar.reportKeptOn(2, "FANCY");
        assertNotNull(first);
        assertTrue(first.contains("render distance 2") && first.contains("fancy") && first.contains("below 4"), first);
        assertNull(CloudFar.reportKeptOn(2, "FANCY"), "the same again is not news");
        assertNull(CloudFar.reportKeptOn(2, "FANCY"));

        String second = CloudFar.reportKeptOn(2, "FAST");
        assertNotNull(second);
        assertTrue(second.contains("fast"), second);

        assertNotNull(CloudFar.reportKeptOn(3, "FAST"));
        assertNotNull(CloudFar.reportKeptOn(1, "FAST"));
        assertNull(CloudFar.reportKeptOn(2, "FANCY"), "four lines is the most a game log gets");
        assertNull(CloudFar.reportKeptOn(3, "FANCY"));
    }

    @Test
    void theLogHearsOfEachNewReachOnceAndOnlyAFewTimes() {
        String first = CloudFar.report(128f, 272f);
        assertNotNull(first);
        assertTrue(first.contains("128") && first.contains("272"), first);
        assertNull(CloudFar.report(128.2f, 272f), "the same numbers again are not news");
        assertNull(CloudFar.report(128f, 272f));

        String second = CloudFar.report(768f, 768f);
        assertNotNull(second);
        assertTrue(second.contains("768") && second.contains("already"), second);

        assertNotNull(CloudFar.report(192f, 272f));
        assertNotNull(CloudFar.report(256f, 272f));
        assertNull(CloudFar.report(64f, 272f), "four lines is the most a game log gets");
        assertNull(CloudFar.report(32f, 272f));
    }
}
