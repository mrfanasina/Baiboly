package com.fa.baiboly.ui.dictionary;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.viewpager2.widget.ViewPager2;

import com.fa.baiboly.R;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.dictionary.DictionaryService;
import com.fa.baiboly.databinding.ActivityDictionaryDetailBinding;
import com.fa.baiboly.models.DictionaryEntry;
import com.fa.baiboly.ui.common.EdgeBars;
import com.fa.baiboly.ui.common.ScrollTitleAnimator;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fiche d'un mot du dictionnaire. Toutes les fiches sont dans un ViewPager2 :
 * le swipe gauche / droite fait défiler les mots voisins dans l'ordre
 * alphabétique, comme les chants (Fihirana) et les chapitres de la Bible.
 *
 * <p>Chaque page ({@link DictionaryPageFragment}) affiche sa définition, ses
 * liens internes et ses versets. La vedette glisse dans la barre du haut
 * quand l'en-tête de la page passe dessous.</p>
 */
public class DictionaryDetailActivity extends AppCompatActivity
        implements DictionaryPageFragment.Host {

    public static final String EXTRA_DICT_ID = "dict_id";

    private static final String DEFAULT_TITLE = "Diksionera Baiboly";

    private ActivityDictionaryDetailBinding binding;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private boolean titleShowing;

    public static void open(Context context, int dictId) {
        Intent intent = new Intent(context, DictionaryDetailActivity.class);
        intent.putExtra(EXTRA_DICT_ID, dictId);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);
        super.onCreate(savedInstanceState);

        binding = ActivityDictionaryDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupEdgeToEdge();

        binding.toolbarTitle.setText(DEFAULT_TITLE);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        int dictId = getIntent().getIntExtra(EXTRA_DICT_ID, -1);
        if (dictId <= 0) {
            finish();
            return;
        }

        loadPages(dictId);
    }

    /**
     * Bord à bord : la barre d'état est transparente, la barre translucide la
     * recouvre et les pages défilent dessous.
     */
    private void setupEdgeToEdge() {
        EdgeBars.makeSystemBarsTransparent(this);

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            EdgeBars.applyAppBarInset(binding.appBar, bars.top);
            return insets;
        });
        ViewCompat.requestApplyInsets(binding.getRoot());
    }

    /**
     * Charge l'ordre alphabétique (identifiant + vedette seulement), puis
     * ouvre le pager sur le mot demandé.
     */
    private void loadPages(int dictId) {
        final Context appContext = getApplicationContext();

        executor.execute(() -> {
            List<DictionaryEntry> entries =
                    DictionaryService.get(appContext).getAllHeadwords();

            int start = 0;
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).getId() == dictId) {
                    start = i;
                    break;
                }
            }

            final List<DictionaryEntry> pages = new ArrayList<>(entries);
            final int index = start;

            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;

                if (pages.isEmpty()) {
                    finish();
                    return;
                }

                binding.pagerDict.setAdapter(
                        new DictionaryPagerAdapter(this, pages));
                // La page voisine est prête : le swipe la montre aussitôt.
                binding.pagerDict.setOffscreenPageLimit(1);
                binding.pagerDict.setPageTransformer((page, position) -> {
                    float absPos = Math.abs(position);
                    page.setAlpha(1f - absPos * 0.3f);
                    float scale = 1f - absPos * 0.05f;
                    page.setScaleX(scale);
                    page.setScaleY(scale);
                });

                binding.pagerDict.setCurrentItem(index, false);

                binding.pagerDict.registerOnPageChangeCallback(
                        new ViewPager2.OnPageChangeCallback() {
                            @Override
                            public void onPageSelected(int position) {
                                // Nouvelle fiche : on repart de « Diksionera
                                // Baiboly » ; la page rétablit sa vedette au
                                // premier défilement.
                                titleShowing = false;
                                binding.toolbarTitle.setText(DEFAULT_TITLE);
                            }
                        });
            });
        });
    }

    @Override
    public void onDictionaryHeaderScrolled(int position, String headword,
                                           boolean showing) {
        if (binding == null || binding.pagerDict.getCurrentItem() != position) {
            return;
        }
        if (showing == titleShowing) {
            return;
        }
        titleShowing = showing;

        String title = showing && headword != null && !headword.isEmpty()
                ? headword
                : DEFAULT_TITLE;
        ScrollTitleAnimator.animate(binding.toolbarTitle, title);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
