package dev.cadera.cdrknockout.gameplay;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VanillaHudTest {
    @Test void timerFormats() {
        assertEquals("∞",VanillaHud.clock(Long.MAX_VALUE));
        assertEquals("1:00",VanillaHud.clock(60));
        assertEquals("0:09",VanillaHud.clock(9));
        assertEquals("0:00",VanillaHud.clock(-1));
    }
    @Test void lateHeartbeatBounded() {
        assertEquals(1000,VanillaHud.interval(1000,6,10,true));
        assertEquals(500,VanillaHud.interval(1000,5,10,true));
        assertEquals(200,VanillaHud.interval(300,1,10,true));
        assertEquals(1000,VanillaHud.interval(1000,1,10,false));
    }
    @Test void percentagesBounded() {
        assertEquals(0,VanillaHud.percent(Double.NaN));
        assertEquals(50,VanillaHud.percent(.5));
        assertEquals(100,VanillaHud.percent(1.7));
    }
    @Test void segmentsBounded() {
        assertEquals("&a▌▌▌▌▌&8▌▌▌▌▌",VanillaHud.bar(.5,10,"&a"));
        assertEquals(28,VanillaHud.bar(1,Integer.MAX_VALUE,"&a").length());
    }
}
