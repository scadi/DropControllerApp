package com.example.dropcontroller.views;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.widget.AdapterView;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatDialog;

import com.example.dropcontroller.R;
import com.google.android.material.button.MaterialButton;

/**
 * Bluetooth device picker / BLE search popup.
 *
 * <p>Unlike the stock {@code AlertDialog} button bar, "Search BLE modules" is always stacked above "Cancel" in a
 * vertical panel whose buttons span the full dialog width, so the button can neither end up under Cancel nor
 * be pushed outside the popup. The middle content scrolls; {@link #boundWindow(AppCompatDialog, Context)}
 * caps the window to the screen with a margin so nothing leaves the visible area on small screens.
 */
public final class BluetoothPickerDialog {

    // Keep Material 3 dialog styling (rounded surface, title/body styles, themed buttons)
    private static final int DIALOG_THEME = com.google.android.material.R.style.ThemeOverlay_Material3_MaterialAlertDialog;
    // Phone-width dialogs match the stock alert width; wider screens stop growing past this
    private static final int DIALOG_MAX_WIDTH_DP = 560;
    // Always leave this much space to the screen edge on every side
    private static final int SCREEN_MARGIN_DP = 24;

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
    public static AppCompatDialog showMessage(@NonNull Context context, @StringRes int titleRes,
                                              @NonNull CharSequence message, boolean withOpenSettings,
                                              @NonNull Actions actions) {
        AppCompatDialog dialog = createDialog(context, titleRes);
        MaterialButton openSettings = dialog.findViewById(R.id.btn_open_settings);

        TextView messageView = dialog.findViewById(R.id.tv_message);
        messageView.setText(message);
        if (withOpenSettings) {
            openSettings.setVisibility(View.VISIBLE);
            openSettings.setText(R.string.bt_open_settings);
            openSettings.setOnClickListener(v -> {
                dialog.dismiss();
                actions.onOpenBluetoothSettings();
            });
        }
        wireSearchAndCancel(dialog, actions);
        dialog.findViewById(R.id.scroll_content).setVisibility(View.VISIBLE);
        dialog.show();
        boundWindow(dialog, context); // window exists only after show()
        return dialog;
    }

    /**
     * Device list popup with "Search BLE modules" above "Cancel". Tapping a row dismisses the popup and
     * invokes {@code itemClickListener}.
     */
    @NonNull
    public static AppCompatDialog showList(@NonNull Context context, @StringRes int titleRes,
                                           @NonNull ListAdapter adapter,
                                           @NonNull AdapterView.OnItemClickListener itemClickListener,
                                           @NonNull Actions actions) {
        AppCompatDialog dialog = createDialog(context, titleRes);
        ListView list = dialog.findViewById(R.id.lv_devices);

        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            dialog.dismiss();
            itemClickListener.onItemClick(parent, view, position, id);
        });
        wireSearchAndCancel(dialog, actions);
        dialog.findViewById(R.id.scroll_content).setVisibility(View.GONE);
        list.setVisibility(View.VISIBLE);
        dialog.show();
        boundWindow(dialog, context); // window exists only after show()
        return dialog;
    }

    // ---------------------------------------------------------------------

    @NonNull
    @SuppressLint("InflateParams") // Dialog root: there is no parent yet; window applies MATCH_PARENT
    private static AppCompatDialog createDialog(@NonNull Context context, @StringRes int titleRes) {
        AppCompatDialog dialog = new AppCompatDialog(context, DIALOG_THEME);
        // Inflate with the dialog's own theme so ?attr/... resolves against DIALOG_THEME, not just the app theme
        View root = LayoutInflater.from(dialog.getContext()).inflate(R.layout.dialog_bluetooth_picker, null);
        dialog.setContentView(root);
        dialog.setCancelable(true);
        TextView title = dialog.findViewById(R.id.tv_title);
        title.setText(titleRes);
        return dialog;
    }

    private static void wireSearchAndCancel(@NonNull AppCompatDialog dialog, @NonNull Actions actions) {
        MaterialButton search = dialog.findViewById(R.id.btn_search_ble);
        MaterialButton cancel = dialog.findViewById(R.id.btn_cancel);
        search.setOnClickListener(v -> {
            // Search re-opens its own popup; dismiss this one first (matches the previous neutral button)
            dialog.dismiss();
            actions.onSearchBle();
        });
        cancel.setOnClickListener(v -> {
            dialog.dismiss();
            actions.onCancel();
        });
    }

    /**
     * Caps the window to the screen (with a margin on every side) and to a sane max width. The content
     * scrolls inside, so buttons stay visible and nothing can leave the popup.
     */
    private static void boundWindow(@NonNull AppCompatDialog dialog, @NonNull Context context) {
        Window window = dialog.getWindow();
        if (window == null) {
            return;
        }
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int marginPx = Math.round(SCREEN_MARGIN_DP * dm.density);
        int maxWidthPx = Math.min(dm.widthPixels - 2 * marginPx, Math.round(DIALOG_MAX_WIDTH_DP * dm.density));
        int maxHeightPx = dm.heightPixels - 2 * marginPx;
        window.setLayout(Math.max(maxWidthPx, 1), Math.max(maxHeightPx, 1));
    }
}
