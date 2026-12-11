package com.example.dropcontroller.fragments;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.dropcontroller.DropControllerApp;
import com.example.dropcontroller.R;
import com.example.dropcontroller.data.Limits;
import com.example.dropcontroller.logic.OpenValveTracker;
import com.example.dropcontroller.logic.ProtocolEncoder;
import com.example.dropcontroller.services.BluetoothHelper;
import com.example.dropcontroller.services.SequenceRunner;
import com.google.android.material.materialswitch.MaterialSwitch;

/**
 * Drain tab: opens and closes a valve manually ([O&lt;v&gt;1] / [O&lt;v&gt;0]).
 * <p>
 * The valve state lives in the device, not in the app, and the firmware keeps a drain valve open until it is told to
 * close it. So all valves are closed ([OX]) when the tab is left, and the app remembers the valves that may be open
 * ({@link OpenValveTracker}, shared through the {@link BluetoothHelper}): after a lost link the switches stay on and a
 * message says which valve may still be open. The valves cannot be changed while a sequence runs: the device does
 * not read any command then.
 */
public class DrainFragment extends Fragment {

    private BluetoothHelper bluetoothHelper;
    private SequenceRunner sequenceRunner;
    private OpenValveTracker openValves;
    private final MaterialSwitch[] valveSwitches = new MaterialSwitch[Limits.MAX_SOLENOID];
    private Button closeAllButton;
    private View warningCard;
    private TextView warningText;

    // True while the switches are changed by the code, so the change listeners do not send anything
    private boolean binding;

    private final BluetoothHelper.Listener bluetoothListener = new BluetoothHelper.Listener() {
        @Override
        public void onStateChanged(@NonNull BluetoothHelper.State state) {
            // The switches show what the app believes is open, also after the link was lost
            showOpenValves();
            updateEnabled();
        }

        @Override
        public void onOpenValvesChanged() {
            // Only the warning: the switches are the user's, a later write may still be on its way
            updateEnabled();
        }
        @Override
        public void onError(int messageResId) {
            if (isAdded()) {
                Toast.makeText(requireContext(), messageResId, Toast.LENGTH_LONG).show();
            }
        }
    };

    private final SequenceRunner.Listener sequenceListener = active -> updateEnabled();

    public DrainFragment() {
        // Required empty public constructor
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_drain, container, false);
        DropControllerApp app = (DropControllerApp) requireActivity().getApplication();
        bluetoothHelper = app.getBluetoothHelper();
        sequenceRunner = app.getSequenceRunner();
        openValves = bluetoothHelper.getOpenValveTracker();

        LinearLayout valveList = view.findViewById(R.id.ll_valves);
        for (int i = 0; i < Limits.MAX_SOLENOID; i++) {
            final int valve = i + Limits.MIN_SOLENOID;
            MaterialSwitch valveSwitch = new MaterialSwitch(requireContext());
            valveSwitch.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            valveSwitch.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
            valveSwitch.setText(getString(R.string.drain_valve, valve));
            valveSwitch.setOnCheckedChangeListener((button, checked) -> {
                if (!binding) {
                    onValveToggled(valve, checked);
                }
            });
            valveList.addView(valveSwitch);
            valveSwitches[i] = valveSwitch;
        }

        closeAllButton = view.findViewById(R.id.btn_close_all);
        closeAllButton.setOnClickListener(v -> closeAll());
        warningCard = view.findViewById(R.id.card_drain_warning);
        warningText = view.findViewById(R.id.tv_drain_warning);
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        bluetoothHelper.addListener(bluetoothListener);
        sequenceRunner.addListener(sequenceListener);
        showOpenValves();
        updateEnabled();
    }

    @Override
    public void onPause() {
        super.onPause();
        bluetoothHelper.removeListener(bluetoothListener);
        sequenceRunner.removeListener(sequenceListener);
        // While a sequence runs the device would throw the command away, and no valve can be open then
        if (bluetoothHelper.isConnected() && !sequenceRunner.isActive()) {
            bluetoothHelper.send(ProtocolEncoder.allValvesClose());
        }
    }

    private void onValveToggled(int valve, boolean open) {
        String message = open ? ProtocolEncoder.valveOpen(valve) : ProtocolEncoder.valveClose(valve);
        if (sequenceRunner.isActive() || !bluetoothHelper.send(message)) {
            // Not connected (the helper reported it) or a sequence runs: put the switch back
            setSwitch(valve - Limits.MIN_SOLENOID, !open);
        }
    }

    private void closeAll() {
        if (!sequenceRunner.isActive() && bluetoothHelper.send(ProtocolEncoder.allValvesClose())) {
            setAllSwitches(false);
        }
    }

    private void setSwitch(int index, boolean checked) {
        binding = true;
        valveSwitches[index].setChecked(checked);
        binding = false;
    }

    private void setAllSwitches(boolean checked) {
        for (int i = 0; i < valveSwitches.length; i++) {
            setSwitch(i, checked);
        }
    }

    // The switch of a valve is on while the app thinks the valve may be open
    private void showOpenValves() {
        for (int i = 0; i < valveSwitches.length; i++) {
            setSwitch(i, openValves.isOpen(i + Limits.MIN_SOLENOID));
        }
    }

    private void updateEnabled() {
        // The tracker is updated by the write thread, a moment after a switch was touched: the warning is refreshed
        // by onOpenValvesChanged() when that happens
        boolean connected = bluetoothHelper.isConnected();
        boolean sequenceRunning = sequenceRunner.isActive();
        boolean usable = connected && !sequenceRunning;
        for (MaterialSwitch valveSwitch : valveSwitches) {
            valveSwitch.setEnabled(usable);
        }
        closeAllButton.setEnabled(usable);

        String text = null;
        if (sequenceRunning) {
            text = getString(R.string.drain_sequence_running);
        } else if (openValves.isLostWithOpenValves()) {
            String valves = TextUtils.join(", ", openValves.getOpenValves());
            text = getString(connected ? R.string.drain_warning_reconnected : R.string.drain_warning_link_lost,
                    valves);
        }
        warningCard.setVisibility(text != null ? View.VISIBLE : View.GONE);
        if (text != null) {
            warningText.setText(text);
        }
    }
}
