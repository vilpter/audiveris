/*
 * Copyright © Audiveris 2026. All rights reserved.
 * This software is released under the GNU General Public License.
 * Goto http://kenai.com/projects/audiveris to report bugs or suggestions.
 */
package org.audiveris.omr.sheet.clef;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import ij.process.ByteProcessor;

/**
 * Unit tests for {@link ClefBuilder#dotRun}, the column test that finds bass clef dots.
 * <p>
 * A 24-pixel space between lines at y=10 and y=34, a 4-pixel margin, dots of 5 to 18 pixels
 * at most 4 pixels off the middle.
 */
public class DotRunTest
{
    private static final int ABOVE = 10;

    private static final int BELOW = 34;

    private static ByteProcessor column (int... inkRanges)
    {
        final ByteProcessor ip = new ByteProcessor(1, 50);
        ip.setValue(255);
        ip.fill();

        for (int i = 0; i < inkRanges.length; i += 2) {
            for (int y = inkRanges[i]; y <= inkRanges[i + 1]; y++) {
                ip.set(0, y, 0);
            }
        }

        return ip;
    }

    private static int[] run (ByteProcessor ip)
    {
        return ClefBuilder.dotRun(ip, 0, ABOVE, BELOW, 4, 5, 18, 4.0);
    }

    @Test
    public void findsADotInTheMiddleOfTheSpace ()
    {
        assertArrayEquals(new int[] { 18, 26 }, run(column(18, 26)));
    }

    @Test
    public void ignoresInkOnTheLines ()
    {
        // Line remnants within the margin do not count
        assertArrayEquals(new int[] { 18, 26 }, run(column(9, 13, 18, 26, 31, 35)));
    }

    @Test
    public void rejectsAnEmptySpace ()
    {
        assertNull(run(column()));
    }

    @Test
    public void rejectsInkAcrossTheWholeSpace ()
    {
        // A stem or a note head fills the space
        assertNull(run(column(10, 34)));
    }

    @Test
    public void rejectsTwoRuns ()
    {
        assertNull(run(column(15, 19, 24, 28)));
    }

    @Test
    public void rejectsATinySpeck ()
    {
        assertNull(run(column(21, 23)));
    }

    @Test
    public void rejectsARunAwayFromTheMiddle ()
    {
        assertNull(run(column(14, 18)));
    }
}
