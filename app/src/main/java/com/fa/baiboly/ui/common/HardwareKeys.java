package com.fa.baiboly.ui.common;

import android.app.Activity;
import android.view.KeyEvent;
import android.view.View;

/**
 * Chiffres tapés au clavier physique ou à la télécommande, sans clavier
 * virtuel.
 *
 * <p>Les touches sont écoutées sur la vue racine de la fenêtre : un écran
 * tactile n'a donc rien à afficher, et la touche est consommée avant que le
 * système ne cherche quoi que ce soit d'autre. L'écoute n'existe que tant que
 * l'écran est affiché ({@link #attach} dans onResume, {@link
 * Registration#detach()} dans onPause).</p>
 *
 * <p>Une touche déjà traitée par le champ de texte qui a le focus (les
 * chiffres tapés dans un EditText, par exemple) n'arrive jamais ici : le
 * champ la consomme avant.</p>
 */
public final class HardwareKeys {

    /** Écran qui reçoit les chiffres. */
    public interface Handler {

        /** Un chiffre (0 à 9) vient d'être tapé. */
        void onDigit(int digit);

        /** Touche retour arrière (effacer un chiffre). */
        default void onBackspace() {
        }

        /** Touche entrée / valider. */
        default void onConfirm() {
        }
    }

    private HardwareKeys() {
    }

    /**
     * Branche l'écoute des touches sur la fenêtre de l'activité.
     *
     * @return l'inscription, à détacher quand l'écran n'est plus affiché.
     */
    public static Registration attach(Activity activity, Handler handler) {
        final View decor = activity.getWindow().getDecorView();

        final View.OnKeyListener listener = (v, keyCode, event) -> {
            if (handler == null) return false;

            final boolean down = event.getAction() == KeyEvent.ACTION_DOWN;

            final int digit = digitOf(keyCode);
            if (digit >= 0) {
                if (down) handler.onDigit(digit);
                return true;
            }

            if (keyCode == KeyEvent.KEYCODE_DEL
                    || keyCode == KeyEvent.KEYCODE_FORWARD_DEL) {
                if (down) handler.onBackspace();
                return true;
            }

            if (keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                if (down) handler.onConfirm();
                return true;
            }

            return false;
        };

        decor.setOnKeyListener(listener);
        return new Registration(decor);
    }

    /** Chiffre 0-9 d'une touche, ou -1 si la touche n'est pas un chiffre. */
    private static int digitOf(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            return keyCode - KeyEvent.KEYCODE_0;
        }
        if (keyCode >= KeyEvent.KEYCODE_NUMPAD_0
                && keyCode <= KeyEvent.KEYCODE_NUMPAD_9) {
            return keyCode - KeyEvent.KEYCODE_NUMPAD_0;
        }
        return -1;
    }

    /** Écoute active : à détacher dès que l'écran perd le focus. */
    public static final class Registration {

        private final View decor;

        private Registration(View decor) {
            this.decor = decor;
        }

        public void detach() {
            decor.setOnKeyListener(null);
        }
    }
}
