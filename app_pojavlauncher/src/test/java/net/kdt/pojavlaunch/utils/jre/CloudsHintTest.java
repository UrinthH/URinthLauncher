package net.kdt.pojavlaunch.utils.jre;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CloudsHintTest {
    private static final String V = "fabric-loader-0.17.3-1.21.4";

    @Test
    public void aShortRenderDistanceWithCloudsOnIsExplained() {
        String note = CloudsHint.forOptions(V, "2", "\"fast\"");
        assertTrue(note, note.startsWith(" | note: "));
        assertTrue(note, note.contains("below render distance 4"));
        assertTrue(note, note.contains("Cloud Fix"));
    }

    @Test
    public void everyRenderDistanceBelowFourIsExplainedAndFourIsNot() {
        for (String distance : new String[] {"2", "3", "1", " 2 "}) {
            assertTrue(distance, !CloudsHint.forOptions(V, distance, "\"true\"").isEmpty());
        }
        assertEquals("", CloudsHint.forOptions(V, "4", "\"true\""));
        assertEquals("", CloudsHint.forOptions(V, "12", "\"true\""));
    }

    @Test
    public void cloudsThePlayerSwitchedOffNeedNoExplaining() {
        assertEquals("", CloudsHint.forOptions(V, "2", "\"false\""));
        assertEquals("", CloudsHint.forOptions(V, "2", "false"));
        assertEquals("", CloudsHint.forOptions(V, "2", " \"FALSE\" "));
    }

    @Test
    public void noValueMeansTheDefaultWhichIsFancy() {
        assertTrue(!CloudsHint.forOptions(V, "2", null).isEmpty());
    }

    @Test
    public void onlyVersion1214IsExplainedBecauseThatIsTheOneChecked() {
        assertEquals("", CloudsHint.forOptions("fabric-loader-0.17.3-1.21.11", "2", "\"true\""));
        assertEquals("", CloudsHint.forOptions("1.20.1", "2", "\"true\""));
        assertEquals("", CloudsHint.forOptions(null, "2", "\"true\""));
        assertTrue(!CloudsHint.forOptions("1.21.4", "2", "\"true\"").isEmpty());
    }

    @Test
    public void aMissingOrBrokenRenderDistanceIsLeftAlone() {
        assertEquals("", CloudsHint.forOptions(V, null, "\"true\""));
        assertEquals("", CloudsHint.forOptions(V, "", "\"true\""));
        assertEquals("", CloudsHint.forOptions(V, "two", "\"true\""));
    }
}
