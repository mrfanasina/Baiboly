package com.fa.baiboly.ui.common;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * Petits calculs d'insets partagés par les écrans de lecture : la barre du
 * haut occupe la status bar + une toolbar, et le contenu (texte) passe
 * dessous pendant le défilement.
 */
public final class EdgeBars {

    private EdgeBars() {
    }

    /**
     * Rend les barres système transparentes et accorde la couleur de leurs
     * icônes au thème clair ou sombre.
     *
     * <p>À appeler dans {@code onCreate()} après {@code setContentView()}. Les
     * écrans qui ont besoin d'insets supplémentaires installent ensuite leur
     * propre écouteur avec
     * {@link androidx.core.view.ViewCompat#setOnApplyWindowInsetsListener}.</p>
     */
    public static void makeSystemBarsTransparent(Activity activity) {
        WindowCompat.setDecorFitsSystemWindows(activity.getWindow(), false);
        // Nécessaire pour que les couleurs de barres ci-dessous soient prises
        // en compte à partir d'Android 5.
        activity.getWindow().addFlags(
                android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        activity.getWindow().setStatusBarColor(Color.TRANSPARENT);
        activity.getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            activity.getWindow().setStatusBarContrastEnforced(false);
            activity.getWindow().setNavigationBarContrastEnforced(false);
        }

        boolean light = (activity.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                != android.content.res.Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(
                        activity.getWindow(), activity.getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(light);
        controller.setAppearanceLightNavigationBars(light);
    }

    /** Hauteur réelle de la barre d'action du thème, en pixels. */
    public static int actionBarSizePx(Context context) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(
                android.R.attr.actionBarSize, value, true);
        return TypedValue.complexToDimensionPixelSize(
                value.data, context.getResources().getDisplayMetrics());
    }

    /**
     * Décale la barre sous la status bar et renvoie la hauteur totale qu'elle
     * occupe (status bar incluse) : c'est la marge à laisser au contenu.
     */
    public static int applyAppBarInset(View appBar, int statusTopPx) {
        appBar.setPadding(0, statusTopPx, 0, 0);
        return statusTopPx + actionBarSizePx(appBar.getContext());
    }

    /**
     * Marge le conteneur défilant : le texte démarre sous les barres mais
     * remonte dessous quand on défile (clip désactivé).
     */
    public static void scrollUnderBars(ViewGroup scroll, int topPx, int bottomPx) {
        scroll.setPadding(
                scroll.getPaddingLeft(), topPx,
                scroll.getPaddingRight(), bottomPx);
        scroll.setClipToPadding(false);
    }
}
