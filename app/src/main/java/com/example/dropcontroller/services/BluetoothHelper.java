package com.example.dropcontroller.services;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.example.dropcontroller.R;
import com.example.dropcontroller.logic.BluetoothDeviceKind;
import com.example.dropcontroller.logic.BluetoothTransport;
import com.example.dropcontroller.logic.DeviceMessage;
import com.example.dropcontroller.logic.DeviceSimulator;
import com.example.dropcontroller.logic.MessageFramer;
import com.example.dropcontroller.logic.OpenValveTracker;
import com.example.dropcontroller.logic.ProtocolEncoder;
import com.example.dropcontroller.logic.ProtocolFileLog;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Bluetooth connection to the dropController (Analogous to BluetoothClient1): Bluetooth Classic (SPP/RFCOMM, HC-05 /
 * HC-06) or Bluetooth Low Energy (UART modules such as the BT05, see {@link BleLink}).
 * <p>
 * One instance is shared by the whole app (see DropControllerApp), so the connection survives tab changes.
 * Connecting and reading run on their own threads, writing runs on a single-thread executor, and all
 * {@link Listener} callbacks are delivered on the main thread.
 */
public class BluetoothHelper {

    private static final String TAG = "BluetoothHelper";

    // Standard Serial Port Profile UUID, used by HC-05/HC-06 modules
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    public enum State {
        DISCONNECTED,
        CONNECTING,
        CONNECTED
    }

    public interface Listener {
        default void onStateChanged(@NonNull State state) {
        }

        default void onMessageReceived(@NonNull DeviceMessage message) {
        }

        default void onError(@StringRes int messageResId) {
        }

        /**
         * The link is gone while a drain valve may still be open (the firmware never closes it by itself). The
         * message to the user is kept by {@link #getOpenValveTracker()}.
         */
        default void onValvesMayBeOpen(@NonNull List<Integer> valves) {
        }

        /** A drain valve was marked open or closed in {@link #getOpenValveTracker()} (a write went through). */
        default void onOpenValvesChanged() {
        }
    }

    private final Context appContext;
    private final BluetoothAdapter bluetoothAdapter;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final ExecutorService writeExecutor = Executors.newSingleThreadExecutor();
    private final ProtocolFileLog protocolFileLog;
    // File writes (and the occasional trim of the log file) must not delay the Bluetooth read and write threads;
    // a single thread keeps the entries in the order they were recorded
    private final ExecutorService fileLogExecutor = Executors.newSingleThreadExecutor();
    private final boolean simulatorAllowed;
    private final OpenValveTracker openValveTracker = new OpenValveTracker();


    private volatile State state = State.DISCONNECTED;
    // Incremented by disconnect() so that queued paced writes of an old connection are abandoned
    private volatile int writeGeneration = 0;

    // Guarded by "this"
    private ConnectThread connectThread;
    private ConnectedThread connectedThread;

    /**
     * @param simulatorAllowed true only for debug builds: {@link #connectSimulator()} does nothing otherwise
     */
    public BluetoothHelper(@NonNull Context context, boolean simulatorAllowed) {
        this.appContext = context.getApplicationContext();
        this.simulatorAllowed = simulatorAllowed;
        this.protocolFileLog = new ProtocolFileLog(
                new File(appContext.getFilesDir(), "logs/protocol.log"));
        BluetoothManager manager = appContext.getSystemService(BluetoothManager.class);
        this.bluetoothAdapter = manager != null ? manager.getAdapter() : null;
    }

    // ----------------------------------------------------
    // Listeners
    // ----------------------------------------------------

