package com.treino.guiado;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lê o texto do treino ("Aquecimento: 5 min em Z1 + ... Principal: 4 × (...)") e gera as etapas. */
public class Parser {

    public static class Step {
        public int secs, zone;
        public String rpm = "", sec = "", rep = "";

        Step copy() {
            Step s = new Step();
            s.secs = secs; s.zone = zone; s.rpm = rpm; s.sec = sec; s.rep = rep;
            return s;
        }

        public String zoneLabel() { return zone > 0 ? "Z" + zone : "Livre"; }
    }

    public static class Result {
        public List<Step> steps = new ArrayList<>();
        public String note = "";
        public int total() { int t = 0; for (Step s : steps) t += s.secs; return t; }
    }

    static final int CI = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    static final Pattern LABEL = Pattern.compile(
            "(aquecimento|parte principal|s[ée]rie principal|principal|desaquecimento|volta [àa] calma|coment[aá]rio[^:\\n]*|obs(?:erva[çc][ãa]o)?)\\s*:", CI);
    static final Pattern REP = Pattern.compile("^(\\d+)\\s*[x×]\\s*\\((.*)\\)\\.?$", CI);
    static final Pattern DUR = Pattern.compile(
            "(\\d+(?:[.,]\\d+)?)\\s*(h(?:oras?)?|min(?:utos?)?|m(?![a-z])|['’]|seg(?:undos?)?|s(?![a-z]))", CI);
    static final Pattern ZONE = Pattern.compile("Z\\s?([1-7])", CI);
    static final Pattern RPM2 = Pattern.compile("(\\d{2,3})\\s*[–—-]\\s*(\\d{2,3})\\s*rpm", CI);
    static final Pattern RPM1 = Pattern.compile("(\\d{2,3})\\s*rpm", CI);
    static final Pattern FREE = Pattern.compile("cad[eê]ncia livre", CI);

    public static Result parse(String text) {
        Result r = new Result();
        if (text == null) return r;
        Matcher m = LABEL.matcher(text);
        List<int[]> marks = new ArrayList<>();
        List<String> names = new ArrayList<>();
        while (m.find()) { marks.add(new int[]{m.start(), m.end()}); names.add(m.group(1).toLowerCase(Locale.ROOT)); }
        if (marks.isEmpty()) { r.steps.addAll(seq(clean(text), "Treino")); return r; }
        StringBuilder note = new StringBuilder();
        for (int i = 0; i < marks.size(); i++) {
            int end = i + 1 < marks.size() ? marks.get(i + 1)[0] : text.length();
            String body = text.substring(marks.get(i)[1], end);
            String k = names.get(i);
            if (k.startsWith("coment") || k.startsWith("obs")) { note.append(body.trim()).append(' '); continue; }
            String name = (k.startsWith("desaq") || k.contains("calma")) ? "Desaquecimento"
                    : k.startsWith("aquec") ? "Aquecimento" : "Principal";
            r.steps.addAll(seq(clean(body), name));
        }
        r.note = note.toString().trim();
        return r;
    }

    static String clean(String s) {
        return s.replaceAll("[^\\p{L}\\p{N}\\s()+×,.:–—'’-]", " ");
    }

    static List<String> splitTop(String s) {
        List<String> out = new ArrayList<>();
        int d = 0;
        StringBuilder cur = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '(') d++;
            if (c == ')') d--;
            if (c == '+' && d == 0) { out.add(cur.toString()); cur.setLength(0); } else cur.append(c);
        }
        out.add(cur.toString());
        List<String> res = new ArrayList<>();
        for (String x : out) if (!x.trim().isEmpty()) res.add(x.trim());
        return res;
    }

    static List<Step> seq(String s, String sec) {
        List<Step> out = new ArrayList<>();
        s = s.replaceAll("\\s+", " ").trim();
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1).trim();
        for (String p : splitTop(s)) {
            Matcher m = REP.matcher(p);
            if (m.matches()) {
                int n = Integer.parseInt(m.group(1));
                List<Step> inner = seq(m.group(2), sec);
                for (int i = 1; i <= n; i++)
                    for (Step st : inner) { Step c = st.copy(); c.rep = i + "/" + n; out.add(c); }
            } else {
                Step st = one(p, sec);
                if (st != null) out.add(st);
            }
        }
        return out;
    }

    static Step one(String t, String sec) {
        Matcher m = DUR.matcher(t);
        if (!m.find()) return null;
        double n = Double.parseDouble(m.group(1).replace(',', '.'));
        char u = Character.toLowerCase(m.group(2).charAt(0));
        Step s = new Step();
        s.secs = (int) Math.round(u == 'h' ? n * 3600 : u == 's' ? n : n * 60);
        if (s.secs <= 0) return null;
        Matcher z = ZONE.matcher(t);
        if (z.find()) s.zone = Integer.parseInt(z.group(1));
        Matcher r2 = RPM2.matcher(t), r1 = RPM1.matcher(t);
        if (r2.find()) s.rpm = r2.group(1) + "–" + r2.group(2) + " rpm";
        else if (r1.find()) s.rpm = r1.group(1) + " rpm";
        else if (FREE.matcher(t).find()) s.rpm = "Cadência livre";
        s.sec = sec;
        return s;
    }

    public static String fmt(long secs) {
        if (secs < 0) secs = 0;
        long h = secs / 3600, m = secs % 3600 / 60, x = secs % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, x) : String.format(Locale.ROOT, "%d:%02d", m, x);
    }

    public static String dur(int s) {
        if (s < 60) return s + " s";
        if (s % 60 != 0) return (s / 60) + " min " + (s % 60) + " s";
        return (s / 60) + " min";
    }

    /** Frase falada ao entrar na etapa. */
    public static String spoken(Step s) {
        StringBuilder b = new StringBuilder(s.zone > 0 ? "Zona " + s.zone : "Livre");
        int m = s.secs / 60, x = s.secs % 60;
        b.append(", ");
        if (m > 0) b.append(m).append(m > 1 ? " minutos" : " minuto");
        if (x > 0) b.append(m > 0 ? " e " : "").append(x).append(" segundos");
        if (s.rpm.equals("Cadência livre")) b.append(", cadência livre");
        else if (!s.rpm.isEmpty()) b.append(", cadência ").append(s.rpm.replace("–", " a ").replace(" rpm", " r p m"));
        return b.toString();
    }
}
