package com.example.dropcontroller.logic;

import androidx.annotation.NonNull;

import com.example.dropcontroller.data.Limits;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Remembers which drain valves may be open. The firmware keeps a valve opened with [O&lt;v&gt;1] open until it gets
 * [O&lt;v&gt;0] or [OX]: it has no timeout and does not notice a lost link (docs/NOTES.md, valve-safety table, row 5).
 * So the app must not forget an open valve when the Drain tab or the link goes away.
 * <p>
 * A valve is marked when its open message was written and unmarked when its close message (or [OX]) was written.
 * "Written" means handed to the Bluetooth link; the device does not confirm it. A lost link keeps the marks and
 * raises one notice for the user. Plain Java, no Android; the methods are synchronized because the messages are
 * written on the write thread and the UI reads on the main thread.
 */
public final class OpenValveTracker {

    private final TreeSet<Integer> open = new TreeSet<>();
    private boolean lossNotice;
    private boolean lostWithOpenValves;

    /**
     * Call after a message was written to the link. Only the drain messages [O&lt;v&gt;1], [O&lt;v&gt;0] (v = 1-6) and
     * [OX] change the state; everything else, and malformed text, is ignored.
     *
     * @return true if the set of open valves changed
     */
    public synchronized boolean onMessageWritten(@NonNull String message) {
        boolean changed = false;
        if (message.equals(ProtocolEncoder.allValvesClose())) {
            changed = !open.isEmpty();
            open.clear();
        } else if (message.length() == 5 && message.charAt(0) == '[' && message.charAt(1) == 'O'
                && message.charAt(4) == ']') {
            int valve = message.charAt(2) - '0';
            char action = message.charAt(3);
            if (valve >= Limits.MIN_SOLENOID && valve <= Limits.MAX_SOLENOID) {
                if (action == '1') {
                    changed = open.add(valve);
                } else if (action == '0') {
                    changed = open.remove(valve);
                }
            }
        }
        if (open.isEmpty()) {
            lossNotice = false;
            lostWithOpenValves = false;
        }
        return changed;
    }

    /**
     * Call when the link to the device is gone (lost, closed or replaced). The marks stay; if a valve may be open a
     * notice is raised, to be read once with {@link #takeLossNotice()}, and {@link #isLostWithOpenValves()} stays
     * true until a close command is written.
     */
    public synchronized void onLinkLost() {
        if (!open.isEmpty()) {
            lossNotice = true;
            lostWithOpenValves = true;
        }
    }

    /**
     * @return true once after the link was lost with a valve possibly open (and no close command was written since)
     */
    public synchronized boolean takeLossNotice() {
        boolean notice = lossNotice;
        lossNotice = false;
        return notice;
    }

    /**
     * @return true from the loss of the link with a valve possibly open until a close command for every open valve
     * was written; for a message that stays on the Drain tab
     */
    public synchronized boolean isLostWithOpenValves() {
        return lostWithOpenValves;
    }

    public synchronized boolean mayBeOpen() {
        return !open.isEmpty();
    }

    public synchronized boolean isOpen(int valve) {
        return open.contains(valve);
    }

    /** @return the valves that may be open, in ascending order */
    @NonNull
    public synchronized List<Integer> getOpenValves() {
        return new ArrayList<>(open);
    }
}
