package com.fa.baiboly.ui.common;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.view.View;

import androidx.annotation.Nullable;

import com.fa.baiboly.R;

/**
 * Détection des écrans « pilotés au focus » : Google TV / Android TV
 * (télécommande), tablettes (clavier, souris, stylet, télécommande) et
 * appareils sans écran tactile.
 *
 * <p>Sur un téléphone classique toutes ces méthodes renvoient false : les
 * adaptations (anneau de focus, cartes agrandies, colonne centrée) ne
 * s'appliquent donc jamais et le rendu existant ne bouge pas.</p>
 */
public final class RemoteUi {

    /** Écran large à partir duquel on considère la mise en page « tablette ». */
    public static final int LARGE_SCREEN_DP = 600;

    private RemoteUi() {
    }

    /** Vrai sur Google TV / Android TV (uiMode = television). */
    public static boolean isTelevision(Context context) {
        int type = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_TYPE_MASK;
        return type == Configuration.UI_MODE_TYPE_TELEVISION;
    }

    /** Vrai sur tablette (plus petite largeur >= 600dp). */
    public static boolean isLargeScreen(Context context) {
        return context.getResources().getConfiguration().smallestScreenWidthDp
                >= LARGE_SCREEN_DP;
    }

    /** Vrai si l'appareil possède un écran tactile. */
    public static boolean hasTouchscreen(Context context) {
        return context.getPackageManager()
                .hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN);
    }

    /**
     * Vrai quand l'interface doit mettre le focus en avant : TV, tablette ou
     * appareil sans tactile (boîtier TV, clavier).
     */
    public static boolean usesFocusNavigation(Context context) {
        return isTelevision(context) || isLargeScreen(context) || !hasTouchscreen(context);
    }

    /** Facteur d'agrandissement de l'élément qui a le focus (1 = aucun). */
    public static float focusScale(Context context) {
        return context.getResources().getInteger(R.integer.home_focus_scale_percent)
                / 100f;
    }

    // =========================================================
    // MISE EN PAGE DES GRANDS ÉCRANS
    // =========================================================

    /** Vrai quand l'écran mérite la mise en page « large » (tablette / TV). */
    public static boolean isWide(Context context) {
        return isLargeScreen(context) || isTelevision(context);
    }

    /** Largeur de l'écran en dp. */
    public static int screenWidthDp(Context context) {
        return context.getResources().getConfiguration().screenWidthDp;
    }

    /**
     * Nombre de colonnes d'une grille : le nombre habituel sur téléphone, et
     * sur grand écran autant de colonnes que la largeur le permet, sans
     * descendre sous {@code phoneColumns} ni dépasser {@code maxColumns}.
     */
    public static int columnsFor(Context context, float availableWidthDp,
                                 float targetItemWidthDp,
                                 int phoneColumns, int maxColumns) {
        if (!isWide(context)) return phoneColumns;
        int columns = Math.round(availableWidthDp / targetItemWidthDp);
        return Math.max(phoneColumns, Math.min(maxColumns, columns));
    }

    /**
     * Centre une colonne de contenu sur grand écran : les marges latérales
     * absorbent la place en trop pour que le contenu ne dépasse jamais
     * {@code maxWidthPx}. Sur téléphone (ou sur un écran plus étroit que le
     * plafond) rien n'est modifié.
     */
    public static void capContent(@Nullable View scroll, @Nullable View content,
                                  int maxWidthPx) {
        if (scroll == null || content == null) return;
        if (!isWide(content.getContext())) return;

        final int baseStart = content.getPaddingStart();
        final int baseEnd = content.getPaddingEnd();

        scroll.addOnLayoutChangeListener(
                (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                    int width = right - left;
                    if (width <= 0) return;
                    int extra = Math.max(0, (width - maxWidthPx) / 2);
                    int start = baseStart + extra;
                    if (content.getPaddingStart() != start) {
                        content.setPaddingRelative(start, content.getPaddingTop(),
                                start, content.getPaddingBottom());
                    }
                });
    }
}
