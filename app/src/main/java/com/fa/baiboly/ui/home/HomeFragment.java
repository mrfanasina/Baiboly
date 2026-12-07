package com.fa.baiboly.ui.home;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.color.MaterialColors;

import com.fa.baiboly.MainActivity;
import com.fa.baiboly.R;
import com.fa.baiboly.data.history.HistoryService;
import com.fa.baiboly.data.perikopa.PerikopaService;
import com.fa.baiboly.databinding.FragmentHomeBinding;
import com.fa.baiboly.models.DictionaryEntry;
import com.fa.baiboly.models.History;
import com.fa.baiboly.models.MofonainaData;
import com.fa.baiboly.models.PerikopaDay;
import com.fa.baiboly.ui.common.AppBackgrounds;
import com.fa.baiboly.ui.common.ChristmasMode;
import com.fa.baiboly.ui.common.GlassCardHelper;
import com.fa.baiboly.ui.fanekena.CodeAdapter;
import com.fa.baiboly.ui.fanekena.FanekenaActivity;
import com.fa.baiboly.ui.fihirana.SongDetailActivity;
import com.fa.baiboly.ui.reader.ProgramSession;
import com.fa.baiboly.ui.history.HistoryManageActivity;
import com.fa.baiboly.ui.favorites.FavoritesActivity;
import com.fa.baiboly.ui.ai.AiExplanationActivity;
import com.fa.baiboly.ui.dictionary.DictionaryDetailActivity;
import com.fa.baiboly.ui.mofonaina.AinaOfDayActivity;
import com.fa.baiboly.ui.mofonaina.MofonainaActivity;
import com.fa.baiboly.ui.mofonaina.MofonainaYearlyListActivity;
import com.fa.baiboly.ui.verses.VersesActivity;
import com.fa.baiboly.widgets.MofonainaOfflineWidget;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.fa.baiboly.SettingsFragment;
import com.fa.baiboly.data.CardOrderAdapter;
import com.fa.baiboly.data.HomeCustomCards;

public class HomeFragment extends Fragment {

    private FragmentHomeBinding binding;

    /** Chargement des listes secondaires hors du thread principal. */
    private final ExecutorService homeExecutor = Executors.newSingleThreadExecutor();
    private final Handler homeHandler = new Handler(Looper.getMainLooper());

    /** onResume suit onCreateView : on évite de recharger deux fois.
     *  Les resumes suivants rafraîchissent bien l'historique. */
    private boolean firstResume = true;

