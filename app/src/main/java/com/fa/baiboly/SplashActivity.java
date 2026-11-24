package com.fa.baiboly;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.DatabaseHelper;
import com.fa.baiboly.ui.home.HomeCache;

public class SplashActivity extends AppCompatActivity {

    private static final String PREFS_NAME = "app_settings";

    /** Durée minimale du splash : l'animation garde son temps de jeu. */
    private static final long SPLASH_MIN_MS = 1250;
    /** Au-delà, on ouvre l'accueil même si le préchargement n'est pas fini. */
    private static final long SPLASH_MAX_MS = 3500;

    private final Handler splashHandler = new Handler(Looper.getMainLooper());
    /** Début du splash (pour respecter la durée minimale de l'animation). */
    private long splashStart;
    /** Vrai quand la base et les cartes de l'accueil sont prêtes. */
    private volatile boolean warmupDone;
    private boolean navigated;

    private static final String[][] VERSES = {
            {"Fa velona sy mahery ny tenin'Andriamanitra ka maranitra noho ny sabatra roa lela", "Hebreo 4:12"},
            {"Izay soratra rehetra nomen'ny tsindrimandrin'Andriamanitra dia mahasoa koa ho fampianarana, ho fandresen-dahatra, ho fanitsiana izay diso, ho fitaizana amin'ny fahamarinana,", "2 Timoty 3:16"},
            {"Aza matahotra ianao, fa momba anao Aho; Ary aza miherikerika foana, fa Izaho no Andriamanitrao; ", "Isaia 41:10a"},
            {"Mampahery anao Aho sady mamonjy anao; Eny, mitantana anao amin'ny tanana ankavanan'ny fahamarinako Aho.\", ", "Isaia 41:10b"},
            {"Ampianaro ny lalanao aho, Jehovah ô; ary tariho amin'ny lalana marina aho noho ny fahavaloko..", "Salamo 27:11"},
            {"Hisaotra an'i Jehovah lalandava aho; ho eo am-bavako mandrakariva ny fiderana Azy.", "Salamo 34:1"},
            {"Mitady an'i Jehovah aho, dia mamaly ahy Izy ka manafaka ahy amin'ny tahotro rehetra.", "Salamo 34:4"},
            {"Ity olo-mahantra ity niantso, dia nihaino Jehovah ka namonjy azy tamin'ny fahoriany rehetra.", "Salamo 34:6"}
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);
        WindowManager.LayoutParams params =
                getWindow().getAttributes();

        params.preferredRefreshRate = 120.0f;

        getWindow().setAttributes(params);

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        // Pick random verse
        ImageView icon = findViewById(R.id.splashIcon);
        TextView title = findViewById(R.id.splashTitle);
        TextView subtitle = findViewById(R.id.splashSubtitle);
        View divider = findViewById(R.id.splashDivider);
        TextView verse = findViewById(R.id.splashVerse);
        TextView reference = findViewById(R.id.splashReference);

        int randomIndex = (int) (Math.random() * VERSES.length);
        verse.setText("\u201C" + VERSES[randomIndex][0] + "\u201D");
        reference.setText(VERSES[randomIndex][1]);

        splashStart = android.os.SystemClock.elapsedRealtime();

        // Ouvre la base pendant l'animation : la copie initiale (36 Mo) et
        // l'import du dictionnaire se font ici, plus au premier affichage
        // de l'accueil.
        warmUpDatabase();

        // Play animations directly
        playAnimations(icon, title, subtitle, divider, verse, reference);