    public void addListener(@NonNull Listener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    @NonNull
    public State getState() {
        return state;
    }

    public boolean isConnected() {
        return state == State.CONNECTED;
    }

    /**
     * @return the log of the messages sent to and received from the device and of the connection events
     * (a file, so it survives an app restart)
     */
    @NonNull
    public ProtocolFileLog getProtocolFileLog() {
        return protocolFileLog;
    }

    /**
     * @return the drain valves that may be open. The firmware keeps a drain valve open until it is told to close it,
     * whatever happens to the link, so this outlives the Drain tab and the connection.
     */
    @NonNull
    public OpenValveTracker getOpenValveTracker() {
        return openValveTracker;
    }

    // ----------------------------------------------------
    // 1. Connection Discovery (Analogous to ListPicker.Elements)
    // ----------------------------------------------------

    /**
     * @return the paired devices, or an empty set if Bluetooth is off or the permission is missing
     * (the reason is reported to the listeners)
     */
    @NonNull
    @SuppressLint("MissingPermission") // Checked by hasConnectPermission() below
    public Set<BluetoothDevice> getPairedDevices() {
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) {
            notifyError(R.string.bt_not_enabled);
            return Collections.emptySet();
        }
        if (!hasConnectPermission()) {
            notifyError(R.string.bt_permission_missing);
            return Collections.emptySet();
        }
        try {
            Set<BluetoothDevice> bonded = bluetoothAdapter.getBondedDevices();
            // The framework may return null when the Bluetooth service is not reachable
            return bonded != null ? bonded : Collections.emptySet();
        } catch (SecurityException e) {
            Log.w(TAG, "Missing Bluetooth permission", e);
            notifyError(R.string.bt_permission_missing);
            return Collections.emptySet();
        }
    }

    /**
     * @return true if the paired devices can be read: Bluetooth is on and the permission is granted. Does not report
     * anything to the listeners, so an empty {@link #getPairedDevices()} result can be told from a real empty list.
     */
    @SuppressLint("MissingPermission") // isEnabled() is only reached after hasConnectPermission()
    public boolean canReadPairedDevices() {
        return bluetoothAdapter != null && hasConnectPermission() && isAdapterEnabled();
    }

    @SuppressLint("MissingPermission") // Callers check hasConnectPermission() first
    private boolean isAdapterEnabled() {
        try {
            return bluetoothAdapter.isEnabled();
        } catch (SecurityException e) {
            Log.w(TAG, "Missing Bluetooth permission", e);
            return false;
        }
    }

    /**
     * @return the name of the device, or {@code null} if it has none or the permission is missing
     */
    @Nullable
    @SuppressLint("MissingPermission") // Checked by hasConnectPermission() below
    public String getDeviceName(@NonNull BluetoothDevice device) {
        if (!hasConnectPermission()) {
            return null;
        }
        try {
            return device.getName();
        } catch (SecurityException e) {
            Log.w(TAG, "Missing Bluetooth permission", e);
            return null;
        }
    }

    /**
     * @return the major device class (phone, audio, ...) or {@link BluetoothDeviceKind#UNKNOWN_CLASS}
     */
    public int getDeviceMajorClass(@NonNull BluetoothDevice device) {
        try {
            BluetoothClass deviceClass = device.getBluetoothClass();
            return deviceClass != null ? deviceClass.getMajorDeviceClass() : BluetoothDeviceKind.UNKNOWN_CLASS;
        } catch (SecurityException e) {
            Log.w(TAG, "Missing Bluetooth permission", e);
            return BluetoothDeviceKind.UNKNOWN_CLASS;
        }
    }

    /**
     * @return the text shown for a device without a name
     */
    @NonNull
    public String getUnknownDeviceName() {
        return appContext.getString(R.string.bt_unknown_device);
    }