    /** Données mofonaina actuellement affichées (pour la session maison). */
    private MofonainaData currentMofonaina;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {

        binding = FragmentHomeBinding.inflate(inflater, container, false);

        // Retour sur l'accueil : les cartes du passage précédent sont reposées
        // tout de suite, sans skeleton ni requête. Un premier affichage (ou un
        // changement de jour) charge normalement.
        final HomeCache.Snapshot shown = HomeCache.peek();
        final boolean alreadyShown = shown != null;
        if (alreadyShown) {
            renderSnapshot(shown);
        } else {
            scheduleSkeleton();
        }

        // Load content
        loadMofonainaPreview(alreadyShown);
        loadAinaCard(alreadyShown);
        loadPerikopa(alreadyShown);
        loadHistory(alreadyShown);
        setupFavoritesCarousel(alreadyShown);

        // Apply card order from settings
        applyCardOrder();

        // Mot du jour du dictionnaire biblique
        setupDictionaryCard(alreadyShown);

        // DAILY READING — hors du thread UI : ReadingService ouvre la base
        // (copie initiale de ~36 Mo au tout premier lancement).
        final Context appContext = requireContext().getApplicationContext();
        homeExecutor.execute(() -> {
            // Déjà préchargée (splash) ou affichée : pas de requête inutile.
            final HomeCache.Snapshot cached = HomeCache.peek();
            final String currentReading = cached != null && cached.reading != null
                    ? cached.reading
                    : HomeCache.loadReading(appContext);
            if (currentReading == null) return;
            HomeCache.current().reading = currentReading;
            homeHandler.post(() -> {
                if (binding == null || !isAdded()) return;
                if (!currentReading.equals(binding.textHome.getText().toString())) {
                    binding.textHome.setText(currentReading);
                }
                hideSkeleton();
            });
        });

        if (!alreadyShown) hideSkeletonWhenReady();

        // Vakiteny anio -> session maison complète, ancrée dessus
        binding.cardReading.setOnClickListener(v -> {
            String ref = binding.textHome.getText().toString().trim();
            openHomeSession(GROUP_READING, "verse", ref);
        });

        // MOFONAINA - open full activity
        binding.cardMofonaina.setOnClickListener(v -> {
            startActivity(new Intent(requireContext(), MofonainaActivity.class));
        });

        // AI BUTTON - open AI with monthly theme as context
        //binding.fabAi.setOnClickListener(v -> openAiWithTheme());

        // VOIR TOUT HISTORIQUE - Open history management
        binding.btnVoirToutHistorique.setOnClickListener(v -> {
            startActivity(new Intent(requireContext(), HistoryManageActivity.class));
        });

        // FAVORIS - écran de gestion
        binding.btnFavoritesSeeAll.setOnClickListener(v -> {
            startActivity(new Intent(requireContext(), FavoritesActivity.class));
        });

        // MOFONAINA "Hijery manontolo" -> open yearly mofonaina
        binding.btnMofonainaVoirTout.setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), MofonainaYearlyListActivity.class);
            intent.putExtra("listType", "mofonaina");
            startActivity(intent);
        });

        binding.btnMofonainaPreviewVoirTout.setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), MofonainaYearlyListActivity.class);
            intent.putExtra("listType", "mofonaina");
            startActivity(intent);
        });

        // PERIKOPA "Hijery manontolo" -> open yearly perikopa
        binding.btnPerikopaVoirTout.setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), MofonainaYearlyListActivity.class);
            intent.putExtra("listType", "perikopa");
            startActivity(intent);
        });

        // Perikopa -> session maison complète, ancrée sur la 1re lecture
        binding.cardPerikopa.setOnClickListener(v -> {
            List<String> allVerses = todayPerikopaVerses();
            if (!allVerses.isEmpty()) {
                String first = allVerses.get(0);
                openHomeSession(GROUP_PERIKOPA, "verse", first);
            }
        });

        // AINA CARD - open day detail
        binding.cardAina.setOnClickListener(v -> {
            startActivity(new Intent(requireContext(), AinaOfDayActivity.class));
        });

        // WIDGET PROMO
        loadWidgetPromo();

        // Mode Noël : message festif, en décembre uniquement.
        updateChristmasGreeting();

        return binding.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null) {
            // Le fond de l'accueil peut avoir été changé dans les paramètres.
            AppBackgrounds.refreshHomeBackground(binding.getRoot());
            // Le mode Noël a pu être activé ou coupé dans les paramètres.
            updateChristmasGreeting();
            // Le premier onResume suit onCreateView, qui a déjà chargé la
            // liste : seul un retour depuis un autre écran la rafraîchit.
            if (!firstResume) {
                loadHistory(true);
                // Les favoris ou leur sélection ont pu changer.
                setupFavoritesCarousel(true);
                // Ordre, visibilité et cartes personnalisées ont pu changer
                // dans les paramètres.
                if (binding != null) applyCardOrder();
            }
        }
        firstResume = false;
    }

    /** « Noely sambatra » ne s'affiche qu'en décembre, si le mode est actif. */
    private void updateChristmasGreeting() {
        if (binding == null) return;
        binding.txtNoelyGreeting.setVisibility(
                ChristmasMode.shouldShow(requireContext()) ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onDestroyView() {
        // Les listes arrivent après coup : rien ne doit toucher une vue morte.
        homeHandler.removeCallbacksAndMessages(null);
        binding = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        homeExecutor.shutdownNow();
        super.onDestroy();
    }

    // =========================================================
    // SKELETON DE CHARGEMENT
    // =========================================================

    /** Affiche/masque le skeleton de l'accueil (avec pulse). */
    private void showSkeleton(boolean show) {
        View skeleton = binding.skeletonHome.getRoot();
        skeleton.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            android.view.animation.Animation pulse =
                    android.view.animation.AnimationUtils.loadAnimation(
                            requireContext(), R.anim.skeleton_pulse);
            skeleton.startAnimation(pulse);
        } else {
            skeleton.clearAnimation();
        }
    }

    /** Affichage différé du skeleton : évite un clignotement quand tout
     *  est prêt en quelques dizaines de millisecondes. */
    private Runnable pendingSkeletonShow;

    /** N'affiche le skeleton que si le premier chargement traîne (> 250 ms). */
    private void scheduleSkeleton() {
        if (pendingSkeletonShow == null) {
            pendingSkeletonShow = () -> {
                pendingSkeletonShow = null;
                if (binding != null) showSkeleton(true);
            };
        }
        homeHandler.postDelayed(pendingSkeletonShow, 250);
    }

    /** Masque le skeleton et annule un affichage encore en attente. */
    private void hideSkeleton() {
        if (pendingSkeletonShow != null) {
            homeHandler.removeCallbacks(pendingSkeletonShow);
            pendingSkeletonShow = null;
        }
        if (binding != null) showSkeleton(false);
    }

    /** Masque le skeleton dès que la lecture du jour est posée.
     *  Repli : au plus tard après 1,5 s, pour ne jamais bloquer l'écran. */
    private void hideSkeletonWhenReady() {
        homeHandler.postDelayed(this::hideSkeleton, 1500);
    }

    /** Repose les cartes à partir des données du passage précédent : aucun
     *  accès base ni réseau, l'écran est complet dès la première frame. */
    private void renderSnapshot(HomeCache.Snapshot snapshot) {
        if (binding == null) return;

        if (snapshot.reading != null) binding.textHome.setText(snapshot.reading);
        if (snapshot.mofonaina != null) displayMofonaina(snapshot.mofonaina);
        if (snapshot.perikopa != null) renderPerikopa(snapshot.perikopa);
        if (snapshot.ainaDate != null) renderAina(snapshot.ainaDate);
        if (snapshot.word != null) renderDailyWord(snapshot.word);
        if (snapshot.history != null) renderHistory(snapshot.history);
        if (snapshot.favorites != null) {
            renderFavorites(snapshot.favorites, snapshot.favoritesOnlySelected);
        }
    }

    /**
     * Carrousel « Favoris » de l'accueil : une petite carte par verset favori,
     * défilement horizontal au doigt. Les favoris affichés suivent le choix
     * fait dans l'écran Favoris (tout, ou seulement ceux cochés).
     */
    private void setupFavoritesCarousel(boolean alreadyShown) {
        if (binding == null) return;

        // Fond choisi pour la carte (écran Favoris).
        applyFavoritesCardBackground();

        final Context context = requireContext().getApplicationContext();

        homeExecutor.execute(() -> {
            final HomeCache.FavoritesData favorites = HomeCache.loadFavorites(context);
            if (favorites == null) return;

            // Même sélection et mêmes favoris qu'au dernier affichage :
            // rien à re-rendre (aucune relecture des versets dans la base).
            if (alreadyShown) {
                HomeCache.Snapshot snapshot = HomeCache.peek();
                if (snapshot != null
                        && favorites.signature.equals(snapshot.favoritesSignature)) {
                    return;
                }
            }

            homeHandler.post(() -> {
                if (binding == null || !isAdded()) return;
                HomeCache.Snapshot snapshot = HomeCache.current();
                snapshot.favorites = favorites.shown;
                snapshot.favoritesSignature = favorites.signature;
                snapshot.favoritesOnlySelected = favorites.onlySelected;
                renderFavorites(favorites.shown, favorites.onlySelected);
            });
        });
    }

    /** Pose les cartes du carrousel à partir des favoris résolus. */
    private void renderFavorites(List<String[]> shown, boolean onlySelected) {
        if (binding == null || !isAdded()) return;

        LinearLayout container = binding.favoritesCarousel;
        container.removeAllViews();

        if (shown.isEmpty()) {
            TextView empty = new TextView(requireContext());
            empty.setText(onlySelected
                    ? "Tsy misy andininy voafantina. Tsindrio « Akisaka » hanovana."
                    : "Tsy mbola misy andininy tianao indrindra. Tsindrio « Akisaka ».");
            int pad = Math.round(8 * getResources().getDisplayMetrics().density);
            empty.setPadding(0, pad, 0, pad);
            empty.setTextColor(ContextCompat.getColor(requireContext(),
                    R.color.secondary_text));
            container.addView(empty);
            return;
        }

        LayoutInflater inflater = getLayoutInflater();
        for (String[] verse : shown) {
            View item = inflater.inflate(R.layout.item_favorite_verse, container, false);
            TextView text = item.findViewById(R.id.itemVerseText);
            TextView reference = item.findViewById(R.id.itemVerseRef);
            text.setText(verse[0]);
            reference.setText(verse[1]);
            item.setOnClickListener(v -> {
                Intent intent = new Intent(requireContext(), VersesActivity.class);
                intent.putExtra("reading", verse[1]);
                startActivity(intent);
            });
            container.addView(item);
        }
    }

    /** Photo choisie dans l'écran Favoris pour la carte « Tianao indrindra ». */
    private void applyFavoritesCardBackground() {
        if (binding == null) return;
        int bgRes = requireContext()
                .getSharedPreferences(FavoritesActivity.PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(FavoritesActivity.KEY_FAVORITES_CARD_BG, 0);
        if (bgRes == 0) return;
        if (AppBackgrounds.CARD_STYLE_SOLID.equals(
                AppBackgrounds.getCardBackgroundStyle(requireContext()))) {
            return;
        }
        AppBackgrounds.applyPhotoToCard(binding.cardFavorites, bgRes);
    }

    /**
     * Helper method to add a stylized row into a container.
     * Used to keep a consistent Premium UI look throughout the fragment.
     */
    private void addPremiumRow(ViewGroup container, String text, int iconRes, View.OnClickListener listener) {
        View row = getLayoutInflater().inflate(R.layout.item_home_row, container, false);

        TextView tv = row.findViewById(R.id.rowText);
        ImageView img = row.findViewById(R.id.rowIcon);

        tv.setText(text);
        img.setImageResource(iconRes);

        GlassCardHelper.styleRow(row, false);

        // Un peu d'air entre les lignes (Mofonaina / Novakiana).
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, Math.round(8 * getResources().getDisplayMetrics().density));
        row.setLayoutParams(lp);

        row.setOnClickListener(listener);
        container.addView(row);
    }

    // =========================================================
    // DICTIONNAIRE : MOT DU JOUR + BOUTON POUR CHANGER
    // =========================================================

    /** Mot du jour actuellement affiché (pour ouvrir sa fiche). */
    private DictionaryEntry currentDailyWord;

    /** Décalage du tirage du jour (persistant, remis à zéro demain). */
    private int dailyWordOffset;

    /**
     * Carte « Diksionera Baiboly » de l'accueil : un mot tiré au sort pour la
     * journée, son aperçu de définition, et un petit bouton pour en changer.
     */
    private void setupDictionaryCard(boolean alreadyShown) {

        SharedPreferences prefs = requireContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        final String offsetKey = HomeCache.dailyWordOffsetKey();
        dailyWordOffset = HomeCache.dailyWordOffset(requireContext());

        binding.btnShuffleWord.setOnClickListener(v -> {
            dailyWordOffset++;
            prefs.edit().putInt(offsetKey, dailyWordOffset).apply();
            v.animate().rotationBy(180f).setDuration(250).start();
            loadDailyWord();
        });

        binding.cardDictionary.setOnClickListener(v -> {
            if (currentDailyWord != null) {
                DictionaryDetailActivity.open(requireContext(), currentDailyWord.getId());
            }
        });

        // Mot déjà affiché pour ce tirage : rien à recharger.
        if (alreadyShown) {
            HomeCache.Snapshot snapshot = HomeCache.peek();
            if (snapshot != null && snapshot.word != null
                    && snapshot.wordOffset == dailyWordOffset) {
                return;
            }
        }

        loadDailyWord();
    }

    /** Charge le mot du jour hors du thread principal. */
    private void loadDailyWord() {

        final Activity activity = getActivity();
        if (activity == null) return;

        final Context appContext = activity.getApplicationContext();
        final int offset = dailyWordOffset;

        new Thread(() -> {
            final DictionaryEntry entry = HomeCache.loadDailyWord(appContext, offset);

            homeHandler.post(() -> {
                if (binding == null || !isAdded()) return;

                HomeCache.Snapshot snapshot = HomeCache.current();
                snapshot.word = entry;
                snapshot.wordOffset = offset;

                renderDailyWord(entry);
            });
        }).start();
    }

    /** Pose le mot du jour et son aperçu de définition. */
    private void renderDailyWord(DictionaryEntry entry) {
        if (binding == null || !isAdded()) return;

        currentDailyWord = entry;

        if (entry == null) {
            binding.textDictWord.setText("—");
            binding.textDictPreview.setText(R.string.home_tsy_misy_voambolana);
            binding.textDictQualifier.setVisibility(View.GONE);
            return;
        }

        binding.textDictWord.setText(entry.getHeadword());
        binding.textDictPreview.setText(entry.getPreview(190));

        String qualifier = entry.getQualifier();
        if (qualifier != null && !qualifier.trim().isEmpty()) {
            binding.textDictQualifier.setText(qualifier);
            binding.textDictQualifier.setVisibility(View.VISIBLE);
        } else {
            binding.textDictQualifier.setVisibility(View.GONE);
        }
    }

    /**
     * Loads the Perikopa (liturgical readings) for the current day.
     * Shows ALL perikopa readings (up to 3) with liturgical color backgrounds.
     */
    private void loadPerikopa(boolean alreadyShown) {
        // Carte déjà posée depuis le dernier passage (données du jour).
        if (alreadyShown) {
            HomeCache.Snapshot snapshot = HomeCache.peek();
            if (snapshot != null && snapshot.perikopa != null) return;
        }

        final Context context = requireContext().getApplicationContext();

        homeExecutor.execute(() -> {
            final HomeCache.PerikopaData data = HomeCache.loadPerikopa(context);
            if (data == null) return;

            homeHandler.post(() -> {
                if (binding == null || !isAdded()) return;

                HomeCache.current().perikopa = data;
                renderPerikopa(data);
            });
        });
    }

    /** Pose la carte perikopa : lohahevitra, titre, date et lectures. */
    private void renderPerikopa(HomeCache.PerikopaData data) {
        if (binding == null || !isAdded()) return;

        final PerikopaDay perikopa = data.day;

        binding.lohahevitra.setText(data.lohahevitra);

        // Titre = nom de la perikopa
        String title = perikopa.getName() != null
                ? perikopa.getName() : "Perikopa";
        binding.textPerikopaTitle.setText(title);

        // Date (seulement si fallback = pas aujourd'hui)
        if (data.fallback && perikopa.getDate() != null
                && !perikopa.getDate().isEmpty()) {
            binding.textPerikopaDate.setVisibility(View.VISIBLE);
            binding.textPerikopaDate.setText(formatDateShort(perikopa.getDate()));
        } else {
            binding.textPerikopaDate.setVisibility(View.GONE);
        }

        List<String> verses = perikopa.getVerses();
        binding.perikopaContainer.removeAllViews();

        if (verses != null) {
            for (String verse : verses) {
                addPerikopaRow(binding.perikopaContainer, verse, data.color,
                        v -> openHomeSession(GROUP_PERIKOPA, "verse", verse));
            }
        }
    }

    /**
     * Format yyyy-MM-dd -> "dd MMM" in Malagasy.
     */
    private static String formatDateShort(String date) {
        try {
            String[] parts = date.split("-");
            int day = Integer.parseInt(parts[2]);
            int month = Integer.parseInt(parts[1]);
            String[] months = {"Janoary", "Febroary", "Martsa", "Aprily", "Mey", "Jona",
                    "Jolay", "Aogositra", "Septambra", "Oktobra", "Novambra", "Desambra"};
            return day + " " + months[ month - 1];
        } catch (Exception e) {
            return date;
        }
    }

    /**
     * Adds a perikopa row on a discreet glass surface (liturgical color kept
     * for the icon only).
     */
    private void addPerikopaRow(ViewGroup container, String text, int seasonColor, View.OnClickListener listener) {
        View row = getLayoutInflater().inflate(R.layout.item_home_row, container, false);

        TextView tv = row.findViewById(R.id.rowText);
        ImageView img = row.findViewById(R.id.rowIcon);

        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(requireContext(), R.color.textPrimary));
        img.setImageResource(R.drawable.ic_bible);
        img.setImageTintList(ColorStateList.valueOf(seasonColor));

        GlassCardHelper.styleRow(row, false);
        // Margin between rows
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, Math.round(8 * getResources().getDisplayMetrics().density));
        row.setLayoutParams(lp);

        row.setOnClickListener(listener);
        container.addView(row);
    }

    /** Délai minimum entre deux vérifications du mofonaina. */
    private static final long MOFONAINA_REFRESH_MS = 5 * 60 * 1000L;

    /**
     * Charge le Mofonaina (pain quotidien) : cache HTML d'abord, puis
     * vérification en arrière-plan (réseau seulement si le cache n'est pas
     * d'aujourd'hui). Un contenu identique n'est pas re-rendu.
     */
    private void loadMofonainaPreview(boolean alreadyShown) {
        final HomeCache.Snapshot snapshot = HomeCache.peek();
        final boolean alreadyRendered = alreadyShown
                && snapshot != null && snapshot.mofonaina != null;

        // Carte déjà à l'écran et vérifiée récemment : on ne refait rien
        // (ni relecture du cache HTML, ni parsing, ni réseau).
        if (alreadyRendered
                && System.currentTimeMillis() - snapshot.mofonainaCheckedAt
                < MOFONAINA_REFRESH_MS) {
            return;
        }

        final Context appContext = requireContext().getApplicationContext();

        // 1. Cache lu hors du thread UI (fichier local, aucun réseau).
        if (!alreadyRendered) {
            homeExecutor.execute(() -> {
                final MofonainaData cached = HomeCache.loadMofonainaFromCache(appContext);
                if (cached == null) return;

                final String signature = HomeCache.mofonainaSignature(cached);
                homeHandler.post(() -> {
                    if (binding == null || !isAdded()) return;
                    HomeCache.Snapshot snap = HomeCache.current();
                    snap.mofonaina = cached;
                    snap.mofonainaSignature = signature;
                    displayMofonaina(cached);
                });
            });
        }

        // 2. Vérification en arrière-plan, partagée avec le splash : une seule
        //    requête à la fois, et le réseau seulement si le cache HTML n'est
        //    pas du jour. Le résultat arrive sur le thread principal.
        HomeCache.refreshMofonaina(appContext, data -> {
            if (binding == null || !isAdded()) return;
            displayMofonaina(data);
        });
    }

    /**
     * Loads Aina sy Fahasalamana data from the local JSON database
     * and displays the card with today's entry info.
     */
    private void loadAinaCard(boolean alreadyShown) {
        // Le contenu Aina du jour est déjà affiché : pas de resynchronisation.
        if (alreadyShown) {
            HomeCache.Snapshot snapshot = HomeCache.peek();
            if (snapshot != null && snapshot.ainaDate != null) return;
        }

        final Context appContext = requireContext().getApplicationContext();

        new Thread(() -> {
            final String date = HomeCache.loadAinaDate(appContext);
            if (date == null) return;

            homeHandler.post(() -> {
                if (binding == null || !isAdded()) return;
                HomeCache.current().ainaDate = date;
                renderAina(date);
            });
        }).start();
    }

    /** Affiche la carte Aina avec la date de l'entrée du jour. */
    private void renderAina(String date) {
        if (binding == null) return;
        ainaLoaded = true;
        binding.ainaDate.setText(date);
        applyCardVisibility();
    }

    /**
     * Reorder home cards based on user preference from settings.
     * Cards are inside the NestedScrollView's LinearLayout.
     *
     * <p>Les cartes masquées restent en place mais invisibles, et les cartes
     * personnalisées (andininy, hira, fanekena, naoty) sont insérées dans
     * l'ordre choisi.</p>
     */
    private void applyCardOrder() {
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String saved = prefs.getString(SettingsFragment.KEY_HOME_CARD_ORDER, null);

        List<String> order;
        if (saved != null && !saved.isEmpty()) {
            String[] parts = saved.split(",");
            order = new ArrayList<>();
            for (String part : parts) {
                if (!part.trim().isEmpty()) order.add(part.trim());
            }
            order = CardOrderAdapter.normalize(order);
        } else {
            order = CardOrderAdapter.getDefaultOrder();
        }

        // Cartes personnalisées : celles ajoutées après l'enregistrement de
        // l'ordre sont affichées à la fin.
        List<HomeCustomCards.Card> customCards = HomeCustomCards.getAll(requireContext());
        Map<String, HomeCustomCards.Card> customById = new HashMap<>();
        for (HomeCustomCards.Card card : customCards) customById.put(card.id, card);
        for (HomeCustomCards.Card card : customCards) {
            if (!order.contains(card.id)) order.add(card.id);
        }

        hiddenCards = HomeCustomCards.getHidden(requireContext());

        // Map preference keys to view IDs
        Map<String, Integer> viewMap = new HashMap<>();
        viewMap.put("mofonaina", R.id.cardMofonaina);
        viewMap.put("reading", R.id.cardReading);
        viewMap.put("diksionera", R.id.cardDictionary);
        viewMap.put("aina", R.id.cardAina);
        viewMap.put("perikopa", R.id.cardPerikopa);
        viewMap.put("history", R.id.cardHistory);
        viewMap.put("favorites", R.id.cardFavorites);

        // Find the parent LinearLayout (inside NestedScrollView)
        android.view.ViewGroup root = binding.getRoot();
        android.widget.LinearLayout linearParent = null;
        if (root instanceof android.widget.LinearLayout) {
            // root -> NestedScrollView -> LinearLayout
            for (int i = 0; i < ((android.view.ViewGroup) root).getChildCount(); i++) {
                android.view.View child = ((android.view.ViewGroup) root).getChildAt(i);
                if (child instanceof androidx.core.widget.NestedScrollView) {
                    androidx.core.widget.NestedScrollView sv = (androidx.core.widget.NestedScrollView) child;
                    if (sv.getChildCount() > 0 && sv.getChildAt(0) instanceof android.widget.LinearLayout) {
                        linearParent = (android.widget.LinearLayout) sv.getChildAt(0);
                        break;
                    }
                }
            }
        }

        if (linearParent == null) return;

        // Les cartes personnalisées sont reconstruites à chaque passage :
        // on retire les anciennes de l'écran.
        for (int i = linearParent.getChildCount() - 1; i >= 0; i--) {
            android.view.View child = linearParent.getChildAt(i);
            if (child.getTag(R.id.tag_home_custom) != null) {
                linearParent.removeView(child);
            }
        }

        // Reorder views : on retire puis réinsère les cartes dans l'ordre
        // choisi (bringToFront inversait l'ordre affiché).
        List<android.view.View> ordered = new ArrayList<>();
        for (int i = 0; i < order.size(); i++) {
            String id = order.get(i);

            HomeCustomCards.Card custom = customById.get(id);
            if (custom != null) {
                if (!hiddenCards.contains(id)) {
                    ordered.add(buildCustomCard(custom, linearParent));
                }
                continue;
            }

            Integer viewId = viewMap.get(id);
            if (viewId == null) continue;
            android.view.View view = linearParent.findViewById(viewId);
            if (view != null && view.getParent() == linearParent && !ordered.contains(view)) {
                view.setVisibility(View.VISIBLE);
                ordered.add(view);
            }
        }

        List<android.view.View> attached = new ArrayList<>();
        for (android.view.View card : ordered) {
            if (card.getParent() == linearParent) attached.add(card);
        }
        for (android.view.View card : attached) linearParent.removeView(card);
        for (android.view.View card : ordered) linearParent.addView(card);

        applyCardVisibility();
        // Les cartes personnalisées reçoivent le même fond (photo ou uni)
        // que les cartes de l'accueil.
        AppBackgrounds.applyScreen(binding.getRoot(),
                "com.fa.baiboly.ui.home.HomeFragment");
        linearParent.requestLayout();
        linearParent.invalidate();
    }

    /** Cartes de l'accueil masquées dans les paramètres. */
    private Set<String> hiddenCards = new HashSet<>();

    /** Une carte « Aina » n'est montrée qu'une fois sa date chargée. */
    private boolean ainaLoaded;

    /**
     * Pose la visibilité de chaque carte : masquée par l'utilisateur, ou
     * pas encore prête (mofonaina, aina), ou en doublon avec le mofonaina
     * pour « Vakiteny anio ».
     */
    private void applyCardVisibility() {
        if (binding == null) return;

        // Le mofonaina n'apparaît qu'une fois son contenu chargé.
        setCardShown(binding.cardMofonaina,
                currentMofonaina != null && !hiddenCards.contains("mofonaina"));
        setCardShown(binding.cardReading,
                !hiddenCards.contains("reading") && !readingDuplicatesMofonaina());
        setCardShown(binding.cardDictionary,
                !hiddenCards.contains("diksionera"));
        setCardShown(binding.cardPerikopa,
                !hiddenCards.contains("perikopa"));
        setCardShown(binding.cardHistory,
                !hiddenCards.contains("history"));
        setCardShown(binding.cardFavorites,
                !hiddenCards.contains("favorites"));
        setCardShown(binding.cardAina,
                ainaLoaded && !hiddenCards.contains("aina"));
    }

    private static void setCardShown(android.view.View card, boolean shown) {
        if (card != null) card.setVisibility(shown ? View.VISIBLE : View.GONE);
    }

    /** La carte « Vakiteny anio » fait doublon avec le verset du mofonaina. */
    private boolean readingDuplicatesMofonaina() {
        if (binding == null || currentMofonaina == null
                || currentMofonaina.getVerseOfDay() == null) {
            return false;
        }
        String verse = currentMofonaina.getVerseOfDay().toString().trim();
        String reading = binding.textHome.getText().toString().trim();
        return !verse.isEmpty() && verse.equals(reading);
    }

    /** Construit la vue d'une carte personnalisée de l'accueil. */
    private android.view.View buildCustomCard(HomeCustomCards.Card card,
                                              android.view.ViewGroup parent) {
        android.view.View view = getLayoutInflater()
                .inflate(R.layout.item_home_custom_card, parent, false);
        view.setTag(R.id.tag_home_custom, card.id);

        TextView type = view.findViewById(R.id.customCardType);
        TextView title = view.findViewById(R.id.customCardTitle);
        TextView body = view.findViewById(R.id.customCardBody);
        ImageView icon = view.findViewById(R.id.customCardIcon);

        type.setText(card.typeLabel());
        title.setText(card.title.trim().isEmpty() ? card.typeLabel() : card.title);

        switch (card.type) {
            case HomeCustomCards.TYPE_SONG:
                icon.setImageResource(R.drawable.ic_music_note);
                break;
            case HomeCustomCards.TYPE_FANEKENA:
                icon.setImageResource(R.drawable.ic_dashboard_black_24dp);
                break;
            case HomeCustomCards.TYPE_NOTE:
                icon.setImageResource(R.drawable.ic_text_format);
                break;
            default:
                icon.setImageResource(R.drawable.ic_bible);
                break;
        }

        // Andininy / hira / fanekena : la carte EST le contenu choisi, un
        // appui l'ouvre directement. Seule une naoty affiche un texte.
        String detail = card.content.trim();
        boolean showDetail = card.isNote()
                && !detail.isEmpty()
                && !detail.equals(card.title.trim());
        body.setText(detail);
        body.setVisibility(showDetail ? View.VISIBLE : View.GONE);

        view.setOnClickListener(v -> openCustomCard(card));
        return view;
    }

    /** Clic sur une carte personnalisée. */
    private void openCustomCard(HomeCustomCards.Card card) {
        switch (card.type) {
            case HomeCustomCards.TYPE_SONG:
                SongDetailActivity.open(requireContext(), card.content, card.title);
                animateForward();
                break;
            case HomeCustomCards.TYPE_FANEKENA:
                Intent fanekena = new Intent(requireContext(), FanekenaActivity.class);
                fanekena.putExtra("code", card.content);
                startActivity(fanekena);
                animateForward();
                break;
            case HomeCustomCards.TYPE_NOTE:
                new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                        .setTitle(card.title.trim().isEmpty() ? "Naoty" : card.title)
                        .setMessage(card.content)
                        .setPositiveButton(R.string.common_akatona, null)
                        .show();
                break;
            default:
                Intent verse = new Intent(requireContext(), VersesActivity.class);
                verse.putExtra("reading", card.content);
                startActivity(verse);
                animateForward();
                break;
        }
    }



    private void displayMofonaina(MofonainaData data) {
        if (data == null) return;

        // Mémorise ce qui est affiché
        currentMofonaina = data;

        // Affiche la carte
        binding.cardMofonaina.setVisibility(View.VISIBLE);

        binding.textMofonainaTitle.setText(data.getTitle());
        binding.textMofonainaSubTitle.setText(data.getDate());
        binding.mofonainaDetailsContainer.removeAllViews();

        String verseOfDayStr = null;

        // Lecture biblique 1
        if (data.getBibleReading1() != null) {
            String reading1 = data.getBibleReading1().toString();

            if (verseOfDayStr == null || !reading1.equals(verseOfDayStr)) {
                addPremiumRow(
                        binding.mofonainaDetailsContainer,
                        reading1,
                        R.drawable.menu_book,
                        v -> openHomeSession(
                                GROUP_MOFONAINA,
                                "verse",
                                reading1
                        )
                );
            }
        }

        // Verset du jour — surface verre un peu plus lumineuse
        if (data.getVerseOfDay() != null) {

            verseOfDayStr = data.getVerseOfDay().toString();

            View verseRow = getLayoutInflater().inflate(
                    R.layout.item_home_row,
                    binding.mofonainaDetailsContainer,
                    false
            );

            TextView verseTv = verseRow.findViewById(R.id.rowText);
            ImageView verseIcon = verseRow.findViewById(R.id.rowIcon);

            verseTv.setText(verseOfDayStr);
            verseTv.setTextSize(15);
            verseTv.setTypeface(null, Typeface.BOLD);

            int primaryColor = MaterialColors.getColor(
                    verseTv,
                    androidx.appcompat.R.attr.colorPrimary
            );

            verseTv.setTextColor(primaryColor);
            verseIcon.setImageResource(R.drawable.ic_bible);
            verseIcon.setImageTintList(
                    ColorStateList.valueOf(primaryColor)
            );

            GlassCardHelper.styleRow(verseRow, true);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );

            lp.setMargins(0, 0, 0, Math.round(10 * getResources().getDisplayMetrics().density));
            verseRow.setLayoutParams(lp);

            final String vRef = verseOfDayStr;

            verseRow.setOnClickListener(v ->
                    openHomeSession(
                            GROUP_MOFONAINA,
                            "verse",
                            vRef
                    )
            );

            binding.mofonainaDetailsContainer.addView(verseRow);
        }

        // Chant 1
        if (data.getSong1() != null) {

            String songName = data.getSong1().getCategory().toUpperCase()
                    + " " + data.getSong1().getNumber();

            addPremiumRow(
                    binding.mofonainaDetailsContainer,
                    songName,
                    R.drawable.ic_music_note,
                    v -> openHomeSession(
                            GROUP_MOFONAINA,
                            "song",
                            data.getSong1().getId()
                    )
            );
        }

        // Chant 2
        if (data.getSong2() != null) {

            String songName = data.getSong2().getCategory().toUpperCase()
                    + " " + data.getSong2().getNumber();

            addPremiumRow(
                    binding.mofonainaDetailsContainer,
                    songName,
                    R.drawable.ic_music_note,
                    v -> openHomeSession(
                            GROUP_MOFONAINA,
                            "song",
                            data.getSong2().getId()
                    )
            );
        }

        // Comparaison avec Vakiteny anio : la visibilité des cartes est
        // recalculée en tenant compte des cartes masquées.
        applyCardVisibility();
    }

    /**
     * Loads the local browsing history and displays it in the history container.
     * Songs are formatted with category and number to match the Mofonaina card style.
     */
    private void loadHistory(boolean alreadyShown) {
        final Context context = requireContext().getApplicationContext();

        homeExecutor.execute(() -> {
            final List<History> historyList = HomeCache.loadHistory(context);
            final String signature = HomeCache.historySignature(historyList);

            homeHandler.post(() -> {
                if (binding == null || !isAdded()) return;

                // Même historique qu'au dernier affichage : on ne re-rend pas
                // les lignes (elles sont déjà à l'écran).
                if (alreadyShown) {
                    HomeCache.Snapshot snapshot = HomeCache.peek();
                    if (snapshot != null && signature.equals(snapshot.historySignature)) {
                        return;
                    }
                }

                HomeCache.Snapshot snapshot = HomeCache.current();
                snapshot.history = historyList;
                snapshot.historySignature = signature;
                renderHistory(historyList);
            });
        });
    }

    /** Pose les lignes d'historique (traitement d'affichage uniquement). */
    private void renderHistory(List<History> historyList) {
        if (binding == null || !isAdded()) return;

        binding.historyContainer.removeAllViews();

        if (historyList == null || historyList.isEmpty()) {
            TextView empty = new TextView(requireContext());
            empty.setText(R.string.home_tsy_mbola_misy_novakiana);
            empty.setPadding(48, 24, 48, 24);
            binding.historyContainer.addView(empty);
            return;
        }

        List<History> shown = historyList;

        int displayed = 0;
        for (History history : shown) {
            if (displayed++ >= 5) break;

            int iconRes = R.drawable.history;
            String rawReading = history.getReading();
            String displayTitle = rawReading == null ? "" : rawReading;
            String historyType = history.getType();

            if ("baiboly".equals(historyType)) {
                iconRes = R.drawable.book_bookmark_svgrepo_com;
            } else if ("fihirana".equals(historyType)) {
                // Titre lisible directement : plus de lecture DB du chant.
                iconRes = R.drawable.ic_music_note;
                displayTitle = displayTitle.toUpperCase().replace("_", " ");
            } else if ("fanekena".equals(historyType)) {
                iconRes = R.drawable.ic_dashboard_black_24dp;
                String pretty = CodeAdapter.getDisplayName(rawReading);
                if (pretty != null) displayTitle = pretty;
            }

            final String reference = rawReading;
            addPremiumRow(binding.historyContainer, displayTitle, iconRes, v ->
                    openHomeSession(GROUP_HISTORY,
                            readerTypeOf(historyType), reference));
        }
    }

    // =========================================================
    // SESSION MAISON : tout ce qui est affiché sur les cartes
    // =========================================================

    /** Type lisible pour la session à partir d'un type d'historique. */
    private static String readerTypeOf(String historyType) {
        if ("fihirana".equals(historyType)) return "song";
        if ("fanekena".equals(historyType)) return "fanekena";
        return "verse";
    }

    /** Cartes d'accueil : chaque carte forme son propre groupe de lecture. */
    private static final String GROUP_MOFONAINA = "mofonaina";
    private static final String GROUP_READING = "reading";
    private static final String GROUP_PERIKOPA = "perikopa";
    private static final String GROUP_HISTORY = "history";

    /** Ajoute un item à la session (sans doublon type+référence). */
    private static void addSessionItem(List<ProgramSession.Item> session,
                                       Set<String> seen,
                                       String type, String reference,
                                       String title) {
        if (type == null || reference == null || reference.trim().isEmpty()) return;
        String ref = reference.trim();
        if (!seen.add(type + "|" + ref)) return;
        session.add(new ProgramSession.Item(type, ref,
                title != null && !title.isEmpty() ? title : ref));
    }

    /**
     * Session D'UNE SEULE carte d'accueil : seuls les éléments affichés
     * dans cette carte sont retournés (mofonaina, vakiteny anio, perikopa
     * ou hitory), dans l'ordre d'affichage.
     */
    private List<ProgramSession.Item> buildHomeSession(String group) {
        List<ProgramSession.Item> session = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        if (GROUP_MOFONAINA.equals(group)) {
            // Carte mofonaina : andininy du jour, vakiteny, hira 1 et 2
            MofonainaData m = currentMofonaina;
            if (m != null) {
                if (m.getVerseOfDay() != null) {
                    String v = m.getVerseOfDay().toString();
                    addSessionItem(session, seen, "verse", v, v);
                }
                if (m.getBibleReading1() != null) {
                    String r = m.getBibleReading1().toString();
                    addSessionItem(session, seen, "verse", r, r);
                }
                if (m.getSong1() != null) {
                    addSessionItem(session, seen, "song", m.getSong1().getId(),
                            m.getSong1().getCategory().toUpperCase() + " "
                                    + m.getSong1().getNumber());
                }
                if (m.getSong2() != null) {
                    addSessionItem(session, seen, "song", m.getSong2().getId(),
                            m.getSong2().getCategory().toUpperCase() + " "
                                    + m.getSong2().getNumber());
                }
            }

        } else if (GROUP_READING.equals(group)) {
            // Carte vakiteny anio : cette seule lecture
            String homeReading = binding.textHome.getText().toString().trim();
            addSessionItem(session, seen, "verse", homeReading, homeReading);

        } else if (GROUP_PERIKOPA.equals(group)) {
            // Carte perikopa : les lectures du jour (ou prochaine)
            for (String verse : todayPerikopaVerses()) {
                addSessionItem(session, seen, "verse", verse, verse);
            }

        } else if (GROUP_HISTORY.equals(group)) {
            // Carte hitory : les entrées novakiana
            HistoryService historyService = new HistoryService(requireContext());
            List<History> historyList = historyService.getHistoryPrev();
            if (historyList != null) {
                for (History h : historyList) {
                    String type = readerTypeOf(h.getType());
                    String title = h.getReading();
                    if ("song".equals(type) && h.getReading() != null) {
                        title = h.getReading().toUpperCase().replace("_", " ");
                    } else if ("fanekena".equals(type) && h.getReading() != null) {
                        title = CodeAdapter.getDisplayName(h.getReading());
                    }
                    addSessionItem(session, seen, type, h.getReading(), title);
                }
            }
        }

        return session;
    }

    /** Lectures de la perikopa du jour (ou de la prochaine), triées. */
    private List<String> todayPerikopaVerses() {
        try {
            PerikopaService service = new PerikopaService(requireContext());
            PerikopaDay day = service.getTodayPerikopa();
            if (day.getVerses() == null || day.getVerses().isEmpty()) {
                day = service.getNextPerikopa();
            }
            PerikopaDay sorted = service.sortPerikopa(day);
            List<String> verses = sorted.getVerses();
            return verses != null ? verses : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /** Position d'un élément dans la session (-1 si absent). */
    private static int sessionIndexOf(List<ProgramSession.Item> session,
                                      String type, String reference) {
        if (type == null || reference == null) return -1;
        String ref = reference.trim();
        for (int i = 0; i < session.size(); i++) {
            ProgramSession.Item it = session.get(i);
            if (it.type != null && it.type.equals(type)
                    && it.reference != null && ref.equals(it.reference)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Clic sur un élément d'accueil : ouvre la session DE SA CARTE,
     * ancrée sur cet élément. Seuls les éléments de cette carte-là sont
     * pris (ex. clic dans le mofonaina -> seulement le mofonaina), et le
     * swipe (dans les deux sens) fait découvrir les autres de la carte.
     */
    private void openHomeSession(String group, String type, String reference) {
        List<ProgramSession.Item> session = buildHomeSession(group);
        int anchor = sessionIndexOf(session, type, reference);

        if (anchor >= 0) {
            int runStart = ProgramSession.runStart(session, anchor);
            ProgramSession.openReader(requireContext(),
                    ProgramSession.encode(session), runStart, anchor - runStart);
            return;
        }

        // Élément introuvable dans la session (données pas encore chargées) :
        // ouverture directe comme avant
        openSingleItem(type, reference);
    }

    /** Ancien comportement : ouverture d'un seul élément, animée. */
    private void openSingleItem(String type, String reference) {
        if (reference == null || reference.trim().isEmpty()) return;
        switch (type == null ? "verse" : type) {
            case "song":
                SongDetailActivity.open(requireContext(), reference, "");
                animateForward();
                break;
            case "fanekena":
                Intent fintent = new Intent(requireContext(), FanekenaActivity.class);
                fintent.putExtra("code", reference);
                startActivity(fintent);
                animateForward();
                break;
            default:
                Intent intent = new Intent(requireContext(), VersesActivity.class);
                intent.putExtra("reading", reference);
                startActivity(intent);
                animateForward();
                break;
        }
    }

    private void animateForward() {
        if (getActivity() != null) {
            // Glissement horizontal opaque : le lecteur entre par la droite,
            // pas de fondu -> pas de flash du fond de fenêtre.
            getActivity().overridePendingTransition(
                    R.anim.slide_in_right, R.anim.slide_out_left);
        }
    }

    private void openAiWithTheme() {
        String theme = binding.lohahevitra.getText().toString();
        if (theme != null && !theme.trim().isEmpty()) {
            String question = "Hazavao ny lohahevitra an-dray: " + theme.trim();
            AiExplanationActivity.startWithQuestion(requireContext(), question);
        } else {
            AiExplanationActivity.startWithQuestion(requireContext(), "");
        }
    }

    // =========================================================
    // WIDGET PROMO
    // =========================================================

    private static final String PREFS_NAME = "app_settings";
    private static final String KEY_WIDGET_PROMO_DISMISSED = "widget_promo_dismissed";

    private void loadWidgetPromo() {
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        boolean dismissed = prefs.getBoolean(KEY_WIDGET_PROMO_DISMISSED, false);
        if (dismissed) return;

        // Affichée à partir de la 3e ouverture de l'application. Le compteur
        // est incrémenté une fois par lancement (MainActivity), pas à chaque
        // changement d'onglet.
        if (prefs.getInt(MainActivity.KEY_LAUNCH_COUNT, 0) < 3) return;

        // Inflate and add widget promo card
        View promoView = getLayoutInflater().inflate(R.layout.item_widget_promo, binding.getRoot(), false);

        // Find NestedScrollView inside LinearLayout root
        androidx.core.widget.NestedScrollView scrollView = null;
        android.view.ViewGroup rootGroup = (android.view.ViewGroup) binding.getRoot();
        for (int i = 0; i < rootGroup.getChildCount(); i++) {
            if (rootGroup.getChildAt(i) instanceof androidx.core.widget.NestedScrollView) {
                scrollView = (androidx.core.widget.NestedScrollView) rootGroup.getChildAt(i);
                break;
            }
        }
        if (scrollView == null) return;

        LinearLayout root = (LinearLayout) scrollView.getChildAt(0);
        root.addView(promoView, 1);

        // Dismiss button
        promoView.findViewById(R.id.btnDismissWidgetPromo).setOnClickListener(v -> {
            prefs.edit().putBoolean(KEY_WIDGET_PROMO_DISMISSED, true).apply();
            promoView.animate().alpha(0f).setDuration(200).withEndAction(() -> {
                root.removeView(promoView);
            }).start();
        });

        // Pin Mofonaina widget
        promoView.findViewById(R.id.btnPinMofonainaWidget).setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).pinWidgetByClass(MofonainaOfflineWidget.class);
            }
        });
    }
}

