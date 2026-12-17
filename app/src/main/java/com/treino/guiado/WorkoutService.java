package com.treino.guiado;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.os.Bundle;
import android.speech.tts.UtteranceProgressListener;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Serviço em primeiro plano: mantém o cronômetro rodando com a tela desligada,
 * toca bipes (canal de alarme, toca mesmo no silencioso), fala cada etapa e vibra.
 */
public class WorkoutService extends Service {
    public static final String A_START = "start", A_TOGGLE = "toggle", A_NEXT = "next",
            A_PREV = "prev", A_STOP = "stop", A_TICK = "tick";
    static final String CH = "treino";
    static final int NID = 1;

    public static volatile WorkoutService instance;
    public static volatile boolean lastFinished;

    final List<Parser.Step> steps = new ArrayList<>();
    long[] starts = new long[0];
    long total, acc, t0;
    boolean running, finished;
    int cur = -1, lastBeep = -1, lastNotifSec = -1;
    String title = "Treino";

    final Handler h = new Handler(Looper.getMainLooper());
    PowerManager.WakeLock wl;
    ToneGenerator tg;
    int tgStream = -1;
    AudioManager am;
    AudioFocusRequest focus;
    final Runnable unduck = () -> { if (focus != null && am != null) am.abandonAudioFocusRequest(focus); };
    TextToSpeech tts;
    boolean ttsOk;
    Vibrator vib;
    SharedPreferences prefs;

