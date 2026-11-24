package com.fa.baiboly.data;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.TypedArray;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;

import com.fa.baiboly.R;

import java.util.Locale;

/**
 * Gestion centrale des deux couleurs de base choisies par l'utilisateur
 * (Paramètres > Loko).
 *
 * Chaque couleur est appliquée au niveau du THÈME de chaque Activity avant
 * l'inflation des vues (via des overlays de style) : elle est donc utilisée
 * partout — boutons, icônes, headers, sliders, barre de navigation...
 * Les livres (Testamenta Taloha = couleur 1, Vaovao = couleur 2) et les
 * perikopa lisent ces couleurs via {@link #getPrimary}/{@link #getSecondary}.
 *
 * La couleur d'erreur (colorError) n'est jamais touchée : elle reste celle
 * du thème Material.
 */
public final class ColorManager {

    private ColorManager() {}

    public static final String PREFS_NAME = "app_settings";
    public static final String KEY_PRIMARY = "color_primary";
    public static final String KEY_SECONDARY = "color_secondary";

    /** Index "- rien de choisi" : on garde les couleurs du thème. */
    public static final int UNSET = -1;

    /** Rose historique de l'app : couleur n°1 tant que rien n'est choisi. */
    private static final int DEFAULT_PRIMARY_RES = R.color.swatch_pink;
    /** Bleu historique de l'app : couleur n°2 tant que rien n'est choisi. */
    private static final int DEFAULT_SECONDARY_RES = R.color.swatch_blue;

    /** Palette (couleurs résolues), mise en cache une seule fois. */
    private static int[] swatchesCache;

    /**
     * Palette proposée dans les réglages (tons 500-700, lisibles en blanc).
     * Les couleurs et leur ordre vivent dans {@code colors.xml}
     * ({@code color_swatches}) : ils correspondent aux styles ColorPrimaryN /
     * ColorSecondaryN de color_overlays.xml.
     */
    public static int[] swatches(Context context) {
        if (swatchesCache != null) {
            return swatchesCache;
        }
        TypedArray array = context.getResources().obtainTypedArray(R.array.color_swatches);
        int[] colors = new int[array.length()];
        for (int i = 0; i < colors.length; i++) {
            colors[i] = array.getColor(i, 0);
        }
        array.recycle();
        swatchesCache = colors;
        return colors;
    }

    /** Couleur de la palette à cet index, ou la valeur par défaut. */
    private static int colorAt(Context context, int index, int fallbackRes) {
        int[] swatches = swatches(context);
        return index >= 0 && index < swatches.length
                ? swatches[index]
                : ContextCompat.getColor(context, fallbackRes);
    }

    /** Overlays primaires correspondants (voir color_overlays.xml). */
    private static final int[] PRIMARY_OVERLAYS = {
            R.style.ColorPrimary0, R.style.ColorPrimary1, R.style.ColorPrimary2,
            R.style.ColorPrimary3, R.style.ColorPrimary4, R.style.ColorPrimary5,
            R.style.ColorPrimary6, R.style.ColorPrimary7, R.style.ColorPrimary8,
            R.style.ColorPrimary9, R.style.ColorPrimary10, R.style.ColorPrimary11,
            R.style.ColorPrimary12, R.style.ColorPrimary13, R.style.ColorPrimary14,
            R.style.ColorPrimary15
    };

    /** Overlays secondaires correspondants. */
    private static final int[] SECONDARY_OVERLAYS = {
            R.style.ColorSecondary0, R.style.ColorSecondary1, R.style.ColorSecondary2,
            R.style.ColorSecondary3, R.style.ColorSecondary4, R.style.ColorSecondary5,
            R.style.ColorSecondary6, R.style.ColorSecondary7, R.style.ColorSecondary8,
            R.style.ColorSecondary9, R.style.ColorSecondary10, R.style.ColorSecondary11,
            R.style.ColorSecondary12, R.style.ColorSecondary13, R.style.ColorSecondary14,
            R.style.ColorSecondary15
    };


    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Couleur de base n°1 (accent principal, Testamenta Taloha, perikopa). */
    public static int getPrimary(Context context) {
        return colorAt(context, prefs(context).getInt(KEY_PRIMARY, UNSET),
                DEFAULT_PRIMARY_RES);
    }

    /** Couleur de base n°2 (accent secondaire, Testamenta Vaovao). */
    public static int getSecondary(Context context) {
        return colorAt(context, prefs(context).getInt(KEY_SECONDARY, UNSET),
                DEFAULT_SECONDARY_RES);
    }

    /**
     * Couleur liturgique d'une saison, telle que stockée dans
     * liturgical_seasons.season (epifania, karemy, paska, pentekosta,
     * advento, krismasy). Retombe sur la couleur principale du thème
     * quand la saison est inconnue.
     */
    public static int getLiturgicalColor(Context context, String season) {
        if (season == null || season.trim().isEmpty()) return getPrimary(context);

        switch (season.trim().toLowerCase(Locale.ROOT)) {
            case "advento":
            case "advent":
                return ContextCompat.getColor(context, R.color.liturgical_advent);
            case "krismasy":
            case "noely":
            case "christmas":
                return ContextCompat.getColor(context, R.color.liturgical_krismasy);
            case "karemy":
            case "careme":
                return ContextCompat.getColor(context, R.color.liturgical_karemy);
            case "paska":
            case "paques":
                return ContextCompat.getColor(context, R.color.liturgical_paska);
            case "pentekosta":
            case "pentecote":
                return ContextCompat.getColor(context, R.color.liturgical_pentekosta);
            case "epifania":
            case "epiphanie":
                return ContextCompat.getColor(context, R.color.liturgical_epifania);
            default:
                return getPrimary(context);
        }
    }

    /**
     * Applique les couleurs choisies au thème de l'activité.
     * À appeler AVANT super.onCreate() (donc avant l'inflation des vues)
     * pour que tous les composants les prennent en compte.
     */
    public static void applyTheme(Activity activity) {
        SharedPreferences prefs = prefs(activity);

        int primary = prefs.getInt(KEY_PRIMARY, UNSET);
        int secondary = prefs.getInt(KEY_SECONDARY, UNSET);

        if (primary >= 0 && primary < PRIMARY_OVERLAYS.length) {
            activity.getTheme().applyStyle(PRIMARY_OVERLAYS[primary], true);
        }
        if (secondary >= 0 && secondary < SECONDARY_OVERLAYS.length) {
            activity.getTheme().applyStyle(SECONDARY_OVERLAYS[secondary], true);
        }
    }

    /**
     * Hook unique appelé en tout début de onCreate() dans les activités :
     * mode nuit + couleurs personnalisées.
     */
    public static void applyGlobalTheme(Activity activity) {
        int mode = prefs(activity).getInt("theme_mode",
                AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        AppCompatDelegate.setDefaultNightMode(mode);
        applyTheme(activity);
    }
}