    private boolean hasConnectPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED;
        }
        // BLUETOOTH and BLUETOOTH_ADMIN are normal permissions on API 30 and below
        return true;
    }

    /**
     * @return true if a BLE scan may start: Bluetooth is on and the scan permission is granted (the location
     * permission on Android 11 and below, the Bluetooth scan and connect permissions above)
     */
    public boolean canScanForBleModules() {
        if (bluetoothAdapter == null || !hasConnectPermission() || !isAdapterEnabled()) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** @return a scanner for BLE UART modules; use it only after {@link #canScanForBleModules()} */
    @NonNull
    public BleScanner createBleScanner() {
        return new BleScanner(bluetoothAdapter);
    }

    // ----------------------------------------------------
    // 2. Connection Logic (Analogous to BluetoothClient1.Connect)
    // ----------------------------------------------------

    public synchronized void connect(@NonNull BluetoothDevice device) {
        if (bluetoothAdapter == null || !hasConnectPermission()) {
            notifyError(R.string.bt_permission_missing);
            return;
        }
        cancelThreads();
        recordEvent("connecting to a Bluetooth device");
        setState(State.CONNECTING);
        connectThread = new ConnectThread(device, BluetoothTransport.RFCOMM);
        connectThread.start();
    }

    /**
     * Connects to a BLE UART module (BT05, HM-10) over GATT. The module need not be paired. The rest of the app
     * does not see a difference: the link is a pair of streams like the RFCOMM socket.
     */
    public synchronized void connectBle(@NonNull BluetoothDevice device) {
        if (bluetoothAdapter == null || !hasConnectPermission()) {
            notifyError(R.string.bt_permission_missing);
            return;
        }
        cancelThreads();
        recordEvent("connecting to a Bluetooth LE device");
        setState(State.CONNECTING);
        connectThread = new ConnectThread(device, BluetoothTransport.BLE);
        connectThread.start();
    }

    /**
     * @return the transport that suits a paired device: BLE if Android knows it as LE only, RFCOMM otherwise
     * ({@link BluetoothTransport#forPairedDevice(int)}); RFCOMM if the type cannot be read
     */
    @NonNull
    @SuppressLint("MissingPermission") // Checked by hasConnectPermission() below
    public BluetoothTransport getPairedTransport(@NonNull BluetoothDevice device) {
        if (!hasConnectPermission()) {
            return BluetoothTransport.RFCOMM;
        }
        try {
            return BluetoothTransport.forPairedDevice(device.getType());
        } catch (SecurityException e) {
            Log.w(TAG, "Missing Bluetooth permission", e);
            return BluetoothTransport.RFCOMM;
        }
    }

    /**
     * Opens an in-process connection to a simulated dropController instead of a Bluetooth device.
     * Only reachable from the debug-only simulator entry in the Settings tab; ignored in release builds.
     */
    public synchronized void connectSimulator() {
        if (!simulatorAllowed) {
            Log.w(TAG, "The simulator is only available in debug builds");
            return;
        }
        cancelThreads();
        recordEvent("connecting to the simulated device");
        setState(State.CONNECTING);
        connected(null, new SimulatorLink(new DeviceSimulator()));
    }

    /**
     * Closes the connection. Tells the device first ([BYE]) if connected. Does not report an error.
     */
    public synchronized void disconnect() {
        writeGeneration++;
        ConnectedThread closing = connectedThread;
        connectedThread = null;
        cancelThreads();
        if (closing != null) {
            // Send BYE after any queued writes, then close the socket. The firmware does not close a drain valve on
            // [BYE], so a valve that may be open is closed first
            try {
                writeExecutor.execute(() -> {
                    if (openValveTracker.mayBeOpen()) {
                        closing.write(ProtocolEncoder.allValvesClose().getBytes(StandardCharsets.US_ASCII));
                    }
                    closing.write(ProtocolEncoder.bye().getBytes(StandardCharsets.US_ASCII));
                    // Recorded after [BYE] so the file log reads in the order things happened
                    recordEvent("disconnected by the app");
                    closing.cancel();
                    // Only if the close command did not get through
                    valvesLeftOpen();
                });
            } catch (RejectedExecutionException e) {
                recordEvent("disconnected by the app");
                closing.cancel();
                valvesLeftOpen();
            }
        }
        setState(State.DISCONNECTED);
    }

    /**
     * Cancels the connect and connected threads. Must be called with "this" locked.
     */
    private void cancelThreads() {
        if (connectThread != null) {
            connectThread.cancel();
            connectThread = null;
        }
        if (connectedThread != null) {
            // Replaced by a new connection: nothing was sent to the old device
            connectedThread.cancel();
            connectedThread = null;
            valvesLeftOpen();
        }
    }

    /**
     * Records that the link is gone and, if a drain valve may still be open, tells the listeners (the message to the
     * user stays in the {@link OpenValveTracker}). Can be called from any thread.
     */
    private void valvesLeftOpen() {
        openValveTracker.onLinkLost();
        List<Integer> valves = openValveTracker.getOpenValves();
        if (valves.isEmpty()) {
            return;
        }
        recordEvent("link gone with a valve possibly open: " + valves);
        mainHandler.post(() -> {
            for (Listener listener : listeners) {
                listener.onValvesMayBeOpen(valves);
            }
        });
    }

    // ----------------------------------------------------
    // 3. Data Transfer (Analogous to BluetoothClient1.SendText)
    // ----------------------------------------------------

    /**
     * Sends one message from a background thread. Messages are sent in order.
     *
     * @return false if not connected
     */
    public boolean send(@NonNull String message) {
        return sendAll(Collections.singletonList(message), 0);
    }

    /**
     * Sends the messages in order from a background thread, waiting delayMs between them so the
     * HC-06 and the Arduino SoftwareSerial buffer are not flooded.
     *
     * @return false if not connected
     */
    public boolean sendAll(@NonNull List<String> messages, long delayMs) {
        final ConnectedThread target;
        synchronized (this) {
            target = connectedThread;
        }
        if (target == null) {
            notifyError(R.string.bt_not_connected);
            return false;
        }

        final int generation = writeGeneration;
        final List<String> toSend = List.copyOf(messages);
        try {
            writeExecutor.execute(() -> {
                for (int i = 0; i < toSend.size(); i++) {
                    if (generation != writeGeneration) {
                        return; // The connection was closed; abandon the rest
                    }
                    target.write(toSend.get(i).getBytes(StandardCharsets.US_ASCII));
                    if (delayMs > 0 && i < toSend.size() - 1) {
                        try {
                            Thread.sleep(delayMs);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                    }
                }
            });
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "Write executor rejected the task", e);
            return false;
        }
        return true;
    }

    // ----------------------------------------------------
    // Inner Thread Classes for Bluetooth Operations
    // ----------------------------------------------------

    // Thread for initiating an outgoing connection
    private class ConnectThread extends Thread {
        private final BluetoothDevice mmDevice;
        private final BluetoothTransport mmTransport;
        private volatile BluetoothSocket mmSocket;
        private volatile boolean cancelled = false;

        ConnectThread(@NonNull BluetoothDevice device, @NonNull BluetoothTransport transport) {
            mmDevice = device;
            mmTransport = transport;
        }

        @SuppressLint("MissingPermission") // Checked in connect()
        @Override
        public void run() {
            recordEvent(describePhone());
            recordEvent(describeDevice(mmDevice));
            recordEvent("transport: " + (mmTransport == BluetoothTransport.BLE ? "BLE" : "RFCOMM"));
            if (mmTransport == BluetoothTransport.BLE) {
                runBle();
                return;
            }

            BluetoothSocket socket;
            try {
                socket = mmDevice.createRfcommSocketToServiceRecord(SPP_UUID);
            } catch (IOException | SecurityException e) {
                Log.w(TAG, "Socket creation failed", e);
                connectionFailed(this, "could not create the socket: " + describeError(e));
                return;
            }
            mmSocket = socket;
            if (cancelled) {
                closeQuietly(socket);
                return;
            }

            long startedAt = SystemClock.elapsedRealtime();
            try {
                // Always cancel discovery because it will slow down a connection. A failure here is not a reason
                // to give up: the connection may still work
                bluetoothAdapter.cancelDiscovery();
            } catch (SecurityException e) {
                Log.w(TAG, "Could not cancel discovery", e);
            }
            try {
                // Blocks until the connection succeeds or throws an exception
                socket.connect();
            } catch (IOException | SecurityException e) {
                closeQuietly(socket);
                if (!cancelled) {
                    Log.w(TAG, "Connect failed", e);
                    long elapsed = SystemClock.elapsedRealtime() - startedAt;
                    connectionFailed(this, describeError(e) + " after " + elapsed + " ms, "
                            + describeBondState(mmDevice));
                }
                return;
            }

            recordEvent("socket opened in " + (SystemClock.elapsedRealtime() - startedAt) + " ms");
            connected(this, new RfcommLink(socket));
        }

        // BLE: opens the GATT link (blocks until it is ready) and hands it to the same connected thread as RFCOMM
        private void runBle() {
            long startedAt = SystemClock.elapsedRealtime();
            BleLink link;
            try {
                link = BleLink.open(appContext, mmDevice, BluetoothHelper.this::recordEvent);
            } catch (IOException e) {
                if (!cancelled) {
                    Log.w(TAG, "BLE connect failed", e);
                    connectionFailed(this, describeError(e) + " after "
                            + (SystemClock.elapsedRealtime() - startedAt) + " ms");
                }
                return;
            }
            if (cancelled) {
                link.close();
                return;
            }
            recordEvent("BLE link ready in " + (SystemClock.elapsedRealtime() - startedAt) + " ms");
            connected(this, link);
        }

        // Closes the client socket and causes the thread to finish
        void cancel() {
            cancelled = true;
            interrupt(); // Ends a BLE connection attempt that waits for a GATT callback
            BluetoothSocket socket = mmSocket;
            if (socket != null) {
                closeQuietly(socket);
            }
        }
    }

    // Thread for handling incoming data. Outgoing data is written from the write executor.
    private class ConnectedThread extends Thread {
        private final DeviceLink mmLink;
        private final InputStream mmInStream;
        private final OutputStream mmOutStream;
        private final MessageFramer framer = new MessageFramer();
        private volatile boolean cancelled = false;

        ConnectedThread(@NonNull DeviceLink link) throws IOException {
            mmLink = link;
            mmInStream = link.getInputStream();
            mmOutStream = link.getOutputStream();
        }

        @Override
        public void run() {
            byte[] buffer = new byte[256];
            String reason = "the device closed the connection";

            // Keep listening to the InputStream while connected
            while (!cancelled) {
                try {
                    int bytes = mmInStream.read(buffer);
                    if (bytes < 0) {
                        break; // End of stream: the remote side closed the connection
                    }
                    for (String payload : framer.feed(buffer, 0, bytes)) {
                        recordReceived(payload);
                        deliverMessage(DeviceMessage.parse(payload));
                    }
                } catch (IOException e) {
                    reason = describeError(e);
                    break;
                }
            }

            // Stream ended or failed: report only if we did not cancel it ourselves
            if (!cancelled) {
                connectionLost(this, reason);
            }
        }

        void write(@NonNull byte[] bytes) {
            if (cancelled) {
                return;
            }
            try {
                mmOutStream.write(bytes);
                mmOutStream.flush();
                String message = new String(bytes, StandardCharsets.US_ASCII);
                if (openValveTracker.onMessageWritten(message)) {
                    mainHandler.post(() -> {
                        for (Listener listener : listeners) {
                            listener.onOpenValvesChanged();
                        }
                    });
                }
                recordSent(message);
            } catch (IOException e) {
                Log.w(TAG, "Write failed", e);
                recordEvent("write failed: " + e.getMessage());
                notifyError(R.string.bt_send_error);
            }
        }

        void cancel() {
            cancelled = true;
            mmLink.close();
        }
    }

    // Real Bluetooth Classic SPP link (RFCOMM socket)
    private static final class RfcommLink implements DeviceLink {
        private final BluetoothSocket mmSocket;

        RfcommLink(@NonNull BluetoothSocket socket) {
            mmSocket = socket;
        }

        @NonNull
        @Override
        public InputStream getInputStream() throws IOException {
            return mmSocket.getInputStream();
        }

        @NonNull
        @Override
        public OutputStream getOutputStream() throws IOException {
            return mmSocket.getOutputStream();
        }

        @Override
        public void close() {
            closeQuietly(mmSocket);
        }
    }

    // ----------------------------------------------------
    // Helper methods for status reporting
    // ----------------------------------------------------

    private void recordSent(@NonNull String message) {
        long now = System.currentTimeMillis();
        writeToFileLog(() -> protocolFileLog.sent(message, now));
    }

    private void recordReceived(@NonNull String payload) {
        long now = System.currentTimeMillis();
        writeToFileLog(() -> protocolFileLog.received(payload, now));
    }

    private void recordEvent(@NonNull String description) {
        long now = System.currentTimeMillis();
        writeToFileLog(() -> protocolFileLog.event(description, now));
    }

    private void writeToFileLog(@NonNull Runnable write) {
        try {
            fileLogExecutor.execute(write);
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "File log executor rejected the task", e);
        }
    }

    private synchronized void connected(@Nullable ConnectThread caller, @NonNull DeviceLink link) {
        if (caller != null && connectThread != caller) {
            // Cancelled or replaced while connecting
            link.close();
            return;
        }
        if (caller != null) {
            connectThread = null;
        }

        ConnectedThread thread;
        try {
            thread = new ConnectedThread(link);
        } catch (IOException e) {
            Log.w(TAG, "Failed to get streams", e);
            recordEvent("connection failed: could not open the streams");
            link.close();
            setState(State.DISCONNECTED);
            notifyError(R.string.bt_connection_failed);
            return;
        }
        connectedThread = thread;
        // The state and the event come first: the reader thread may deliver the first message (and a lost
        // connection) right after it starts, and the log and the listeners must see "connected" before that
        recordEvent("connected");
        setState(State.CONNECTED);
        thread.start();
    }

    private synchronized void connectionFailed(@NonNull ConnectThread caller, @NonNull String reason) {
        if (connectThread != caller) {
            return;
        }
        connectThread = null;
        recordEvent("connection failed: " + reason);
        setState(State.DISCONNECTED);
        notifyError(R.string.bt_connection_failed);
    }

    private synchronized void connectionLost(@NonNull ConnectedThread caller, @NonNull String reason) {
        if (connectedThread != caller) {
            return;
        }
        connectedThread = null;
        writeGeneration++;
        caller.cancel();
        recordEvent("connection lost: " + reason);
        valvesLeftOpen();
        setState(State.DISCONNECTED);
        notifyError(R.string.bt_connection_lost);
    }

    // ----------------------------------------------------
    // Diagnostics written to the communication log
    // ----------------------------------------------------

    @NonNull
    private static String describePhone() {
        return "phone: " + Build.MANUFACTURER + " " + Build.MODEL + ", Android " + Build.VERSION.RELEASE
                + " (API " + Build.VERSION.SDK_INT + ")";
    }

    @NonNull
    private static String describeError(@NonNull Exception e) {
        String message = e.getMessage();
        return e.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }

    @SuppressLint("MissingPermission") // Checked in connect()
    @NonNull
    private static String describeDevice(@NonNull BluetoothDevice device) {
        StringBuilder sb = new StringBuilder("device: ");
        try {
            sb.append(device.getName()).append(' ').append(device.getAddress());
            sb.append(", ").append(describeBondState(device));
            sb.append(", type ").append(describeType(device.getType()));
            BluetoothClass deviceClass = device.getBluetoothClass();
            sb.append(", class ").append(deviceClass == null ? "unknown"
                    : Integer.toHexString(deviceClass.getDeviceClass()));
            ParcelUuid[] uuids = device.getUuids();
            if (uuids == null || uuids.length == 0) {
                sb.append(", services: none known");
            } else {
                sb.append(", services:");
                for (ParcelUuid uuid : uuids) {
                    sb.append(' ').append(uuid.getUuid().toString().substring(0, 8));
                }
            }
        } catch (SecurityException e) {
            sb.append("not readable: ").append(describeError(e));
        }
        return sb.toString();
    }

    @SuppressLint("MissingPermission") // Checked in connect()
    @NonNull
    private static String describeBondState(@NonNull BluetoothDevice device) {
        try {
            switch (device.getBondState()) {
                case BluetoothDevice.BOND_BONDED:
                    return "paired";
                case BluetoothDevice.BOND_BONDING:
                    return "pairing";
                default:
                    return "not paired";
            }
        } catch (SecurityException e) {
            return "pairing state unknown";
        }
    }

    @NonNull
    private static String describeType(int type) {
        switch (type) {
            case BluetoothDevice.DEVICE_TYPE_CLASSIC:
                return "classic";
            case BluetoothDevice.DEVICE_TYPE_LE:
                return "LE only";
            case BluetoothDevice.DEVICE_TYPE_DUAL:
                return "dual";
            default:
                return "unknown";
        }
    }

    private synchronized void setState(@NonNull State newState) {
        if (state == newState) {
            return;
        }
        state = newState;
        mainHandler.post(() -> {
            for (Listener listener : listeners) {
                listener.onStateChanged(newState);
            }
        });
    }

    private void deliverMessage(@NonNull DeviceMessage message) {
        mainHandler.post(() -> {
            for (Listener listener : listeners) {
                listener.onMessageReceived(message);
            }
        });
    }

    private void notifyError(@StringRes int messageResId) {
        mainHandler.post(() -> {
            for (Listener listener : listeners) {
                listener.onError(messageResId);
            }
        });
    }

    private static void closeQuietly(@NonNull BluetoothSocket socket) {
        try {
            socket.close();
        } catch (IOException e) {
            // Ignore failure during close
        }
    }
}