    final Runnable loop = new Runnable() {
        @Override public void run() {
            tick();
            if (running) h.postDelayed(this, 250);
        }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = getSharedPreferences("treino", MODE_PRIVATE);
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CH, "Treino em andamento", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        vib = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS && tts != null) {
                tts.setLanguage(new Locale("pt", "BR"));
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) { h.postDelayed(unduck, 300); }
                    @Override public void onError(String id) { h.postDelayed(unduck, 300); }
                });
                ttsOk = true;
            }
        });
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TreinoGuiado:timer");
        wl.setReferenceCounted(false);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null || intent.getAction() == null ? A_TICK : intent.getAction();
        goForeground();
        switch (a) {
            case A_START: {
                Parser.Result r = Parser.parse(intent.getStringExtra("text"));
                String t = intent.getStringExtra("title");
                title = t == null || t.trim().isEmpty() ? "Treino" : t.trim();
                if (r.steps.isEmpty()) { stopAll(); return START_NOT_STICKY; }
                begin(r.steps);
                break;
            }
            case A_TOGGLE: toggle(); break;
            case A_NEXT: skip(1); break;
            case A_PREV: skip(-1); break;
            case A_STOP: stopAll(); return START_NOT_STICKY;
            default:
                if (steps.isEmpty()) { stopAll(); return START_NOT_STICKY; }
                h.removeCallbacks(loop);
                if (running) h.post(loop); else tick();
        }
        return START_NOT_STICKY;
    }

    void goForeground() {
        Notification n = buildNotif();
        if (Build.VERSION.SDK_INT >= 29) startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NID, n);
    }

    void begin(List<Parser.Step> list) {
        steps.clear();
        steps.addAll(list);
        starts = new long[steps.size()];
        total = 0;
        for (int i = 0; i < steps.size(); i++) { starts[i] = total; total += steps.get(i).secs * 1000L; }
        acc = 0; t0 = SystemClock.elapsedRealtime();
        running = true; finished = false; lastFinished = false;
        cur = -1; lastBeep = -1; lastNotifSec = -1;
        wl.acquire(total + 30 * 60 * 1000L);
        h.removeCallbacksAndMessages(null);
        h.post(loop);
    }

    long elapsed() { return acc + (running ? SystemClock.elapsedRealtime() - t0 : 0); }

    int idx(long e) {
        for (int i = 0; i < steps.size(); i++) if (e >= starts[i] && e < starts[i] + steps.get(i).secs * 1000L) return i;
        return steps.size() - 1;
    }

    void tick() {
        if (steps.isEmpty() || finished) return;
        long e = elapsed();
        if (e >= total) { finish(); return; }
        int i = idx(e);
        Parser.Step s = steps.get(i);
        if (i != cur) {
            boolean first = cur < 0 && e < 1500;
            if (cur >= 0) { tone(ToneGenerator.TONE_CDMA_HIGH_L, 700); vibrate(new long[]{0, 300, 120, 300}); }
            else tone(ToneGenerator.TONE_PROP_BEEP, 200);
            cur = i; lastBeep = -1;
            final String msg = (first ? "Começando. " : "") + Parser.spoken(s);
            h.postDelayed(() -> say(msg), 750);
            scheduleAlarm();
            lastNotifSec = -1;
        }
        long left = starts[i] + s.secs * 1000L - e;
        int sec = (int) Math.ceil(left / 1000.0);
        boolean hasNext = i < steps.size() - 1;
        if (sec >= 1 && sec <= 3 && sec != lastBeep && hasNext && running) {
            lastBeep = sec; tone(ToneGenerator.TONE_PROP_BEEP, 150); vibrate(new long[]{0, 80});
        }
        if (sec == 10 && lastBeep != 10 && s.secs >= 30 && hasNext && running) {
            lastBeep = 10; say("10 segundos. A seguir: " + Parser.spoken(steps.get(i + 1)));
        }
        if (sec != lastNotifSec) { lastNotifSec = sec; notifyUpdate(); }
    }

    void finish() {
        finished = true; running = false; lastFinished = true;
        acc = total;
        h.removeCallbacks(loop);
        cancelAlarm();
        tone(ToneGenerator.TONE_CDMA_HIGH_L, 1200);
        vibrate(new long[]{0, 400, 150, 400, 150, 400});
        h.postDelayed(() -> say("Treino concluído. Bom trabalho!"), 1300);
        notifyUpdate();
        h.postDelayed(this::stopAll, 12000);
    }

    void toggle() {
        if (finished || steps.isEmpty()) return;
        if (running) {
            acc = elapsed(); running = false;
            h.removeCallbacks(loop); cancelAlarm();
            say("Pausado");
        } else {
            t0 = SystemClock.elapsedRealtime(); running = true;
            wl.acquire(total - acc + 30 * 60 * 1000L);
            say("Continuando");
            scheduleAlarm();
            h.removeCallbacks(loop); h.post(loop);
        }
        notifyUpdate();
    }

    void skip(int d) {
        if (steps.isEmpty() || finished) return;
        long e = elapsed();
        int i = idx(e), j;
        if (d > 0) j = i + 1;
        else j = (e - starts[i] > 5000 || i == 0) ? i : i - 1;
        if (j >= steps.size()) return;
        acc = starts[j]; t0 = SystemClock.elapsedRealtime();
        cur = -1; lastBeep = -1;
        tick();
        notifyUpdate();
    }

    void stopAll() {
        running = false;
        h.removeCallbacksAndMessages(null);
        cancelAlarm();
        if (wl != null && wl.isHeld()) wl.release();
        steps.clear();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        cancelAlarm();
        if (wl != null && wl.isHeld()) wl.release();
        if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
        if (tg != null) { tg.release(); tg = null; }
        unduck.run();
        instance = null;
        super.onDestroy();
    }

    /* ---------- avisos ---------- */

    /** Fone com fio, USB ou Bluetooth conectado? */
    boolean headphones() {
        if (am == null) return false;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    || t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    || t == AudioDeviceInfo.TYPE_USB_HEADSET) return true;
            if (Build.VERSION.SDK_INT >= 31 && (t == AudioDeviceInfo.TYPE_BLE_HEADSET || t == AudioDeviceInfo.TYPE_BLE_SPEAKER)) return true;
        }
        return false;
    }

    /* Com fone: canal de mídia (só no fone, como o GPS do Maps). Sem fone: canal de alarme (toca no silencioso). */
    AudioAttributes attrs(boolean speech) {
        boolean hp = headphones();
        return new AudioAttributes.Builder()
                .setUsage(hp ? AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE : AudioAttributes.USAGE_ALARM)
                .setContentType(speech ? AudioAttributes.CONTENT_TYPE_SPEECH : AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
    }

    /** Abaixa a música enquanto o aviso toca. */
    void duck(AudioAttributes a, long ms) {
        if (am == null) return;
        try {
            h.removeCallbacks(unduck);
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(a).setOnAudioFocusChangeListener(f -> { }).build();
            am.requestAudioFocus(focus);
            if (ms > 0) h.postDelayed(unduck, ms);
        } catch (Exception ignored) { }
    }

    void tone(int type, int ms) {
        if (!prefs.getBoolean("beep", true)) return;
        int stream = headphones() ? AudioManager.STREAM_MUSIC : AudioManager.STREAM_ALARM;
        try {
            if (tg == null || tgStream != stream) {
                if (tg != null) tg.release();
                tg = new ToneGenerator(stream, ToneGenerator.MAX_VOLUME);
                tgStream = stream;
            }
            duck(attrs(false), ms + 400);
            tg.startTone(type, ms);
        } catch (Exception ignored) { }
    }

    void say(String t) {
        if (!prefs.getBoolean("voice", true) || !ttsOk || tts == null) return;
        AudioAttributes a = attrs(true);
        tts.setAudioAttributes(a);
        duck(a, 15000);
        Bundle p = new Bundle();
        p.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f);
        tts.speak(t, TextToSpeech.QUEUE_FLUSH, p, "step");
    }

    void vibrate(long[] p) {
        if (!prefs.getBoolean("vib", true) || vib == null) return;
        try { vib.vibrate(VibrationEffect.createWaveform(p, -1)); } catch (Exception ignored) { }
    }

    /* Alarme de reserva: acorda o app 4 s antes da troca, caso o sistema congele o cronômetro. */
    PendingIntent tickIntent() {
        Intent i = new Intent(this, WorkoutService.class).setAction(A_TICK);
        return PendingIntent.getForegroundService(this, 9, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    void scheduleAlarm() {
        if (!running || cur < 0 || cur >= steps.size()) return;
        long boundary = starts[cur] + steps.get(cur).secs * 1000L - 4000;
        long delay = boundary - elapsed();
        if (delay < 1000) return;
        AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        long at = SystemClock.elapsedRealtime() + delay;
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms())
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, tickIntent());
            else
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, tickIntent());
        } catch (Exception ignored) { }
    }

    void cancelAlarm() {
        try { ((AlarmManager) getSystemService(Context.ALARM_SERVICE)).cancel(tickIntent()); } catch (Exception ignored) { }
    }

    /* ---------- notificação ---------- */

    PendingIntent svc(String action, int code) {
        return PendingIntent.getService(this, code, new Intent(this, WorkoutService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
    }

    Notification buildNotif() {
        Snap s = snap();
        Notification.Builder b = new Notification.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_stat)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(PendingIntent.getActivity(this, 0,
                        new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE));
        if (s == null) return b.setContentTitle(title).setContentText("Preparando…").build();
        if (s.finished) return b.setContentTitle("Treino concluído").setContentText(title).build();
        b.setContentTitle(s.zone + " · " + Parser.fmt(s.left) + (s.running ? "" : " (pausado)") + (s.rpm.isEmpty() ? "" : " · " + s.rpm))
                .setContentText(s.section + " · etapa " + s.index + "/" + s.count + " · a seguir: " + s.next)
                .setProgress((int) (s.total), (int) (s.elapsed), false)
                .setColor(MainActivity.zoneColor(s.zoneNum));
        Icon ic = Icon.createWithResource(this, R.drawable.ic_stat);
        b.addAction(new Notification.Action.Builder(ic, s.running ? "Pausar" : "Continuar", svc(A_TOGGLE, 1)).build());
        b.addAction(new Notification.Action.Builder(ic, "Próxima", svc(A_NEXT, 2)).build());
        b.addAction(new Notification.Action.Builder(ic, "Parar", svc(A_STOP, 3)).build());
        return b.build();
    }

    void notifyUpdate() {
        try { getSystemService(NotificationManager.class).notify(NID, buildNotif()); } catch (Exception ignored) { }
    }

    /* ---------- estado para a tela ---------- */

    public static class Snap {
        public String zone = "", rpm = "", section = "", next = "";
        public int zoneNum, index, count;
        public long left, elapsed, total, stepSecs;
        public boolean running, finished;
    }

    public Snap snap() {
        if (steps.isEmpty()) return null;
        Snap s = new Snap();
        s.finished = finished; s.running = running;
        s.total = total / 1000; s.count = steps.size();
        long e = Math.min(elapsed(), total);
        s.elapsed = e / 1000;
        if (finished) return s;
        int i = idx(e);
        Parser.Step st = steps.get(i);
        s.index = i + 1; s.zoneNum = st.zone; s.zone = st.zoneLabel(); s.rpm = st.rpm;
        s.stepSecs = st.secs;
        s.section = st.sec + (st.rep.isEmpty() ? "" : " · rep. " + st.rep);
        s.left = (long) Math.ceil((starts[i] + st.secs * 1000L - e) / 1000.0);
        if (i + 1 < steps.size()) {
            Parser.Step n = steps.get(i + 1);
            s.next = n.zoneLabel() + " · " + Parser.dur(n.secs) + (n.rpm.isEmpty() ? "" : " · " + n.rpm);
        } else s.next = "fim do treino";
        return s;
    }
}
