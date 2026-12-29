package weft.net;

import org.junit.jupiter.api.Test;
import weft.Verify;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The check of the order: strict for whom the packets reach, silent for whom the line is closed. */
class LazySendTest {

    private static long different() {
        final java.util.regex.Matcher found = java.util.regex.Pattern.compile("\"lazysend\\.(?:order|flush)\":\\{\"checked\":\\d+,\"different\":(\\d+)").matcher(Verify.json().replaceAll("\\s", ""));
        long sum = 0L;
        while (found.find()) {
            sum += Long.parseLong(found.group(1));
        }
        return sum;
    }

    @Test
    void whatOvertakesIsSeenWhileTheLineIsOpen() {
        final boolean[] open = {true};
        final LazySend sends = new LazySend(() -> open[0]);
        final long before = different();
        for (int i = 1; i <= 10; ++i) {
            assertEquals(i, sends.number());
        }
        for (final int number : new int[]{1, 2, 3}) {
            sends.written(number);
        }
        assertEquals(before, different(), "in the order in which they were sent");
        final Runnable flush = sends.verifyFlush(() -> {});
        flush.run();
        assertEquals(before + 1L, different(), "seven are missing at the flush");
        sends.written(5);
        assertEquals(before + 2L, different(), "4 is missing");
        sends.written(4);
        assertEquals(before + 3L, different(), "4 comes after 5");
        // the last one was the disconnect, and nobody gets the others
        open[0] = false;
        for (final int number : new int[]{10, 6, 7, 8, 9}) {
            sends.written(number);
        }
        flush.run();
        assertEquals(before + 3L, different(), "nobody gets them");
    }
}
