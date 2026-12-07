package com.fa.baiboly.ui.common;

import android.app.Activity;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fa.baiboly.R;
import com.google.android.material.appbar.AppBarLayout;

/**
 * Barre du haut « verre » des écrans secondaires : la même que l'accueil et
 * le lecteur de la Baiboly.
 *
 * <p>Les barres système deviennent transparentes, la barre (AppBarLayout ou
 * Toolbar) s'étend sous la barre d'état et prend le fond flouté de la photo
 * de l'écran. Le contenu reste sous la barre et ne passe pas sous la barre
 * de navigation.</p>
 *
 * <p>À appeler juste après {@code setContentView()}. Un écran sans barre
 * (aucune AppBarLayout / Toolbar) n'est pas modifié.</p>
 */
public final class GlassTopBar {

    private GlassTopBar() {
    }

    public static void install(@NonNull Activity activity, @Nullable View root) {
        if (root == null) return;

        EdgeBars.makeSystemBarsTransparent(activity);

        AppBarLayout appBar = find(root, AppBarLayout.class);
        Toolbar toolbar = appBar != null ? find(appBar, Toolbar.class) : find(root, Toolbar.class);
        final View bar = appBar != null ? (View) appBar : toolbar;
        if (bar == null) return;

        // Le verre remplace le fond opaque de la barre.
        if (toolbar != null) toolbar.setBackgroundColor(Color.TRANSPARENT);
        bar.setBackgroundColor(Color.TRANSPARENT);

        final boolean isAppBar = appBar != null;
        final int photoRes = AppBackgrounds.photoForScreen(activity,
                activity.getClass().getName());

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            applyTopInset(bar, isAppBar, bars.top);
            applyRootBottom(root, bars.bottom);
            AppBackgrounds.applyGlassBar(bar, photoRes);
            // La barre vient peut-être de changer de hauteur : le verre est
            // recalculé après la mesure, avec sa taille réelle.
            bar.post(() -> AppBackgrounds.applyGlassBar(bar, photoRes));
            return insets;
        });

        ViewCompat.requestApplyInsets(root);
    }

    /** La barre prend la hauteur de la barre d'état. */
    private static void applyTopInset(View bar, boolean isAppBar, int top) {
        if (isAppBar) {
            Integer original = (Integer) bar.getTag(R.id.tag_top_bar_inset);
            if (original == null) {
                original = bar.getPaddingTop();
                bar.setTag(R.id.tag_top_bar_inset, original);
            }
            bar.setPadding(bar.getPaddingLeft(), original + top,
                    bar.getPaddingRight(), bar.getPaddingBottom());
            return;
        }

        // Toolbar seule, à hauteur fixe : on l'agrandit de la barre d'état.
        ViewGroup.LayoutParams lp = bar.getLayoutParams();
        if (lp != null) {
            int height = EdgeBars.actionBarSizePx(bar.getContext()) + top;
            if (lp.height != height) {
                lp.height = height;
                bar.setLayoutParams(lp);
            }
        }
        bar.setPadding(bar.getPaddingLeft(), top,
                bar.getPaddingRight(), bar.getPaddingBottom());
    }

    /** Le contenu de l'écran reste au-dessus de la barre de navigation. */
    private static void applyRootBottom(View root, int bottom) {
        Integer original = (Integer) root.getTag(R.id.tag_top_bar_inset);
        if (original == null) {
            original = root.getPaddingBottom();
            root.setTag(R.id.tag_top_bar_inset, original);
        }
        root.setPadding(root.getPaddingLeft(), root.getPaddingTop(),
                root.getPaddingRight(), original + bottom);
    }

    @SuppressWarnings("unchecked")
    private static <T extends View> T find(View view, Class<T> type) {
        if (type.isInstance(view)) return (T) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                T found = find(group.getChildAt(i), type);
                if (found != null) return found;
            }
        }
        return null;
    }
}
