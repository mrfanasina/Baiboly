package com.fa.baiboly.ui.common;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;

/**
 * Mode Noël : la neige tombe sur l'application pendant le mois de décembre,
 * et l'utilisateur peut la couper à tout moment depuis les paramètres.
 *
 * <p>Le réglage est actif par défaut. Hors décembre, rien n'est ajouté à
 * l'écran : aucun coût, aucune vue, aucune animation.</p>
 *
 * <p>La neige est posée au-dessus de l'écran (mais ne capte pas les touchers)
 * et s'arrête d'elle-même quand la fenêtre n'est plus visible. Les écrans de
 * lecture restent volontairement sans flocons pour ne pas gêner le texte.</p>
 */
public final class ChristmasMode {

    /** Même fichier de préférences que le reste des réglages. */
    public static final String PREFS_NAME = AppBackgrounds.PREFS_NAME;
    public static final String KEY_ENABLED = "christmas_mode_enabled";

    /** Tag du calque de neige : évite d'en empiler plusieurs. */
    private static final String TAG_OVERLAY = "christmas_snow_overlay";

    /** Écrans de lecture : le texte doit rester parfaitement net. */
    private static final Set<String> SKIP_ACTIVITIES = new HashSet<>(Arrays.asList(
            "com.fa.baiboly.SplashActivity",
            "com.fa.baiboly.ui.verses.VersesActivity",
            "com.fa.baiboly.ui.fihirana.SongDetailActivity",
            "com.fa.baiboly.ui.fihirana.SolfaActivity",
            "com.fa.baiboly.ui.fanekena.FanekenaActivity",
            "com.fa.baiboly.ui.mofonaina.MofonainaActivity"
    ));

    private ChristmasMode() {
    }

    /** Le mode est-il autorisé ? (vrai par défaut, désactivable) */
    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    /** Seule la période de décembre déclenche la neige. */
    public static boolean isSeason() {
        return Calendar.getInstance().get(Calendar.MONTH) == Calendar.DECEMBER;
    }

    /** Neige visible = mode activé et mois de décembre. */
    public static boolean shouldShow(Context context) {
        return isEnabled(context) && isSeason();
    }

    /** Ajoute les flocons à l'écran, sans doublon. */
    public static void attach(@Nullable Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        if (!shouldShow(activity)
                || SKIP_ACTIVITIES.contains(activity.getClass().getName())) {
            return;
        }
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null || hasOverlay(content)) {
            return;
        }

        SnowfallView snow = new SnowfallView(activity);
        snow.setTag(TAG_OVERLAY);
        content.addView(snow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Retire les flocons (réglage coupé pendant que l'écran est ouvert). */
    public static void detach(@Nullable Activity activity) {
        if (activity == null) return;
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) return;

        for (int i = content.getChildCount() - 1; i >= 0; i--) {
            View child = content.getChildAt(i);
            if (TAG_OVERLAY.equals(child.getTag())) {
                content.removeViewAt(i);
            }
        }
    }

    /** Applique l'état courant sans recréer l'écran. */
    public static void refresh(@Nullable Activity activity) {
        if (activity == null) return;
        if (shouldShow(activity)) {
            attach(activity);
        } else {
            detach(activity);
        }
    }

    private static boolean hasOverlay(ViewGroup content) {
        for (int i = content.getChildCount() - 1; i >= 0; i--) {
            if (TAG_OVERLAY.equals(content.getChildAt(i).getTag())) {
                return true;
            }
        }
        return false;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }
}
