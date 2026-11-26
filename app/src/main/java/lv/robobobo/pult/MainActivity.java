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
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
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

    private static final int BG = Color.rgb(20, 22, 27);
    private static final int CARD = Color.rgb(30, 33, 41);
    private static final int LINE = Color.rgb(44, 48, 58);
    private static final int BTN = Color.rgb(39, 43, 53);
    private static final int TEXT = Color.rgb(238, 240, 244);
    private static final int MUTED = Color.rgb(154, 161, 173);
    private static final int ACCENT = Color.rgb(79, 157, 255);
    private static final int OK = Color.rgb(60, 207, 122);
    private static final int RED = Color.rgb(255, 90, 90);

    private static final String[] NAMES = {"J1 · Основание", "J2 · Плечо", "J3 · Рейка"};
    private static final String[] SUBS = {"поворот", "наклон", "выдвижение"};
    private static final int[] MAX_DEG = {1000, 360, 125};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
    private final LinkedList<String> logLines = new LinkedList<>();

    private BluetoothAdapter adapter;
    private volatile BluetoothSocket socket;
    private volatile OutputStream out;

    private View dot;
    private TextView connText;
    private TextView hint;
    private TextView log;
    private Button connectBtn;
    private final SeekBar[] angleBars = new SeekBar[3];

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = bm != null ? bm.getAdapter() : null;
        setContentView(buildUi());
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable shape(int fill, int radius, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    private Drawable pressable(int fill, int radius, int stroke) {
        return new RippleDrawable(ColorStateList.valueOf(Color.argb(60, 255, 255, 255)), shape(fill, radius, stroke), null);
    }

    private LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams fillTop(int top) {
        LinearLayout.LayoutParams p = fill();
        p.topMargin = dp(top);
        return p;
    }

    private LinearLayout.LayoutParams weight(float w) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        p.setMargins(dp(3), 0, dp(3), 0);
        return p;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return t;
    }

    private Button button(String s, int fill, int textColor, View.OnClickListener l) {
        Button btn = new Button(this);
        btn.setText(s);
        btn.setAllCaps(false);
        btn.setTextSize(15);
        btn.setTextColor(textColor);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btn.setBackground(pressable(fill, 12, fill == BTN ? LINE : 0));
        btn.setStateListAnimator(null);
        btn.setMinHeight(dp(46));
        btn.setMinimumHeight(dp(46));
        btn.setPadding(dp(8), 0, dp(8), 0);
        btn.setOnClickListener(l);
        return btn;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(shape(CARD, 18, LINE));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        return c;
    }

    private void tint(SeekBar s) {
        s.setProgressTintList(ColorStateList.valueOf(ACCENT));
        s.setThumbTintList(ColorStateList.valueOf(ACCENT));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(LINE));
    }

    private CheckBox check(String s) {
        CheckBox c = new CheckBox(this);
        c.setText(s);
        c.setTextColor(MUTED);
        c.setTextSize(14);
        c.setButtonTintList(ColorStateList.valueOf(ACCENT));
        return c;
    }

    private EditText field(String value, String hintText, boolean number) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hintText);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setTextSize(15);
        e.setSingleLine(true);
        e.setBackground(shape(BTN, 12, LINE));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER);
        return e;
    }

    private View buildUi() {
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(BG);

        LinearLayout header = row();
        header.setPadding(dp(16), dp(14), dp(16), dp(10));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text("Robobobo", 24, TEXT, true));
        LinearLayout pill = row();
        dot = new View(this);
        dot.setBackground(shape(RED, 5, 0));
        LinearLayout.LayoutParams dp10 = new LinearLayout.LayoutParams(dp(9), dp(9));
        dp10.rightMargin = dp(6);
        pill.addView(dot, dp10);
        connText = text("нет связи", 13, MUTED, false);
        pill.addView(connText);
        titles.addView(pill);
        header.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        connectBtn = button("Подключиться", ACCENT, Color.WHITE, v -> onConnectClick());
        header.addView(connectBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        screen.addView(header, fill());

        View divider = new View(this);
        divider.setBackgroundColor(LINE);
        screen.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(10), dp(14), dp(20));
        scroll.addView(root);
        screen.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        hint = text("Сделай пару с Robobobo в настройках Bluetooth и нажми «Подключиться»", 13, MUTED, false);
        hint.setPadding(dp(4), 0, dp(4), dp(4));
        root.addView(hint, fill());

        for (int i = 0; i < 3; i++) root.addView(motorCard(i), fillTop(10));

        root.addView(sectionTitle("Общие настройки"), fillTop(18));
        LinearLayout g = card();
        CheckBox hold = check("Удерживать моторы на месте\n(держат положение, но тратят батарейки)");
        hold.setOnCheckedChangeListener((c, on) -> send("HOLD " + (on ? 1 : 0)));
        g.addView(hold, fill());

        LinearLayout limRow = row();
        limRow.addView(text("Защита по току", 14, MUTED, false), weight(1.3f));
        EditText lim = field("1500", "мА", true);
        limRow.addView(lim, weight(1f));
        limRow.addView(button("Задать", BTN, TEXT, v -> send("LIM " + lim.getText().toString().trim())), weight(1f));
        g.addView(limRow, fillTop(8));
        TextView limHint = text("мА, 0 = выключена", 12, MUTED, false);
        limHint.setPadding(dp(4), dp(4), 0, 0);
        g.addView(limHint, fill());
        g.addView(button("Показать статус и ток", BTN, TEXT, v -> send("?")), fillTop(10));
        root.addView(g, fillTop(6));

        root.addView(sectionTitle("Ответ робота"), fillTop(18));
        LinearLayout lc = card();
        log = text("—", 13, MUTED, false);
        log.setTypeface(Typeface.MONOSPACE);
        log.setMinLines(5);
        lc.addView(log, fill());
        LinearLayout cmdRow = row();
        EditText cmd = field("", "Своя команда, например A1 90", false);
        cmdRow.addView(cmd, weight(2.2f));
        cmdRow.addView(button("Отправить", BTN, TEXT, v -> {
            String t = cmd.getText().toString().trim();
            if (!t.isEmpty()) {
                send(t);
                cmd.setText("");
            }
        }), weight(1f));
        lc.addView(cmdRow, fillTop(10));
        root.addView(lc, fillTop(6));

        View sep = new View(this);
        sep.setBackgroundColor(LINE);
        screen.addView(sep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        LinearLayout bottom = row();
        bottom.setPadding(dp(13), dp(10), dp(13), dp(12));
        Button home = button("Все в 0°", BTN, TEXT, v -> {
            send("HOME");
            for (SeekBar s : angleBars) s.setProgress(0);
        });
        home.setMinHeight(dp(56));
        bottom.addView(home, weight(1f));
        Button stop = button("СТОП", RED, Color.WHITE, v -> send("STOP"));
        stop.setTextSize(20);
        stop.setMinHeight(dp(56));
        bottom.addView(stop, weight(2f));
        screen.addView(bottom, fill());

        return screen;
    }

    private TextView sectionTitle(String s) {
        TextView t = text(s, 14, MUTED, true);
        t.setPadding(dp(4), 0, 0, 0);
        return t;
    }

    private View motorCard(int i) {
        final int n = i + 1;
        final int max = MAX_DEG[i];
        LinearLayout c = card();

        LinearLayout top = row();
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.addView(text(NAMES[i], 17, TEXT, true));
        names.addView(text(SUBS[i], 13, MUTED, false));
        top.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView chip = text("0–" + max + "°", 12, ACCENT, true);
        chip.setBackground(shape(Color.argb(40, 79, 157, 255), 20, 0));
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        top.addView(chip);
        c.addView(top, fill());

        TextView big = text("0°", 40, TEXT, true);
        big.setPadding(0, dp(4), 0, 0);
        c.addView(big, fill());

        SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        tint(bar);
        bar.setPadding(dp(10), dp(12), dp(10), dp(12));
        angleBars[i] = bar;
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                big.setText(p + "°");
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                send("A" + n + " " + s.getProgress());
            }
        });
        c.addView(bar, fill());

        LinearLayout steps = row();
        int[] deltas = {-10, -1, 1, 10};
        for (int d : deltas) {
            String label = (d > 0 ? "+" : "−") + Math.abs(d) + "°";
            steps.addView(button(label, BTN, TEXT, v -> {
                int p = Math.max(0, Math.min(max, bar.getProgress() + d));
                bar.setProgress(p);
                send("A" + n + " " + p);
            }), weight(1f));
        }
        c.addView(steps, fillTop(4));

        LinearLayout speedRow = row();
        speedRow.addView(text("Скорость", 14, MUTED, false));
        SeekBar speed = new SeekBar(this);
        speed.setMax(14);
        speed.setProgress(7);
        tint(speed);
        TextView speedVal = text("8 об/мин", 14, TEXT, true);
        speedVal.setGravity(Gravity.END);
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
        speedRow.addView(speedVal, new LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT));
        c.addView(speedRow, fillTop(12));

        LinearLayout extra = row();
        CheckBox inv = check("Обратно");
        inv.setOnCheckedChangeListener((cb, on) -> send("I" + n + " " + (on ? 1 : 0)));
        extra.addView(inv, weight(1f));
        extra.addView(button("Сделать 0°", BTN, TEXT, v -> {
            send("Z" + n);
            bar.setProgress(0);
        }), weight(1f));
        c.addView(extra, fillTop(6));

        return c;
    }

    private void setConnected(boolean on, String msg) {
        dot.setBackground(shape(on ? OK : RED, 5, 0));
        connText.setText(on ? "на связи" : "нет связи");
        connectBtn.setText(on ? "Отключить" : "Подключиться");
        connectBtn.setBackground(pressable(on ? BTN : ACCENT, 12, on ? LINE : 0));
        connectBtn.setTextColor(on ? TEXT : Color.WHITE);
        connectBtn.setEnabled(true);
        hint.setText(msg);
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
            hint.setText("На этом телефоне нет Bluetooth");
            return;
        }
        if (!hasBtPermission()) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_BT);
            return;
        }
        if (!adapter.isEnabled()) {
            hint.setText("Включи Bluetooth в телефоне");
            return;
        }
        showDevices();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_BT) {
            if (hasBtPermission()) onConnectClick();
            else hint.setText("Нужно разрешение «Устройства поблизости»");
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
            hint.setText("Нет разрешения на Bluetooth");
            return;
        }
        if (list.isEmpty()) {
            hint.setText("Сначала сделай пару с Robobobo в настройках Bluetooth");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Выбери робота")
                .setItems(names.toArray(new String[0]), (dlg, which) -> connect(list.get(which)))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void connect(BluetoothDevice dev) {
        hint.setText("Подключаюсь…");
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
                    setConnected(true, "Подключено. Двигай ползунки, мотор едет, когда отпускаешь палец.");
                    send("?");
                });
                readLoop(ok.getInputStream());
            } catch (Exception e) {
                closeQuietly(s);
                ui.post(() -> setConnected(false, "Не получилось подключиться. Робот включён?"));
            }
        }).start();
    }

    private void readLoop(InputStream in) {
        byte[] buf = new byte[256];
        ByteArrayOutputStream pending = new ByteArrayOutputStream();
        try {
            while (true) {
                int len = in.read(buf);
                if (len < 0) break;
                for (int k = 0; k < len; k++) {
                    byte c = buf[k];
                    if (c == '\n') {
                        String s = new String(pending.toByteArray(), StandardCharsets.UTF_8).trim();
                        pending.reset();
                        if (!s.isEmpty()) ui.post(() -> addLog(s));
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
        setConnected(false, why);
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
        while (logLines.size() > 10) logLines.removeFirst();
        log.setText(TextUtils.join("\n", logLines));
        log.setTextColor(TEXT);
    }

    private void send(String cmd) {
        final OutputStream o = out;
        if (o == null) {
            hint.setText("Сначала нажми «Подключиться»");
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
