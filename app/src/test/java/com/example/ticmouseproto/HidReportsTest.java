package com.example.ticmouseproto;

import org.junit.Test;
import static org.junit.Assert.*;

public class HidReportsTest {
    @Test public void reportAndBootMouseLengthsMatchProtocol() {
        assertArrayEquals(new byte[]{2, 5, -8, -1}, HidReports.mouse(2, 5, -8, -1, false));
        assertArrayEquals(new byte[]{1, 5, -8}, HidReports.mouse(1, 5, -8, -1, true));
    }

    @Test public void keyboardAndReleaseAreEightBytes() {
        assertArrayEquals(new byte[]{2,0,0x3e,0,0,0,0,0}, HidReports.key(2, 0x3e));
        assertArrayEquals(new byte[8], HidReports.key(0, 0));
    }
}
