package com.fa.baiboly.data.cache;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cache local (SharedPreferences) du HTML "mofonaina" du jour : évite de
 * refaire un appel réseau tant que la date enregistrée est celle du jour.
 *
 * Sert aussi au transfert entre téléphones : la date est normalisée en
 * nombre de jours (UTC) pour comparer le contenu de deux appareils et ne
 * JAMAIS remplacer un mofonaina récent par un ancien.
 */
public class MofonainaCache {

    private static final String PREF = "mofonaina_cache";
    private static final String KEY_HTML = "html";
    private static final String KEY_DATE = "date";
    /** Date normalisée (jours depuis l'époque) : comparable entre appareils. */
    private static final String KEY_DAY = "day";

    /** « Alahady faha 10 desambra 2026 » → jour, mois, année. */
    private static final Pattern DATE_PARTS =
            Pattern.compile("(\\d{1,2})\\s+([\\p{L}]+)\\s+(\\d{4})");

    private SharedPreferences prefs;

    public MofonainaCache(Context context) {
        prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public void save(String html, String date) {
        long day = dayOf(date);
        SharedPreferences.Editor editor = prefs.edit()
                .putString(KEY_HTML, html)
                .putString(KEY_DATE, date);
        if (day > 0) editor.putLong(KEY_DAY, day);
        editor.apply();
    }

    /**
     * Enregistre le contenu reçu d'un autre téléphone UNIQUEMENT s'il est
     * plus récent que celui d'ici : on ne régresse jamais vers une ancienne
     * version du jour. Renvoie true si le cache a été remplacé.
     */
    public boolean saveIfNewer(String html, String date) {
        if (html == null || html.trim().isEmpty()) return false;
        long incoming = dayOf(date);
        if (getHtml() != null && incoming > 0) {
            long saved = getSavedDay();
            if (saved > 0 && incoming <= saved) return false;
        }
        save(html, date);
        return true;
    }

    /** Jour du contenu en cache (0 si la date n'est pas reconnue). */
    public long getSavedDay() {
        long day = prefs.getLong(KEY_DAY, 0);
        return day > 0 ? day : dayOf(prefs.getString(KEY_DATE, null));
    }

    public String getHtml() {
        return prefs.getString(KEY_HTML, null);
    }

    public String getDate() {
        return prefs.getString(KEY_DATE, null);
    }

    /**
     * Convertit une date malgache (« Alahady faha 10 desambra 2026 ») en
     * nombre de jours depuis l'époque, en UTC. 0 si elle n'est pas reconnue.
     */
    public static long dayOf(String rawDate) {
        if (rawDate == null) return 0;
        Matcher matcher = DATE_PARTS.matcher(rawDate);
        if (!matcher.find()) return 0;
        try {
            int day = Integer.parseInt(matcher.group(1));
            int month = monthOf(matcher.group(2));
            int year = Integer.parseInt(matcher.group(3));
            if (month == 0 || day < 1 || day > 31) return 0;

            Calendar calendar = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
            calendar.clear();
            calendar.set(year, month - 1, day);
            return calendar.getTimeInMillis() / 86400000L;
        } catch (Exception e) {
            return 0;
        }
    }

    private static int monthOf(String month) {
        if (month == null) return 0;
        switch (month.toLowerCase(Locale.US)) {
            case "janoary": return 1;
            case "febroary": return 2;
            case "martsa": return 3;
            case "aprily": return 4;
            case "mey": return 5;
            case "jona": return 6;
            case "jolay": return 7;
            case "aogositra": return 8;
            case "septambra": return 9;
            case "oktobra": return 10;
            case "novambra": return 11;
            case "desambra": return 12;
            default: return 0;
        }
    }
}