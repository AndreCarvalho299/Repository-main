package com.treino.guiado;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {
    static final int BG = 0xFF111214, CARD = 0xFF1B1C20, INK = 0xFFF3F3F4, MUTE = 0xFF9A9CA3, ACC = 0xFFFC5A2A;
    static final String EXAMPLE = "Aquecimento: 5 min em Z1 + 10 min em Z2.\n\n"
            + "Principal: 4 × (1 min em Z2 a 100–110 rpm + 1 min em Z1, cadência livre) + 6 × (2 min em Z4 + 3 min em Z1) + 2 min em Z2.\n\n"
            + "Desaquecimento: 10 min em Z1.\n\n"
            + "Comentário técnico: A progressão desta semana vem de uma repetição a mais. Use a potência da semana anterior como referência e busque a mesma execução no primeiro e no último intervalo.";

    public static int zoneColor(int z) {
        switch (z) {
            case 1: return 0xFF8A8F99;
            case 2: return 0xFF3D8EF0;
            case 3: return 0xFF2FBF71;
            case 4: return 0xFFF5A623;
            case 5: return 0xFFEF4444;
            case 6: return 0xFFC43DD6;
            case 7: return 0xFF7C3AED;
            default: return 0xFF2B2D33;
        }
    }

    SharedPreferences prefs;
    EditText title, text;
    TextView preview, pSec, pZone, pRpm, pTime, pNext, pTot, battery;
    LinearLayout player, editor, card;
    ProgressBar bar;
    Button bToggle;
    final Handler h = new Handler(Looper.getMainLooper());
    final Runnable ui = new Runnable() {
        @Override public void run() { refresh(); h.postDelayed(this, 300); }
    };

    int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    TextView tv(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(r));
        return g;
    }

    Button btn(String s, int bg, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s); b.setAllCaps(false); b.setTextColor(Color.WHITE); b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(round(bg, 14));
        b.setMinHeight(dp(54));
        b.setOnClickListener(l);
        return b;
    }

    EditText field(String hint, boolean multi) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setHintTextColor(MUTE); e.setTextColor(INK); e.setTextSize(16);
        e.setBackground(round(CARD, 12));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        if (multi) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setMinLines(7); e.setGravity(Gravity.TOP | Gravity.START);
        }
        return e;
    }

    LinearLayout.LayoutParams lp(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(top);
        return p;
    }

    LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    void addW(LinearLayout r, View v, float w) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        p.setMargins(dp(4), 0, dp(4), 0);
        r.addView(v, p);
    }

    Intent svc(String a) { return new Intent(this, WorkoutService.class).setAction(a); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("treino", MODE_PRIVATE);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(20), dp(18), dp(40));
        sv.addView(root);

        root.addView(tv("Treino Guiado", 30, INK, true));

        /* ---- player ---- */
        player = new LinearLayout(this);
        player.setOrientation(LinearLayout.VERTICAL);
        root.addView(player, lp(14));
        pTot = tv("", 14, MUTE, false);
        player.addView(pTot);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACC));
        player.addView(bar, lp(6));
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(16), dp(26), dp(16), dp(26));
        card.setBackground(round(CARD, 24));
        player.addView(card, lp(10));
        pSec = tv("", 16, Color.WHITE, false); pSec.setGravity(Gravity.CENTER);
        pZone = tv("", 64, Color.WHITE, true);
        pRpm = tv("", 18, Color.WHITE, true);
        pTime = tv("0:00", 88, Color.WHITE, true);
        pTime.setFontFeatureSettings("tnum");
        card.addView(pSec); card.addView(pZone); card.addView(pRpm); card.addView(pTime);
        pNext = tv("", 16, INK, false);
        pNext.setBackground(round(CARD, 14));
        pNext.setPadding(dp(14), dp(12), dp(14), dp(12));
        player.addView(pNext, lp(10));
        LinearLayout ctl = row();
        addW(ctl, btn("◀", CARD, v -> startService(svc(WorkoutService.A_PREV))), 1);
        bToggle = btn("Pausar", ACC, v -> startService(svc(WorkoutService.A_TOGGLE)));
        addW(ctl, bToggle, 1.6f);
        addW(ctl, btn("▶", CARD, v -> startService(svc(WorkoutService.A_NEXT))), 1);
        addW(ctl, btn("Parar", CARD, v -> startService(svc(WorkoutService.A_STOP))), 1.2f);
        player.addView(ctl, lp(12));
        player.addView(tv("Pode desligar a tela: os avisos continuam. Controles também na notificação.", 13, MUTE, false), lp(10));

        /* ---- editor ---- */
        editor = new LinearLayout(this);
        editor.setOrientation(LinearLayout.VERTICAL);
        root.addView(editor, lp(6));
        editor.addView(tv("Cole o treino do dia e aperte Iniciar. O app avisa cada etapa com bipe, voz e vibração, mesmo com a tela desligada.", 15, MUTE, false));
        editor.addView(tv("Nome do treino", 14, MUTE, false), lp(16));
        title = field("Ex.: Técnica e repetição em Z4", false);
        editor.addView(title, lp(6));
        editor.addView(tv("Treino", 14, MUTE, false), lp(14));
        text = field("Aquecimento: 10 min em Z2. Principal: 5 × (3 min em Z4 + 2 min em Z1). Desaquecimento: 10 min em Z1.", true);
        editor.addView(text, lp(6));
        LinearLayout r1 = row();
        addW(r1, btn("Limpar", CARD, v -> { text.setText(""); title.setText(""); text.requestFocus(); }), 1);
        addW(r1, btn("Exemplo", CARD, v -> { title.setText("Técnica e repetição em Z4"); text.setText(EXAMPLE); }), 1);
        editor.addView(r1, lp(10));

        LinearLayout opts = row();
        opts.setPadding(0, dp(10), 0, 0);
        for (String[] o : new String[][]{{"voice", "Voz"}, {"beep", "Bipes"}, {"vib", "Vibrar"}}) {
            CheckBox c = new CheckBox(this);
            c.setText(o[1]); c.setTextColor(INK); c.setTextSize(15);
            c.setButtonTintList(android.content.res.ColorStateList.valueOf(ACC));
            c.setChecked(prefs.getBoolean(o[0], true));
            final String key = o[0];
            c.setOnCheckedChangeListener((x, on) -> prefs.edit().putBoolean(key, on).apply());
            addW(opts, c, 1);
        }
        editor.addView(opts);

        Button start = btn("Iniciar treino", ACC, v -> startWorkout());
        start.setTextSize(18);
        editor.addView(start, lp(14));

        battery = tv("⚠ Toque aqui para permitir que o app funcione com a tela desligada (sem restrição de bateria).", 14, 0xFFF5A623, false);
        battery.setBackground(round(CARD, 12));
        battery.setPadding(dp(14), dp(12), dp(14), dp(12));
        battery.setOnClickListener(v -> askBattery());
        editor.addView(battery, lp(12));

        preview = tv("", 15, INK, false);
        preview.setLineSpacing(0, 1.25f);
        editor.addView(preview, lp(16));

        setContentView(sv);

        title.setText(prefs.getString("title", "Técnica e repetição em Z4"));
        text.setText(prefs.getString("text", EXAMPLE));
        TextWatcher w = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            public void onTextChanged(CharSequence s, int a, int c, int d) { }
            public void afterTextChanged(Editable e) { renderPreview(); }
        };
        title.addTextChangedListener(w);
        text.addTextChangedListener(w);
        renderPreview();

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    void renderPreview() {
        prefs.edit().putString("title", title.getText().toString()).putString("text", text.getText().toString()).apply();
        Parser.Result r = Parser.parse(text.getText().toString());
        if (r.steps.isEmpty()) {
            preview.setText("Nenhuma etapa reconhecida ainda. Use o formato: “5 min em Z1 + 4 × (2 min em Z4 + 3 min em Z1)”.");
            return;
        }
        StringBuilder s = new StringBuilder();
        s.append("Total ").append(Parser.fmt(r.total())).append(" · ").append(r.steps.size()).append(" etapas\n\n");
        long t = 0;
        for (Parser.Step st : r.steps) {
            s.append(Parser.fmt(t)).append("   ").append(st.zoneLabel()).append(" · ").append(Parser.dur(st.secs));
            if (!st.rpm.isEmpty()) s.append(" · ").append(st.rpm);
            s.append("   (").append(st.sec);
            if (!st.rep.isEmpty()) s.append(" ").append(st.rep);
            s.append(")\n");
            t += st.secs;
        }
        if (!r.note.isEmpty()) s.append("\n").append(r.note);
        preview.setText(s.toString());
    }

    void startWorkout() {
        if (Parser.parse(text.getText().toString()).steps.isEmpty()) { renderPreview(); return; }
        startForegroundService(svc(WorkoutService.A_START)
                .putExtra("text", text.getText().toString())
                .putExtra("title", title.getText().toString()));
    }

    void askBattery() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) { }
        }
    }

    void refresh() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        battery.setVisibility(pm.isIgnoringBatteryOptimizations(getPackageName()) ? View.GONE : View.VISIBLE);
        WorkoutService ws = WorkoutService.instance;
        WorkoutService.Snap s = ws == null ? null : ws.snap();
        if (s == null) {
            player.setVisibility(View.GONE);
            editor.setVisibility(View.VISIBLE);
            return;
        }
        player.setVisibility(View.VISIBLE);
        editor.setVisibility(View.GONE);
        pTot.setText(ws.title + "   " + Parser.fmt(s.elapsed) + " / " + Parser.fmt(s.total));
        bar.setProgress(s.total > 0 ? (int) (s.elapsed * 1000 / s.total) : 0);
        if (s.finished) {
            card.setBackground(round(ACC, 24));
            pSec.setText("Treino concluído"); pZone.setText("Fim!"); pRpm.setText(""); pTime.setText(Parser.fmt(s.total));
            pNext.setText("Bom trabalho.");
            bToggle.setText("—");
            return;
        }
        int c = zoneColor(s.zoneNum);
        card.setBackground(round(c, 24));
        int ink = (s.zoneNum == 1 || s.zoneNum == 4) ? 0xFF111111 : Color.WHITE;
        pSec.setTextColor(ink); pZone.setTextColor(ink); pRpm.setTextColor(ink); pTime.setTextColor(ink);
        pSec.setText(s.section + " · etapa " + s.index + "/" + s.count);
        pZone.setText(s.zone);
        pRpm.setText(s.rpm);
        pTime.setText(Parser.fmt(s.left));
        pNext.setText("A seguir: " + s.next);
        bToggle.setText(s.running ? "Pausar" : "Continuar");
    }

    @Override protected void onResume() { super.onResume(); h.post(ui); }

    @Override protected void onPause() { super.onPause(); h.removeCallbacks(ui); }
}
