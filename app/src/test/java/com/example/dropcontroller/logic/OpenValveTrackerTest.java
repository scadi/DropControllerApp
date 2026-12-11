package com.example.dropcontroller.logic;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class OpenValveTrackerTest {

    @Test
    public void newTracker_hasNoOpenValve() {
        OpenValveTracker tracker = new OpenValveTracker();
        assertFalse(tracker.mayBeOpen());
        assertEquals(Collections.emptyList(), tracker.getOpenValves());
    }

    @Test
    public void openMessage_marksTheValve() {
        OpenValveTracker tracker = new OpenValveTracker();
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(3));
        assertTrue(tracker.mayBeOpen());
        assertTrue(tracker.isOpen(3));
        assertFalse(tracker.isOpen(2));
    }

    @Test
    public void closeMessage_clearsOnlyThatValve() {
        OpenValveTracker tracker = new OpenValveTracker();
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(5));
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(1));
        tracker.onMessageWritten(ProtocolEncoder.valveClose(5));
        assertEquals(Collections.singletonList(1), tracker.getOpenValves());
    }

    @Test
    public void closeAll_clearsEveryValve() {
        OpenValveTracker tracker = new OpenValveTracker();
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(6));
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(2));
        tracker.onMessageWritten(ProtocolEncoder.allValvesClose());
        assertFalse(tracker.mayBeOpen());
    }

    @Test
    public void getOpenValves_isSortedAscending() {
        OpenValveTracker tracker = new OpenValveTracker();
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(6));
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(2));
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(4));
        assertEquals(Arrays.asList(2, 4, 6), tracker.getOpenValves());
    }

    @Test
    public void otherMessages_areIgnored() {
        OpenValveTracker tracker = new OpenValveTracker();
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(4));
        tracker.onMessageWritten(ProtocolEncoder.hello());
        tracker.onMessageWritten(ProtocolEncoder.version());
        tracker.onMessageWritten(ProtocolEncoder.bye());
        tracker.onMessageWritten("[EOD]");
        assertEquals(Collections.singletonList(4), tracker.getOpenValves());
    }

    @Test
    public void malformedMessages_areIgnored() {
        OpenValveTracker tracker = new OpenValveTracker();
        tracker.onMessageWritten("[O71]");
        tracker.onMessageWritten("[O01]");
        tracker.onMessageWritten("[O12]");
        tracker.onMessageWritten("O11");
        tracker.onMessageWritten("");
        assertFalse(tracker.mayBeOpen());
    }

    @Test
    public void linkLost_withAnOpenValve_givesOneNoticeAndKeepsTheValve() {
        OpenValveTracker tracker = new OpenValveTracker();
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(2));
        tracker.onLinkLost();
        assertTrue(tracker.mayBeOpen());
        assertTrue(tracker.takeLossNotice());
        assertFalse(tracker.takeLossNotice());
        assertTrue(tracker.mayBeOpen());
    }

    @Test
    public void linkLost_withNoOpenValve_givesNoNotice() {
        OpenValveTracker tracker = new OpenValveTracker();
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(2));
        tracker.onMessageWritten(ProtocolEncoder.valveClose(2));
        tracker.onLinkLost();
        assertFalse(tracker.takeLossNotice());
    }

    @Test
    public void closeAfterTheLoss_withoutReadingTheNotice_removesTheNotice() {
        OpenValveTracker tracker = new OpenValveTracker();
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(2));
        tracker.onLinkLost();
        tracker.onMessageWritten(ProtocolEncoder.allValvesClose());
        assertFalse(tracker.takeLossNotice());
        assertFalse(tracker.mayBeOpen());
    }

    @Test
    public void lostWithOpenValves_staysAfterTheNoticeWasTaken() {
        OpenValveTracker tracker = new OpenValveTracker();
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(2));
        assertFalse(tracker.isLostWithOpenValves());
        tracker.onLinkLost();
        assertTrue(tracker.takeLossNotice());
        assertTrue(tracker.isLostWithOpenValves());
        tracker.onMessageWritten(ProtocolEncoder.valveClose(2));
        assertFalse(tracker.isLostWithOpenValves());
    }

    @Test
    public void onMessageWritten_tellsWhetherTheStateChanged() {
        OpenValveTracker tracker = new OpenValveTracker();
        assertTrue(tracker.onMessageWritten(ProtocolEncoder.valveOpen(1)));
        assertFalse(tracker.onMessageWritten(ProtocolEncoder.valveOpen(1)));
        assertFalse(tracker.onMessageWritten(ProtocolEncoder.hello()));
        assertTrue(tracker.onMessageWritten(ProtocolEncoder.valveClose(1)));
        assertFalse(tracker.onMessageWritten(ProtocolEncoder.allValvesClose()));
    }

    @Test
    public void closeAfterTheLoss_tellsThatTheStateChanged() {
        OpenValveTracker tracker = new OpenValveTracker();
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(1));
        tracker.onLinkLost();
        assertTrue(tracker.onMessageWritten(ProtocolEncoder.allValvesClose()));
    }

    @Test
    public void closeOfOneValve_keepsTheNoticeWhileAnotherIsOpen() {
        OpenValveTracker tracker = new OpenValveTracker();
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(2));
        tracker.onMessageWritten(ProtocolEncoder.valveOpen(3));
        tracker.onLinkLost();
        tracker.onMessageWritten(ProtocolEncoder.valveClose(2));
        assertTrue(tracker.takeLossNotice());
    }
}
