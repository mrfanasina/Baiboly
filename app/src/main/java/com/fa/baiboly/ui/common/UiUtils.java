package com.fa.baiboly.ui.common;

import android.content.Context;
import android.graphics.Color;
import android.util.TypedValue;

import androidx.annotation.ColorInt;

/**
 * Petits calculs d'interface partagés par les écrans : conversion dp → px et
 * mélange d'une couleur avec la surface du thème. Ils étaient recopiés dans
 * une dizaine de classes ; ils vivent maintenant ici.
 */
public final class UiUtils {

    private UiUtils() {
    }

    private static float density(Context context) {
        return context.getResources().getDisplayMetrics().density;
    }

    /** dp → px, arrondi par troncature. */
    public static int dp(Context context, int value) {
        return (int) (value * density(context));
    }

    /** dp → px, arrondi au plus proche. */
    public static int dpRound(Context context, int value) {
        return Math.round(value * density(context));
    }

    /** dp → px, sans arrondi (pour les rayons et les marges flottantes). */
    public static float dp(Context context, float value) {
        return value * density(context);
    }

    /**
     * Mélange {@code color} avec la surface du thème ({@code colorSurface}) :
     * {@code ratio} = 0 donne la surface, 1 la couleur pleine.
     */
    @ColorInt
    public static int blend(Context context, @ColorInt int color, float ratio) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(
                com.google.android.material.R.attr.colorSurface, value, true);
        int surface = value.data;

        int sr = (surface >> 16) & 0xFF;
        int sg = (surface >> 8) & 0xFF;
        int sb = surface & 0xFF;
        int cr = (color >> 16) & 0xFF;
        int cg = (color >> 8) & 0xFF;
        int cb = color & 0xFF;

        return Color.rgb(
                (int) (sr + (cr - sr) * ratio),
                (int) (sg + (cg - sg) * ratio),
                (int) (sb + (cb - sb) * ratio));
    }

    /** Vrai si la couleur est claire (il faut alors un texte foncé dessus). */
    public static boolean isLight(@ColorInt int color) {
        double luminance = 0.299 * ((color >> 16) & 0xFF)
                + 0.587 * ((color >> 8) & 0xFF)
                + 0.114 * (color & 0xFF);
        return luminance > 160;
    }
}
