package edu.hitsz.aircraftwar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.function.Consumer;

final class ServerAddressDialog {
    private static final String HOST = "server_host";
    private static final String EMULATOR_HOST = "10.0.2.2";

    private ServerAddressDialog() {
    }

    static void show(Activity activity, int title, Consumer<String> onConnect) {
        var settings = activity.getSharedPreferences("network", Context.MODE_PRIVATE);
        // 创建单行输入框
        EditText address = new EditText(activity);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setSingleLine(true);
        address.setHint(R.string.server_address);
        address.setText(settings.getString(HOST, EMULATOR_HOST));
        FrameLayout form = new FrameLayout(activity);
        int margin = activity.getResources().getDimensionPixelSize(R.dimen.space_24);
        form.setPadding(margin, 0, margin, 0);
        form.addView(address, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(R.string.server_address_help)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.connect, null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String host = address.getText().toString().trim();
            if (!isValidHost(host)) {
                address.setError(activity.getString(R.string.server_address_invalid));
                return;
            }
            settings.edit().putString(HOST, host).apply();
            dialog.dismiss();
            onConnect.accept(host);
        });
    }

    private static boolean isValidHost(String host) {
        try {
            return new URI("http", null, host, -1, null, null, null).getHost() != null;
        } catch (URISyntaxException exception) {
            return false;
        }
    }
}
