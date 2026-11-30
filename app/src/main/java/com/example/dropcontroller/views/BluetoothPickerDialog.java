package com.example.dropcontroller.views;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.example.dropcontroller.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Bluetooth device picker / BLE search popup.
 *
 * <p>Unlike the stock {@code AlertDialog} button bar, "Search BLE modules" is always stacked above "Cancel" in a
 * vertical panel whose buttons span the full dialog width, so the button can neither end up under Cancel nor
 * be pushed outside the popup. The dialog is a regular Material alert dialog with a custom view: its height follows
 * the content and the alert layout shrinks the middle part (which scrolls) when the screen is too small.
 */
public final class BluetoothPickerDialog {

    /** Callbacks for the picker. Cancel/settings actions fire after the dialog has been dismissed. */
    public interface Actions {
        /** "Search BLE modules" tapped. */
        void onSearchBle();

        /** "Cancel" tapped (the dialog is already dismissed). */
        default void onCancel() {
        }

        /** Optional "Open Bluetooth settings" tapped (the dialog is already dismissed). */
        default void onOpenBluetoothSettings() {
        }
    }

    private BluetoothPickerDialog() {
    }

    /**
     * Message-only popup with "Search BLE modules" above "Cancel".
     *
     * @param withOpenSettings also show an "Open Bluetooth settings" button above "Search BLE modules"
     */
    @NonNull
    public static AlertDialog showMessage(@NonNull Context context, @StringRes int titleRes,
                                          @NonNull CharSequence message, boolean withOpenSettings,
                                          @NonNull Actions actions) {
        View root = inflateRoot(context, titleRes);
        AlertDialog dialog = new MaterialAlertDialogBuilder(context).setView(root).create();

        TextView messageView = root.findViewById(R.id.tv_message);
        messageView.setText(message);
        if (withOpenSettings) {
            MaterialButton openSettings = root.findViewById(R.id.btn_open_settings);
            openSettings.setVisibility(View.VISIBLE);
            openSettings.setText(R.string.bt_open_settings);
            openSettings.setOnClickListener(v -> {
                dialog.dismiss();
                actions.onOpenBluetoothSettings();
            });
        }
        wireSearchAndCancel(root, dialog, actions);
        root.findViewById(R.id.scroll_content).setVisibility(View.VISIBLE);
        dialog.show();
        return dialog;
    }

    /**
     * Device list popup with "Search BLE modules" above "Cancel". Tapping a row dismisses the popup and
     * invokes {@code itemClickListener}.
     */
    @NonNull
    public static AlertDialog showList(@NonNull Context context, @StringRes int titleRes,
                                       @NonNull ListAdapter adapter,
                                       @NonNull AdapterView.OnItemClickListener itemClickListener,
                                       @NonNull Actions actions) {
        View root = inflateRoot(context, titleRes);
        AlertDialog dialog = new MaterialAlertDialogBuilder(context).setView(root).create();

        ListView list = root.findViewById(R.id.lv_devices);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            dialog.dismiss();
            itemClickListener.onItemClick(parent, view, position, id);
        });
        wireSearchAndCancel(root, dialog, actions);
        root.findViewById(R.id.scroll_content).setVisibility(View.GONE);
        list.setVisibility(View.VISIBLE);
        dialog.show();
        return dialog;
    }

    // ---------------------------------------------------------------------

    @NonNull
    @SuppressLint("InflateParams") // Dialog content: there is no parent yet
    private static View inflateRoot(@NonNull Context context, @StringRes int titleRes) {
        // The builder's themed context, so ?attr/... resolves against the Material dialog theme
        Context themed = new MaterialAlertDialogBuilder(context).getContext();
        View root = LayoutInflater.from(themed).inflate(R.layout.dialog_bluetooth_picker, null);
        TextView title = root.findViewById(R.id.tv_title);
        title.setText(titleRes);
        return root;
    }

    private static void wireSearchAndCancel(@NonNull View root, @NonNull AlertDialog dialog,
                                            @NonNull Actions actions) {
        MaterialButton search = root.findViewById(R.id.btn_search_ble);
        MaterialButton cancel = root.findViewById(R.id.btn_cancel);
        search.setOnClickListener(v -> {
            // Search opens its own popup; dismiss this one first
            dialog.dismiss();
            actions.onSearchBle();
        });
        cancel.setOnClickListener(v -> {
            dialog.dismiss();
            actions.onCancel();
        });
    }
}
