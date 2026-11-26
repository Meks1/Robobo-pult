package lv.robobobo.pult;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final int REQ_BT = 1;
    private static final int BLUE = Color.rgb(63, 81, 181);
    private static final String[] NAMES = {
            "J1 · Основание (поворот)",
            "J2 · Плечо (наклон)",
            "J3 · Рейка (выдвижение)"
    };

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
    private final LinkedList<String> logLines = new LinkedList<>();

    private BluetoothAdapter adapter;
    private volatile BluetoothSocket socket;
    private volatile OutputStream out;

    private TextView status;
    private TextView log;
    private Button connectBtn;
    private final SeekBar[] angleBars = new SeekBar[3];
    private final TextView[] angleLabels = new TextView[3];

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = bm != null ? bm.getAdapter() : null;
        setContentView(buildUi());
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.setMargins(dp(2), 0, dp(2), 0);
        return p;
    }

    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(String s, View.OnClickListener l) {
        Button btn = new Button(this);
        btn.setText(s);
        btn.setAllCaps(false);
        btn.setOnClickListener(l);
        return btn;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(10), dp(14), dp(24));
        scroll.addView(root);

        LinearLayout top = row();
        connectBtn = button("Подключиться", v -> onConnectClick());
        top.addView(connectBtn, weight());
        top.addView(button("Статус и ток", v -> send("?")), weight());
        root.addView(top, fill());

        status = text("Не подключено", 15, true);
        status.setPadding(0, dp(4), 0, dp(4));
        root.addView(status, fill());

        for (int i = 0; i < 3; i++) addMotor(root, i);

        TextView g = text("Общие", 18, true);
        g.setTextColor(BLUE);
        g.setPadding(0, dp(18), 0, dp(4));
        root.addView(g, fill());

        CheckBox hold = new CheckBox(this);
        hold.setText("Удерживать моторы (тратит батарейки)");
        hold.setOnCheckedChangeListener((c, on) -> send("HOLD " + (on ? 1 : 0)));
        root.addView(hold, fill());

        LinearLayout limRow = row();
        limRow.addView(text("Защита по току, мА: ", 15, false));
        EditText lim = new EditText(this);
        lim.setText("1500");
        lim.setInputType(EditorInfo.TYPE_CLASS_NUMBER);
        limRow.addView(lim, weight());
        limRow.addView(button("Задать", v -> send("LIM " + lim.getText().toString().trim())), weight());
        root.addView(limRow, fill());

        root.addView(button("Все в 0°", v -> {
            send("HOME");
            for (int i = 0; i < 3; i++) angleBars[i].setProgress(0);
        }), fill());

        Button stop = button("СТОП", v -> send("STOP"));
        stop.setTextSize(26);
        stop.setTypeface(Typeface.DEFAULT_BOLD);
        stop.setTextColor(Color.WHITE);
        stop.setBackgroundColor(Color.rgb(229, 57, 53));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(80));
        sp.setMargins(0, dp(10), 0, dp(10));
        root.addView(stop, sp);

        LinearLayout cmdRow = row();
        EditText cmd = new EditText(this);
        cmd.setHint("Команда, например A1 90");
        cmd.setSingleLine(true);
        cmdRow.addView(cmd, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        cmdRow.addView(button("Отправить", v -> {
            String t = cmd.getText().toString().trim();
            if (!t.isEmpty()) {
                send(t);
                cmd.setText("");
            }
        }), weight());
        root.addView(cmdRow, fill());

        root.addView(text("Ответ робота:", 14, false), fill());
        log = text("", 13, false);
        log.setTypeface(Typeface.MONOSPACE);
        log.setBackgroundColor(Color.rgb(235, 235, 235));
        log.setPadding(dp(8), dp(8), dp(8), dp(8));
        log.setMinLines(6);
        root.addView(log, fill());

        return scroll;
    }

    private void addMotor(LinearLayout root, int i) {
        final int n = i + 1;

        TextView name = text(NAMES[i], 18, true);
        name.setTextColor(BLUE);
        name.setPadding(0, dp(16), 0, 0);
        root.addView(name, fill());

        TextView angle = text("Угол: 0°", 24, true);
        angleLabels[i] = angle;
        root.addView(angle, fill());

        SeekBar bar = new SeekBar(this);
        bar.setMax(360);
        bar.setPadding(dp(16), dp(12), dp(16), dp(12));
        angleBars[i] = bar;
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                angle.setText("Угол: " + p + "°");
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                send("A" + n + " " + s.getProgress());
            }
        });
        root.addView(bar, fill());

        LinearLayout steps = row();
        int[] deltas = {-10, -1, 1, 10};
        for (int d : deltas) {
            String label = (d > 0 ? "+" : "−") + Math.abs(d) + "°";
            steps.addView(button(label, v -> {
                int p = Math.max(0, Math.min(360, bar.getProgress() + d));
                bar.setProgress(p);
                send("A" + n + " " + p);
            }), weight());
        }
        root.addView(steps, fill());

        LinearLayout speedRow = row();
        speedRow.addView(text("Скорость ", 15, false));
        SeekBar speed = new SeekBar(this);
        speed.setMax(14);
        speed.setProgress(7);
        TextView speedVal = text("8 об/мин", 15, true);
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                speedVal.setText((p + 1) + " об/мин");
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                send("S" + n + " " + (s.getProgress() + 1));
            }
        });
        speedRow.addView(speed, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        speedRow.addView(speedVal);
        root.addView(speedRow, fill());

        LinearLayout extra = row();
        CheckBox inv = new CheckBox(this);
        inv.setText("Обратно");
        inv.setOnCheckedChangeListener((c, on) -> send("I" + n + " " + (on ? 1 : 0)));
        extra.addView(inv, weight());
        extra.addView(button("Сделать 0°", v -> {
            send("Z" + n);
            bar.setProgress(0);
        }), weight());
        root.addView(extra, fill());
    }

    private boolean hasBtPermission() {
        if (Build.VERSION.SDK_INT < 31) return true;
        return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private void onConnectClick() {
        if (socket != null) {
            disconnect("Отключено");
            return;
        }
        if (adapter == null) {
            status.setText("На этом телефоне нет Bluetooth");
            return;
        }
        if (!hasBtPermission()) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_BT);
            return;
        }
        if (!adapter.isEnabled()) {
            status.setText("Включи Bluetooth в телефоне");
            return;
        }
        showDevices();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_BT) {
            if (hasBtPermission()) onConnectClick();
            else status.setText("Нужно разрешение «Устройства поблизости»");
        }
    }

    private void showDevices() {
        final List<BluetoothDevice> list = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        try {
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            for (BluetoothDevice d : bonded) {
                list.add(d);
                String nm = d.getName();
                names.add((nm == null ? "?" : nm) + "\n" + d.getAddress());
            }
        } catch (SecurityException e) {
            status.setText("Нет разрешения на Bluetooth");
            return;
        }
        if (list.isEmpty()) {
            status.setText("Сначала сделай пару с Robobobo в настройках Bluetooth");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Выбери Robobobo")
                .setItems(names.toArray(new String[0]), (dlg, which) -> connect(list.get(which)))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void connect(BluetoothDevice dev) {
        status.setText("Подключаюсь…");
        connectBtn.setEnabled(false);
        new Thread(() -> {
            BluetoothSocket s = null;
            try {
                try {
                    adapter.cancelDiscovery();
                } catch (SecurityException ignored) {
                }
                try {
                    s = dev.createRfcommSocketToServiceRecord(SPP);
                    s.connect();
                } catch (Exception first) {
                    closeQuietly(s);
                    s = (BluetoothSocket) dev.getClass().getMethod("createRfcommSocket", int.class).invoke(dev, 1);
                    s.connect();
                }
                final BluetoothSocket ok = s;
                socket = ok;
                out = ok.getOutputStream();
                ui.post(() -> {
                    status.setText("Подключено ✔");
                    connectBtn.setText("Отключить");
                    connectBtn.setEnabled(true);
                    send("?");
                });
                readLoop(ok.getInputStream());
            } catch (Exception e) {
                closeQuietly(s);
                ui.post(() -> {
                    status.setText("Не получилось подключиться. Робот включён?");
                    connectBtn.setEnabled(true);
                });
            }
        }).start();
    }

    private void readLoop(InputStream in) {
        byte[] buf = new byte[256];
        java.io.ByteArrayOutputStream pending = new java.io.ByteArrayOutputStream();
        try {
            while (true) {
                int len = in.read(buf);
                if (len < 0) break;
                for (int k = 0; k < len; k++) {
                    byte c = buf[k];
                    if (c == '\n') {
                        String s = new String(pending.toByteArray(), StandardCharsets.UTF_8).trim();
                        pending.reset();
                        if (!s.isEmpty()) {
                            ui.post(() -> addLog(s));
                        }
                    } else {
                        pending.write(c);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        ui.post(() -> {
            if (socket != null) disconnect("Связь потеряна");
        });
    }

    private void disconnect(String why) {
        BluetoothSocket s = socket;
        socket = null;
        out = null;
        closeQuietly(s);
        status.setText(why);
        connectBtn.setText("Подключиться");
        connectBtn.setEnabled(true);
    }

    private void closeQuietly(BluetoothSocket s) {
        if (s == null) return;
        try {
            s.close();
        } catch (Exception ignored) {
        }
    }

    private void addLog(String s) {
        logLines.add(s);
        while (logLines.size() > 12) logLines.removeFirst();
        log.setText(android.text.TextUtils.join("\n", logLines));
    }

    private void send(String cmd) {
        final OutputStream o = out;
        if (o == null) {
            status.setText("Сначала нажми «Подключиться»");
            return;
        }
        sender.execute(() -> {
            try {
                o.write((cmd + "\n").getBytes(StandardCharsets.UTF_8));
                o.flush();
            } catch (Exception e) {
                ui.post(() -> {
                    if (socket != null) disconnect("Связь потеряна");
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        closeQuietly(socket);
        socket = null;
        sender.shutdownNow();
    }
}
