package org.audiveris.omr.text;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * Test the cutting of dynamics marks out of words.
 */
public class TextLineTest
{
    @Test
    public void testLeadingDynamics ()
    {
        assertEquals(2, TextLine.getDynamicsCut("mfexpressivo"));
        assertEquals(1, TextLine.getDynamicsCut("pcresc."));
        assertEquals(1, TextLine.getDynamicsCut("Pdolce"));
        assertEquals(1, TextLine.getDynamicsCut("p(pesante)"));
        assertEquals(1, TextLine.getDynamicsCut("ften."));
        assertEquals(2, TextLine.getDynamicsCut("ppsempre"));
    }

    @Test
    public void testTrailingDynamics ()
    {
        assertEquals(6, TextLine.getDynamicsCut("sempref"));
        assertEquals(6, TextLine.getDynamicsCut("semprepp"));
        assertEquals(6, TextLine.getDynamicsCut("cresc.f"));
    }

    @Test
    public void testPlainWords ()
    {
        for (String word : new String[] {
                "poco", "pesante", "fine", "f", "mp", "piano", "sempre", "forte", "subito",
                "sforzando", "precipitato", "fantasia", "perform.", "modify", "often", "tempo", "fben" }) {
            assertEquals(word, 0, TextLine.getDynamicsCut(word));
        }
    }
}
