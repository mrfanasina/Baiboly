package com.fa.baiboly.ui.home;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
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
import com.fa.baiboly.ui.common.FocusHighlighter;
import com.fa.baiboly.ui.common.GlassCardHelper;
import com.fa.baiboly.ui.common.RemoteUi;
import com.fa.baiboly.ui.common.UiUtils;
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

        // Tablette / Google TV : colonne centrée et navigation à la
        // télécommande. Sur téléphone, ces deux appels ne changent rien.
        applyResponsiveLayout();
        setupRemoteNavigation();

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
        // La grille est reconstruite avec la nouvelle vue : ses anciennes
        // colonnes ne doivent pas être réutilisées.
        columnsContainer = null;
        gridEnabled = false;
        gridColumns = 0;
        gridNeedsRebuild = false;
        gridCards.clear();
        gridVisibilitySignature = null;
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
            FocusHighlighter.attach(item);
            container.addView(item);
        }
    }

    /** Ancien réglage du fond de la carte « Tianao indrindra » : migré vers le
     *  réglage par carte, puis effacé pour que le retour au fond par défaut
     *  reste possible depuis les paramètres. */
    private void migrateLegacyFavoritesCardBackground() {
        Context context = requireContext();
        if (AppBackgrounds.getCardBackground(context, "favorites") != 0) return;
        SharedPreferences prefs = context.getSharedPreferences(
                FavoritesActivity.PREFS_NAME, Context.MODE_PRIVATE);
        int legacy = prefs.getInt(FavoritesActivity.KEY_FAVORITES_CARD_BG, 0);
        if (legacy > 0) {
            AppBackgrounds.setCardBackground(context, "favorites", legacy);
            prefs.edit().remove(FavoritesActivity.KEY_FAVORITES_CARD_BG).apply();
        }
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
        FocusHighlighter.attach(row);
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
        // Réglage : ne montrer la perikopa que les jours où elle existe.
        final boolean onlyWhenAvailable = requireContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(SettingsFragment.KEY_PERIKOPA_ONLY_WHEN_AVAILABLE, false);

        // Carte déjà posée depuis le dernier passage (données du jour). Avec
        // le réglage « jours disponibles », on relit : il a pu changer.
        if (alreadyShown && !onlyWhenAvailable) {
            HomeCache.Snapshot snapshot = HomeCache.peek();
            if (snapshot != null && snapshot.perikopa != null) return;
        }

        final Context context = requireContext().getApplicationContext();

        homeExecutor.execute(() -> {
            // null : pas de perikopa aujourd'hui et réglage « jours
            // disponibles » → la carte n'est pas affichée.
            final HomeCache.PerikopaData data = HomeCache.loadPerikopa(context);

            homeHandler.post(() -> {
                if (binding == null || !isAdded()) return;

                HomeCache.Snapshot snapshot = HomeCache.current();
                snapshot.perikopaAvailable = data != null;
                if (data != null) {
                    snapshot.perikopa = data;
                    renderPerikopa(data);
                }
                applyCardVisibility();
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

        if (verses == null || verses.isEmpty()) return;

        // 3 catégories fixes, toujours dans cet ordre :
        // Testamenta Taloha, Filazantsara, Epistily.
        final String[] labels = {
                getString(R.string.perikopa_cat_testamenta_taloha),
                getString(R.string.perikopa_cat_filazantsara),
                getString(R.string.perikopa_cat_epistily)
        };
        List<List<String>> groups = new ArrayList<>();
        for (int i = 0; i < 3; i++) groups.add(new ArrayList<>());
        List<String> others = new ArrayList<>();

        for (String verse : verses) {
            if (verse == null || verse.trim().isEmpty()) continue;
            int cat = perikopaCategory(verse);
            if (cat < 0 || cat > 2) others.add(verse);
            else groups.get(cat).add(verse);
        }

        for (int i = 0; i < 3; i++) {
            List<String> group = groups.get(i);
            if (group.isEmpty()) continue;
            addPerikopaCategoryHeader(binding.perikopaContainer, labels[i], data.color);
            for (String verse : group) {
                addPerikopaRow(binding.perikopaContainer, verse, data.color,
                        v -> openHomeSession(GROUP_PERIKOPA, "verse", verse));
            }
        }
        for (String verse : others) {
            addPerikopaRow(binding.perikopaContainer, verse, data.color,
                    v -> openHomeSession(GROUP_PERIKOPA, "verse", verse));
        }
    }

    /** Catégorie d'une lecture : 0 Testamenta Taloha, 1 Filazantsara,
     *  2 Epistily (reste du NT), -1 si la référence est illisible. */
    private static int perikopaCategory(String verse) {
        com.fa.baiboly.data.parser.BibleRefParser.ParsedRef ref =
                com.fa.baiboly.data.parser.BibleRefParser.parse(verse);
        if (ref == null) return -1;
        int book = ref.bookNumber;
        if (book <= 39) return 0;
        if (book <= 43) return 1;
        return 2;
    }

    /** Petit titre de catégorie au-dessus d'un groupe de lectures. */
    private void addPerikopaCategoryHeader(ViewGroup container, String label, int seasonColor) {
        TextView header = new TextView(requireContext());
        header.setText(label.toUpperCase());
        header.setTextSize(11f);
        header.setTypeface(null, Typeface.BOLD);
        header.setLetterSpacing(0.08f);
        header.setTextColor(seasonColor);
        int top = Math.round(6 * getResources().getDisplayMetrics().density);
        int bottom = Math.round(4 * getResources().getDisplayMetrics().density);
        header.setPadding(0, top, 0, bottom);
        container.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
        FocusHighlighter.attach(row);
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
        migrateLegacyFavoritesCardBackground();

        // Map preference keys to view IDs
        Map<String, Integer> viewMap = new HashMap<>();
        viewMap.put("mofonaina", R.id.cardMofonaina);
        viewMap.put("reading", R.id.cardReading);
        viewMap.put("diksionera", R.id.cardDictionary);
        viewMap.put("aina", R.id.cardAina);
        viewMap.put("perikopa", R.id.cardPerikopa);
        viewMap.put("history", R.id.cardHistory);
        viewMap.put("favorites", R.id.cardFavorites);

        // Conteneur des cartes (identifié directement : la structure autour
        // peut varier selon la taille d'écran).
        android.widget.LinearLayout linearParent = binding.homeCards;

        if (linearParent == null) return;

        // Tablette / TV : les cartes vont dans une grille ; sur téléphone
        // elles restent empilées verticalement comme avant.
        ensureColumns();
        final boolean grid = gridEnabled;

        // Les cartes personnalisées sont reconstruites à chaque passage :
        // on retire les anciennes (la grille est de toute façon reposée
        // entièrement, voir gridNeedsRebuild).
        removeCustomCardViews(linearParent);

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
            android.view.View view = binding.getRoot().findViewById(viewId);
            if (view != null && view != linearParent && !ordered.contains(view)) {
                view.setVisibility(View.VISIBLE);
                ordered.add(view);
            }
        }

        // Détache les cartes déjà posées (pile ou colonnes) avant de les
        // reposer dans l'ordre : addView refuse un enfant déjà attaché.
        for (android.view.View card : ordered) {
            if (card.getParent() instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) card.getParent()).removeView(card);
            }
        }

        if (grid) {
            // Grille de petites cartes : le placement réel est fait après le
            // calcul de visibilité (applyCardVisibility), pour qu'une carte
            // masquée ne décale pas l'ordre des cartes visibles.
            gridCards.clear();
            gridCards.addAll(ordered);
            gridVisibilitySignature = null;
            gridNeedsRebuild = true;
            for (android.view.View card : ordered) styleCardForLargeScreen(card);
        } else {
            for (android.view.View card : ordered) linearParent.addView(card);
        }

        applyCardVisibility();
        // Les cartes personnalisées reçoivent le même fond (photo ou uni)
        // que les cartes de l'accueil.
        AppBackgrounds.applyScreen(binding.getRoot(),
                "com.fa.baiboly.ui.home.HomeFragment");
        linearParent.requestLayout();
        linearParent.invalidate();
    }

    // =========================================================
    // GRAND ÉCRAN : GRILLE DE PETITES CARTES
    // =========================================================

    /** Vrai quand les cartes de l'accueil sont disposées en grille. */
    private boolean gridEnabled;

    /** Nombre de colonnes de la grille en cours. */
    private int gridColumns;

    /** Force la repose complète de la grille (ordre ou cartes changés). */
    private boolean gridNeedsRebuild;

    /** Conteneur de la grille (rangées empilées), null sur téléphone. */
    private LinearLayout columnsContainer;

    /**
     * Nombre de colonnes de l'accueil sur grand écran : 0 sur téléphone,
     * sinon à peu près une colonne de 400dp de large (2 à 4). Plus de
     * colonnes = des cartes plus petites, qu'on lit d'un seul regard.
     */
    private int gridColumnCount() {
        Context context = getContext();
        if (context == null || !RemoteUi.isWide(context)) return 0;

        int width = RemoteUi.screenWidthDp(context);
        if (width < 700) return 0;
        return Math.max(2, Math.min(4, Math.round(width / 400f)));
    }

    /** Grand écran : cartes un peu plus arrondies, relief léger. */
    private void styleCardForLargeScreen(android.view.View card) {
        if (!(card instanceof com.google.android.material.card.MaterialCardView)) return;
        com.google.android.material.card.MaterialCardView materialCard =
                (com.google.android.material.card.MaterialCardView) card;
        materialCard.setRadius(UiUtils.dp(requireContext(), 18f));
        materialCard.setCardElevation(UiUtils.dp(requireContext(), 2f));
    }

    /**
     * Construit une seule fois le conteneur horizontal et ses colonnes. Il est
     * ajouté sous l'en-tête (titre du jour) ; la promo widget peut s'intercaler
     * entre les deux.
     */
    private void ensureColumns() {
        if (binding == null) return;

        final int count = gridColumnCount();
        if (count == 0) {
            gridEnabled = false;
            columnsContainer = null;
            return;
        }
        if (gridEnabled && columnsContainer != null
                && columnsContainer.getParent() == binding.homeCards
                && gridColumns == count) {
            return;
        }

        // Le nombre de colonnes a changé : on repart d'un conteneur neuf.
        if (columnsContainer != null
                && columnsContainer.getParent() instanceof ViewGroup) {
            ((ViewGroup) columnsContainer.getParent()).removeView(columnsContainer);
        }
        columnsContainer = null;

        gridEnabled = true;
        gridColumns = count;

        // Conteneur vertical : il empile les rangées (une rangée de colonnes,
        // ou une carte pleine largeur comme le Mofonaina).
        columnsContainer = new LinearLayout(requireContext());
        columnsContainer.setId(View.generateViewId());
        columnsContainer.setOrientation(LinearLayout.VERTICAL);
        columnsContainer.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FocusHighlighter.allowOverflow(columnsContainer);

        binding.homeCards.addView(columnsContainer);
    }

    /** Retire les cartes personnalisées déjà posées dans un conteneur. */
    private static void removeCustomCardViews(ViewGroup container) {
        for (int i = container.getChildCount() - 1; i >= 0; i--) {
            View child = container.getChildAt(i);
            if (child.getTag(R.id.tag_home_custom) != null) container.removeView(child);
        }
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

        // Télécommande : si la carte qui avait le focus vient d'être masquée
        // (doublon mofonaina, carte chargée plus tard…), on repose le focus
        // sur la première carte visible pour ne pas le perdre.
        final boolean hadFocus = binding.getRoot().findFocus() != null;

        // Le mofonaina n'apparaît qu'une fois son contenu chargé.
        setCardShown(binding.cardMofonaina,
                currentMofonaina != null && !hiddenCards.contains("mofonaina"));
        setCardShown(binding.cardReading,
                !hiddenCards.contains("reading") && !readingDuplicatesMofonaina());
        setCardShown(binding.cardDictionary,
                !hiddenCards.contains("diksionera"));
        // Perikopa : masquée seulement si le réglage demande de ne l'afficher
        // que les jours où elle existe (et qu'aucune lecture n'est chargée).
        HomeCache.Snapshot perikopaSnapshot = HomeCache.peek();
        setCardShown(binding.cardPerikopa,
                (perikopaSnapshot == null || perikopaSnapshot.perikopaAvailable)
                        && !hiddenCards.contains("perikopa"));
        setCardShown(binding.cardHistory,
                !hiddenCards.contains("history"));
        setCardShown(binding.cardFavorites,
                !hiddenCards.contains("favorites"));
        setCardShown(binding.cardAina,
                ainaLoaded && !hiddenCards.contains("aina"));

        if (hadFocus && binding.getRoot().findFocus() == null
                && RemoteUi.usesFocusNavigation(requireContext())) {
            View first = firstFocusableCard();
            if (first != null) first.requestFocus();
        }

        // Grand écran : la grille est reposée quand l'ensemble des cartes
        // visibles change (mofonaina chargé, doublon masqué, aina prêt…).
        reflowGridIfNeeded();
    }

    /** Cartes de l'accueil dans l'ordre choisi (grille grand écran). */
    private final List<View> gridCards = new ArrayList<>();

    /** Ensemble de visibilités au dernier placement en colonnes. */
    private String gridVisibilitySignature;

    /**
     * Repose la grille seulement si la liste des cartes visibles a changé :
     * évite de déplacer les vues à chaque rafraîchissement de données.
     */
    private void reflowGridIfNeeded() {
        if (binding == null || !gridEnabled || columnsContainer == null) return;
        if (gridCards.isEmpty()) return;

        StringBuilder signature = new StringBuilder(gridCards.size());
        for (View card : gridCards) {
            signature.append(card.getVisibility() == View.VISIBLE ? '1' : '0');
        }
        String value = signature.toString();
        if (!gridNeedsRebuild && value.equals(gridVisibilitySignature)) return;
        gridVisibilitySignature = value;
        gridNeedsRebuild = false;
        placeCardsInGrid();
    }

    /** Cartes empilées au maximum dans une colonne à côté du Mofonaina. */
    private static final int SIDE_STACK_LIMIT = 2;

    /**
     * Repose la grille dans l'ordre choisi : des rangées de colonnes de même
     * largeur. La carte Mofonaina vaut exactement deux colonnes — jamais
     * trois, et jamais toute la largeur quand la grille en compte davantage.
     * La ou les colonnes restantes de sa rangée empilent les cartes suivantes
     * (le petit dictionnaire vient ainsi sous le Vakiteny anio) au lieu de
     * laisser un grand vide à côté de la carte. Une carte masquée ne décale
     * pas les cartes visibles.
     */
    private void placeCardsInGrid() {
        if (binding == null || columnsContainer == null || gridCards.isEmpty()) return;

        View focused = binding.getRoot().findFocus();

        // Toute la grille est reconstruite : on détache d'abord les cartes.
        columnsContainer.removeAllViews();
        for (View card : gridCards) {
            if (card.getParent() instanceof ViewGroup) {
                ((ViewGroup) card.getParent()).removeView(card);
            }
        }

        final int count = gridColumns;
        if (count == 0) return;

        final int gap = requireContext().getResources()
                .getDimensionPixelSize(R.dimen.home_card_gap);

        final List<View> visible = new ArrayList<>();
        for (View card : gridCards) {
            if (card.getVisibility() == View.VISIBLE) visible.add(card);
        }

        int index = 0;
        while (index < visible.size()) {

            // Mofonaina : deux colonnes, les autres cartes à côté.
            if (isSpanningCard(visible.get(index))) {
                index = addSpanningRow(visible, index, count, gap);
                continue;
            }

            // Rangée de cartes normales : une carte par colonne.
            LinearLayout row = newGridViewRow();
            int used = 0;
            while (index < visible.size() && used < count
                    && !isSpanningCard(visible.get(index))) {
                addGridCell(row, visible.get(index), 1f, used == 0, gap);
                used++;
                index++;
            }
            addGridRowSpacers(row, used, count, gap);
            columnsContainer.addView(row);
        }

        // Le déplacement a pu faire perdre le focus télécommande.
        if (focused != null && !focused.hasFocus()) focused.requestFocus();
    }

    /**
     * Rangée du Mofonaina : la carte prend deux colonnes, et les colonnes
     * restantes empilent les cartes suivantes (deux au plus par colonne) pour
     * remplir la hauteur de la carte au lieu de laisser un vide. Renvoie
     * l'index de la première carte non utilisée.
     */
    private int addSpanningRow(List<View> visible, int index, int count, int gap) {
        final int span = Math.min(2, count);
        final int sideColumns = count - span;

        LinearLayout row = newGridViewRow();
        addGridCell(row, visible.get(index), span, true, gap);
        index++;

        List<LinearLayout> columns = new ArrayList<>();
        for (int c = 0; c < sideColumns; c++) {
            LinearLayout column = new LinearLayout(requireContext());
            column.setId(View.generateViewId());
            column.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMarginStart(gap);
            column.setLayoutParams(lp);
            FocusHighlighter.allowOverflow(column);
            columns.add(column);
            row.addView(column);
        }

        if (sideColumns > 0) {
            int slot = 0;
            int stacked = 0;
            while (index < visible.size()
                    && stacked < sideColumns * SIDE_STACK_LIMIT) {
                View next = visible.get(index);
                if (isSpanningCard(next)) break;
                addStackedCell(columns.get(slot % sideColumns), next, gap);
                slot++;
                stacked++;
                index++;
            }
        }

        columnsContainer.addView(row);
        return index;
    }

    /** Cellule d'une rangée horizontale : largeur en « poids ». */
    private void addGridCell(LinearLayout row, View card, float weight,
                            boolean first, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.setMarginStart(first ? 0 : gap);
        lp.bottomMargin = gap;
        card.setLayoutParams(lp);
        row.addView(card);
    }

    /** Carte empilée dans une colonne : toute la largeur de la colonne. */
    private void addStackedCell(LinearLayout column, View card, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = gap;
        card.setLayoutParams(lp);
        column.addView(card);
    }

    /** Rangée horizontale qui reçoit des cellules de une ou deux colonnes. */
    private LinearLayout newGridViewRow() {
        LinearLayout row = new LinearLayout(requireContext());
        row.setId(View.generateViewId());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        FocusHighlighter.allowOverflow(row);
        return row;
    }

    /**
     * Comble les emplacements non utilisés de la rangée : sans eux, les
     * dernières cartes s'élargiraient et les colonnes n'auraient plus la même
     * largeur d'une rangée à l'autre.
     */
    private void addGridRowSpacers(LinearLayout row, int used, int count, int gap) {
        for (int slot = used; slot < count; slot++) {
            View spacer = new View(requireContext());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 0, 1f);
            lp.setMarginStart(row.getChildCount() == 0 ? 0 : gap);
            row.addView(spacer, lp);
        }
    }

    /** Carte qui vaut deux emplacements de la grille (jamais plus). */
    private boolean isSpanningCard(View card) {
        return card != null && card.getId() == R.id.cardMofonaina;
    }

    private static void setCardShown(android.view.View card, boolean shown) {
        if (card != null) card.setVisibility(shown ? View.VISIBLE : View.GONE);
    }

    /** La carte « Vakiteny anio » fait doublon avec le verset du mofonaina. */
    private boolean readingDuplicatesMofonaina() {
        // Par défaut la carte reste toujours affichée : masquer le doublon est
        // un choix explicite des paramètres.
        boolean hideDuplicates = requireContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(SettingsFragment.KEY_HIDE_DUPLICATE_READING, false);
        if (!hideDuplicates) return false;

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
        FocusHighlighter.attach(view);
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



    /**
     * Vrai quand la carte Mofonaina doit poser ses lignes sur deux colonnes :
     * paysage, tablette ou télé. En portrait sur téléphone, la pile d'origine
     * est conservée.
     */
    private boolean useTwoColumnsForMofonaina() {
        if (RemoteUi.isWide(requireContext())) return true;
        return getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
    }

    /** Une colonne de la carte Mofonaina : largeur partagée, hauteur libre. */
    private LinearLayout newMofonainaColumn(int startMargin) {
        LinearLayout column = new LinearLayout(requireContext());
        column.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(startMargin);
        column.setLayoutParams(lp);
        FocusHighlighter.allowOverflow(column);
        return column;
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

        // Paysage / tablette / TV : deux colonnes de lignes — le verset puis le
        // chant 1 à gauche, la lecture biblique puis le chant 2 à droite.
        final ViewGroup leftColumn;
        final ViewGroup rightColumn;
        if (useTwoColumnsForMofonaina()) {
            LinearLayout rowContainer = new LinearLayout(requireContext());
            rowContainer.setOrientation(LinearLayout.HORIZONTAL);
            rowContainer.setBaselineAligned(false);
            rowContainer.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            FocusHighlighter.allowOverflow(rowContainer);

            final int gap = getResources()
                    .getDimensionPixelSize(R.dimen.home_card_gap);
            LinearLayout left = newMofonainaColumn(0);
            LinearLayout right = newMofonainaColumn(gap);
            rowContainer.addView(left);
            rowContainer.addView(right);
            binding.mofonainaDetailsContainer.addView(rowContainer);
            leftColumn = left;
            rightColumn = right;
        } else {
            leftColumn = binding.mofonainaDetailsContainer;
            rightColumn = binding.mofonainaDetailsContainer;
        }

        String verseOfDayStr = null;

        // Lecture biblique 1
        if (data.getBibleReading1() != null) {
            String reading1 = data.getBibleReading1().toString();

            if (verseOfDayStr == null || !reading1.equals(verseOfDayStr)) {
                addPremiumRow(
                        rightColumn,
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
                    leftColumn,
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

            leftColumn.addView(verseRow);
        }

        // Chant 1
        if (data.getSong1() != null) {

            String songName = data.getSong1().getCategory().toUpperCase()
                    + " " + data.getSong1().getNumber();

            addPremiumRow(
                    leftColumn,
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
                    rightColumn,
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

        // Télécommande : les deux boutons de la promo sont atteignables.
        FocusHighlighter.attach(promoView.findViewById(R.id.btnDismissWidgetPromo));
        FocusHighlighter.attach(promoView.findViewById(R.id.btnPinMofonainaWidget));
    }

    // =========================================================
    // TABLETTE / GOOGLE TV : MISE EN PAGE ET FOCUS À LA TÉLÉCOMMANDE
    // =========================================================

    /**
     * Tablette / TV : la colonne de cartes est plafonnée en largeur puis
     * centrée, pour garder des lignes de texte lisibles sur un grand écran.
     * Sur téléphone la largeur maximale est immense : le calcul ne retire
     * rien et le rendu d'origine est conservé à l'identique.
     */
    private void applyResponsiveLayout() {
        if (binding == null) return;

        final int maxWidth = (int) requireContext().getResources()
                .getDimension(R.dimen.home_content_max_width);

        // La colonne de cartes ne dépasse pas la largeur maximale : les marges
        // absorbent le reste (aucun effet sur téléphone).
        RemoteUi.capContent(binding.homeScroll, binding.homeCards, maxWidth);
    }

    /**
     * Télécommande / clavier : anneau de focus sur chaque carte, chaque ligne
     * et chaque bouton de l'accueil. Sur un téléphone, rien n'est appliqué.
     */
    private void setupRemoteNavigation() {
        if (binding == null) return;

        Context context = requireContext();
        if (!RemoteUi.usesFocusNavigation(context)) return;

        // Cartes cliquables (les cartes « historique » et « favoris » sont des
        // conteneurs : ce sont leurs lignes qui prennent le focus).
        int[] cards = {R.id.cardMofonaina, R.id.cardReading, R.id.cardDictionary,
                R.id.cardAina, R.id.cardPerikopa};
        for (int id : cards) {
            FocusHighlighter.attach(binding.getRoot().findViewById(id));
        }

        FocusHighlighter.attach(binding.btnShuffleWord);
        FocusHighlighter.attach(binding.btnMofonainaPreviewVoirTout);
        FocusHighlighter.attach(binding.btnMofonainaVoirTout);
        FocusHighlighter.attach(binding.btnPerikopaVoirTout);
        FocusHighlighter.attach(binding.btnVoirToutHistorique);
        FocusHighlighter.attach(binding.btnFavoritesSeeAll);

        // Sur TV, aucune vue n'a le focus au démarrage : la première pression
        // sur la télécommande doit déjà agir sur une carte.
        if (RemoteUi.isTelevision(context)) requestInitialFocus();
    }

    /** Pose le focus sur la première carte visible (après le chargement). */
    private void requestInitialFocus() {
        if (binding == null) return;
        binding.getRoot().postDelayed(() -> {
            if (binding == null || !isAdded()) return;
            if (binding.getRoot().findFocus() != null) return;
            View first = firstFocusableCard();
            if (first != null) first.requestFocus();
        }, 350);
    }

    /** Première carte visible de la colonne (ordre choisi par l'utilisateur). */
    private View firstFocusableCard() {
        if (binding == null || binding.homeCards == null) return null;
        for (int i = 0; i < binding.homeCards.getChildCount(); i++) {
            View found = findFocusable(binding.homeCards.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    /** Premier descendant visible qui peut recevoir le focus. */
    private static View findFocusable(View view) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (view.isFocusable() && view.isEnabled()) return view;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findFocusable(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }
}

