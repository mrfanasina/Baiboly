package com.fa.baiboly.ui.common;

import android.graphics.text.LineBreaker;
import android.os.Build;
import android.widget.TextView;

/**
 * Réglages typographiques partagés par les écrans de lecture.
 *
 * <p>La justification doit être configurée avant le premier {@code setText()} :
 * sur Android 10 et certaines surcouches constructeur, la modifier après la
 * création du Layout est silencieusement ignorée. Ce utilitaire centralise ce
 * réglage afin que le dictionnaire, Mofonaina et Aina se comportent de la même
 * façon, sans dupliquer le code dans chaque écran.</p>
 */
public final class ReadingTypography {

    private ReadingTypography() {
    }

    /**
     * Applique la stratégie de mise en page et le mode de justification à un
     * TextView. À appeler juste après la création de la vue, avant setText().
     *
     * @param tv         le TextView à configurer
     * @param justified  vrai pour justifier à gauche et à droite
     */
    public static void applyJustification(TextView tv, boolean justified) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            tv.setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY);
            tv.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            tv.setJustificationMode(justified
                    ? LineBreaker.JUSTIFICATION_MODE_INTER_WORD
                    : LineBreaker.JUSTIFICATION_MODE_NONE);
        }
    }
}
