package com.fa.baiboly.ui.common;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Rend un élément visible et évident quand il a le focus : anneau de couleur
 * primaire, léger agrandissement et relief. C'est ce qui permet de piloter
 * l'accueil à la télécommande d'une Google TV ou au clavier d'une tablette.
 *
 * <p>Rien n'est appliqué sur téléphone : {@link RemoteUi#usesFocusNavigation}
 * filtre en amont, et de toute façon un écran tactile ne montre jamais de
 * focus tant qu'aucun périphérique n'en envoie.</p>
 */
public final class FocusHighlighter {

    /** Éléments déjà décorés (évite de cumuler les anneaux). */
    private static final Set<View> ATTACHED =
            Collections.newSetFromMap(new WeakHashMap<View, Boolean>());

    private static final long FOCUS_ANIM_MS = 120L;

    private FocusHighlighter() {
    }

    /**
     * Décore un élément focusable (carte, ligne, bouton). Sans effet si
     * l'appareil n'utilise pas le focus, si la vue n'est pas focusable ou si
     * elle est déjà décorée.
     */
    public static void attach(@Nullable View view) {
        if (view == null) return;

        final Context context = view.getContext();
        if (!RemoteUi.usesFocusNavigation(context)) return;
        if (!view.isFocusable()) return;
        if (!ATTACHED.add(view)) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // L'anneau maison remplace le halo système, qui déborde des cartes.
            view.setDefaultFocusHighlightEnabled(false);
        }

        final float scale = RemoteUi.focusScale(context);
        final int primary = MaterialColors.getColor(
                view, androidx.appcompat.R.attr.colorPrimary);

        if (view instanceof MaterialCardView) {
            attachCard((MaterialCardView) view, primary, scale);
        } else {
            attachRing(view, primary, scale);
        }
    }

    /**
     * Parents d'un élément décoré : le rayon d'action du focus (anneau et
     * agrandissement) doit pouvoir dépasser du conteneur.
     */
    public static void allowOverflow(@Nullable View view) {
        if (view instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) view).setClipChildren(false);
            ((android.view.ViewGroup) view).setClipToPadding(false);
        }
    }

    /** Carte de l'accueil : bordure colorée + relief + agrandissement. */
    private static void attachCard(@NonNull final MaterialCardView card,
                                   final int primary,
                                   final float scale) {
        final Context context = card.getContext();
        final int baseStroke = card.getStrokeWidth();
        final int focusStroke = Math.max(1, UiUtils.dpRound(context, 2));
        final float lift = UiUtils.dp(context, 10f);

        card.setOnFocusChangeListener((v, hasFocus) -> {
            card.setStrokeColor(primary);
            card.setStrokeWidth(hasFocus ? focusStroke : baseStroke);
            card.animate()
                    .scaleX(hasFocus ? scale : 1f)
                    .scaleY(hasFocus ? scale : 1f)
                    .translationZ(hasFocus ? lift : 0f)
                    .setDuration(FOCUS_ANIM_MS)
                    .start();
        });
        allowOverflow(card.getParent() instanceof View ? (View) card.getParent() : null);
    }

    /**
     * Ligne, bouton ou icône : un anneau dessiné au-dessus du ripple existant,
     * qui ne s'affiche que lorsque l'élément a le focus.
     */
    private static void attachRing(@NonNull final View view,
                                   final int color,
                                   final float scale) {
        final Context context = view.getContext();
        final float radius = UiUtils.dp(context, 14f);
        final int stroke = Math.max(2, UiUtils.dpRound(context, 2));

        final FocusRingDrawable ring = new FocusRingDrawable(color, radius, stroke);
        ring.setState(view.getDrawableState());

        // Le ripple déjà présent (selectableItemBackground) reste dans la
        // première couche : seul l'anneau est ajouté par-dessus.
        final Drawable existing = view.getForeground();
        final Drawable[] layers = existing != null
                ? new Drawable[]{existing, ring}
                : new Drawable[]{ring};
        view.setForeground(new LayerDrawable(layers));

        view.setOnFocusChangeListener((v, hasFocus) ->
                v.animate()
                        .scaleX(hasFocus ? scale : 1f)
                        .scaleY(hasFocus ? scale : 1f)
                        .setDuration(FOCUS_ANIM_MS)
                        .start());

        allowOverflow(view.getParent() instanceof View ? (View) view.getParent() : null);
    }

    /** Anneau arrondi qui ne se dessine que dans l'état « focused ». */
    private static final class FocusRingDrawable extends Drawable {

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final float radius;
        private boolean focused;

        FocusRingDrawable(int color, float radius, int strokeWidth) {
            this.radius = radius;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(strokeWidth);
            paint.setColor(color);
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        protected boolean onStateChange(int[] state) {
            boolean now = false;
            for (int s : state) {
                if (s == android.R.attr.state_focused) {
                    now = true;
                    break;
                }
            }
            if (now == focused) return false;
            focused = now;
            invalidateSelf();
            return true;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (!focused) return;
            Rect bounds = getBounds();
            float inset = paint.getStrokeWidth() / 2f;
            box.set(bounds.left + inset, bounds.top + inset,
                    bounds.right - inset, bounds.bottom - inset);
            canvas.drawRoundRect(box, radius, radius, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