        // Départ dès l'animation jouée et les données prêtes (sinon l'accueil
        // s'affichait avant la fin du préchargement et ses cartes arrivaient
        // une à une).
        splashHandler.postDelayed(this::maybeGoToMain, SPLASH_MIN_MS);
        // Sécurité : on ne bloque jamais l'ouverture plus de SPLASH_MAX_MS.
        splashHandler.postDelayed(this::openMain, SPLASH_MAX_MS);
    }

    /**
     * Prépare la base et les données de l'accueil en arrière-plan pendant le
     * splash. La première ouverture copie la base livrée dans les assets
     * (~36 Mo) : sans cela, ce travail arrivait dans le thread UI du premier
     * écran d'accueil. Les cartes de l'accueil sont ensuite préchargées pour
     * que le premier affichage soit déjà complet.
     */
    private void warmUpDatabase() {
        new Thread(() -> {
            try {
                try {
                    new DatabaseHelper(getApplicationContext()).getReadableDatabase();
                } catch (Exception ignored) {
                    // La copie sera retentée au premier accès réel à la base.
                }
                // Vérification du mofonaina lancée tout de suite : le réseau
                // est ce qui prend le plus de temps (deux pages à charger).
                HomeCache.refreshMofonaina(getApplicationContext(), null);
                HomeCache.prefetch(getApplicationContext());
            } catch (Exception ignored) {
                // Le préchargement est un bonus : l'accueil chargera lui-même.
            } finally {
                warmupDone = true;
                splashHandler.post(this::maybeGoToMain);
            }
        }, "splash-db-warmup").start();
    }

    /** Ouvre l'accueil si les données sont prêtes, sans couper l'animation
     *  avant {@link #SPLASH_MIN_MS}. */
    private void maybeGoToMain() {
        if (!warmupDone) return;
        long remaining = SPLASH_MIN_MS
                - (android.os.SystemClock.elapsedRealtime() - splashStart);
        if (remaining > 0) {
            splashHandler.postDelayed(this::openMain, remaining);
            return;
        }
        openMain();
    }

    private void openMain() {
        if (navigated || isFinishing()) return;
        navigated = true;
        startActivity(new Intent(SplashActivity.this, MainActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }
    private void playAnimations(ImageView icon, TextView title, TextView subtitle,
                                 View divider, TextView verse, TextView reference) {
        long d = 600;
        DecelerateInterpolator ease = new DecelerateInterpolator(2f);

        AnimatorSet iconAnim = new AnimatorSet();
        iconAnim.playTogether(
                ObjectAnimator.ofFloat(icon, "alpha", 0f, 1f),
                ObjectAnimator.ofFloat(icon, "scaleX", 0.5f, 1f),
                ObjectAnimator.ofFloat(icon, "scaleY", 0.5f, 1f)
        );
        iconAnim.setDuration(d); iconAnim.setInterpolator(ease); iconAnim.setStartDelay(0);

        AnimatorSet titleAnim = new AnimatorSet();
        titleAnim.playTogether(
                ObjectAnimator.ofFloat(title, "alpha", 0f, 1f),
                ObjectAnimator.ofFloat(title, "translationY", 20f, 0f)
        );
        titleAnim.setDuration(d); titleAnim.setInterpolator(ease); titleAnim.setStartDelay(150);

        ObjectAnimator subAlpha = ObjectAnimator.ofFloat(subtitle, "alpha", 0f, 1f);
        subAlpha.setDuration(d); subAlpha.setInterpolator(ease); subAlpha.setStartDelay(250);

        AnimatorSet divAnim = new AnimatorSet();
        divAnim.playTogether(
                ObjectAnimator.ofFloat(divider, "alpha", 0f, 1f),
                ObjectAnimator.ofFloat(divider, "scaleX", 0f, 1f)
        );
        divAnim.setDuration(450); divAnim.setInterpolator(ease); divAnim.setStartDelay(320);

        AnimatorSet verseAnim = new AnimatorSet();
        verseAnim.playTogether(
                ObjectAnimator.ofFloat(verse, "alpha", 0f, 1f),
                ObjectAnimator.ofFloat(verse, "translationY", 15f, 0f)
        );
        verseAnim.setDuration(700); verseAnim.setInterpolator(ease); verseAnim.setStartDelay(400);

        ObjectAnimator refAlpha = ObjectAnimator.ofFloat(reference, "alpha", 0f, 1f);
        refAlpha.setDuration(500); refAlpha.setInterpolator(ease); refAlpha.setStartDelay(600);

        AnimatorSet all = new AnimatorSet();
        all.playTogether(iconAnim, titleAnim, subAlpha, divAnim, verseAnim, refAlpha);
        all.start();
    }
}
