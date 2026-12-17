package com.fa.baiboly;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.ScrollView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.fa.baiboly.ui.common.UiUtils;
import com.fa.baiboly.data.CardOrderAdapter;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.HomeCustomCards;
import com.fa.baiboly.ui.fandaharana.BiblePickerSheet;
import com.fa.baiboly.ui.fandaharana.FanekenaPickerSheet;
import com.fa.baiboly.ui.fandaharana.SongPickerSheet;
import com.fa.baiboly.data.ai.AiPreferencesService;
import com.fa.baiboly.databinding.FragmentSettingsBinding;
import com.fa.baiboly.ui.common.AppBackgrounds;
import com.fa.baiboly.ui.common.ChristmasMode;
import com.fa.baiboly.ui.common.EdgeBars;
import com.fa.baiboly.widgets.MofonainaOfflineWidget;
import com.fa.baiboly.widgets.MofonainaOnlineWidget;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;

/**
 * Fragment for settings with real-time saving and instant UI updates.
 *
 * La taille du texte et la justification sont enregistrées immédiatement,
 * puis l'écran hôte (s'il implémente {@link TextSettingsListener}) est
 * prévenu pour rafraîchir son propre contenu — le fragment ne mute jamais
 * l'arbre de vues de son hôte ni des autres écrans.
 */
public class SettingsFragment extends Fragment {

    private FragmentSettingsBinding binding;
    private SharedPreferences preferences;

    private static final String PREFS_NAME = "app_settings";

    // Keys
    public static final String KEY_THEME = "theme_mode";
    public static final String KEY_TEXT_SIZE = "text_size";
    public static final String KEY_JUSTIFICATION = "justification_mode";
    public static final String KEY_HOME_CARD_ORDER = "home_card_order";
    /** "Un verset par ligne" dans le lecteur (voir VerseTextRenderer). */
    public static final String KEY_VERSE_PER_LINE = "verse_per_line";

    /** Masquer « Vakiteny anio » quand c'est le même verset que le Mofonaina. */
    public static final String KEY_HIDE_DUPLICATE_READING = "hide_duplicate_reading";

    /** Perikopa : seulement les jours où elle existe (sinon, la prochaine). */
    public static final String KEY_PERIKOPA_ONLY_WHEN_AVAILABLE = "perikopa_only_when_available";

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container,
                             Bundle savedInstanceState) {
        binding = FragmentSettingsBinding.inflate(inflater, container, false);
        preferences = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Back navigation
        binding.toolbar.setNavigationOnClickListener(v -> {
            if (getActivity() != null) getActivity().onBackPressed();
        });
        setupToolbarLayout();

        loadAndApplySettings();
        setupHomeBackground();
        setupTabBackgrounds();
        setupCardStyle();
        setupChristmas();
        setupThemeChanger();
        setupColors();
        setupTextSizeRealTime();
        setupJustificationRealTime();
        setupVersePerLine();
        setupHomeReadingOptions();
        setupCardOrder();
        setupWidgetButtons();
        setupAiSettingsEntry();
    }

    /**
     * Barre du haut translucide : le contenu défile dessous.
     *
     * Une seule barre, celle du fragment (titre « Fikirakirana » + flèche
     * retour) : elle remplace celle de l'écran hôte au lieu de s'y empiler.
     */
    private void setupToolbarLayout() {
        int pad = UiUtils.dpRound(requireContext(), 16);

        if (getActivity() instanceof MainActivity) {
            // Hôte plein écran (contenu sous la barre d'état) : la barre prend
            // la hauteur de la barre d'état, et l'hôte a déjà décalé le
            // défilement sous sa propre barre.
            binding.toolbar.setPadding(0, statusBarTopPx(), 0, 0);
            binding.settingsContent.setPadding(pad, pad, pad, pad);
            return;
        }

        int padTop = pad + EdgeBars.actionBarSizePx(requireContext());
        binding.settingsContent.setPadding(pad, padTop, pad, pad);
    }

    /** Hauteur de la barre d'état, 0 si elle n'est pas encore connue. */
    private int statusBarTopPx() {
        View view = getView();
        if (view == null) return 0;
        androidx.core.view.WindowInsetsCompat insets =
                androidx.core.view.ViewCompat.getRootWindowInsets(view);
        return insets == null ? 0
                : insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()).top;
    }

    // =========================
    // FOND DE L'ACCUEIL
    // =========================
    private void setupHomeBackground() {
        updateHomeBackgroundPreview();
        binding.rowHomeBackground.setOnClickListener(v -> showHomeBackgroundPicker());
    }

    private void updateHomeBackgroundPreview() {
        if (binding == null) return;
        binding.imgHomeBackgroundPreview.setImageResource(
                AppBackgrounds.getHomeBackground(requireContext()));
    }

    /** Grille de vignettes : le choix est enregistré et l'accueil se met à jour au retour. */
    private void showHomeBackgroundPicker() {
        Context context = requireContext();
        int[] choices = AppBackgrounds.getHomeBackgroundChoices();
        int current = AppBackgrounds.getHomeBackground(context);

        GridLayout grid = new GridLayout(context);
        grid.setColumnCount(3);
        int pad = UiUtils.dpRound(requireContext(), 8);
        grid.setPadding(pad, pad, pad, pad);
        int cell = UiUtils.dpRound(requireContext(), 92);
        int gap = UiUtils.dpRound(requireContext(), 6);

        ScrollView scroll = new ScrollView(context);
        scroll.addView(grid);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.settings_fon_ny_fandraisana)
                .setView(scroll)
                .setNegativeButton(R.string.common_akatona, null)
                .create();

        for (int resId : choices) {
            ImageView thumb = new ImageView(context);
            thumb.setImageResource(resId);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setContentDescription("Sary");
            thumb.setAlpha(resId == current ? 1f : 0.6f);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cell;
            lp.height = cell;
            lp.setMargins(gap, gap, gap, gap);
            grid.addView(thumb, lp);
            thumb.setOnClickListener(v -> {
                AppBackgrounds.setHomeBackground(context, resId);
                updateHomeBackgroundPreview();
                dialog.dismiss();
            });
        }

        dialog.show();
    }

    // =========================
    // FONDS DES ONGLETS PRINCIPAUX (BAIBOLY, FIHIRANA, FANEKENA)
    // =========================
    private void setupTabBackgrounds() {
        updateTabBackgroundPreviews();
        binding.rowTabBackgroundBaiboly.setOnClickListener(v ->
                showScreenBackgroundPicker(AppBackgrounds.SCREEN_BAIBOLY));
        binding.rowTabBackgroundFihirana.setOnClickListener(v ->
                showScreenBackgroundPicker(AppBackgrounds.SCREEN_FIHIRANA));
        binding.rowTabBackgroundFanekena.setOnClickListener(v ->
                showScreenBackgroundPicker(AppBackgrounds.SCREEN_FANEKENA));
    }

    private void updateTabBackgroundPreviews() {
        if (binding == null) return;
        Context context = requireContext();
        binding.imgTabBackgroundBaiboly.setImageResource(
                AppBackgrounds.getScreenBackground(context, AppBackgrounds.SCREEN_BAIBOLY));
        binding.imgTabBackgroundFihirana.setImageResource(
                AppBackgrounds.getScreenBackground(context, AppBackgrounds.SCREEN_FIHIRANA));
        binding.imgTabBackgroundFanekena.setImageResource(
                AppBackgrounds.getScreenBackground(context, AppBackgrounds.SCREEN_FANEKENA));
    }

    private void showScreenBackgroundPicker(String screenKey) {
        int current = AppBackgrounds.getScreenBackground(requireContext(), screenKey);
        showPhotoPicker(getString(R.string.settings_fon_ny_onglets), current, true, resId -> {
            AppBackgrounds.setScreenBackground(requireContext(), screenKey, resId);
            updateTabBackgroundPreviews();
        });
    }

    /** Grille de vignettes : photos de fond + entrée « Ara-dalàna » si demandé. */
    private interface PhotoPickedListener {
        void onPhotoPicked(int resId);
    }

    private void showPhotoPicker(String title, int current, boolean allowDefault,
                                 PhotoPickedListener listener) {
        Context context = requireContext();
        int[] choices = AppBackgrounds.getHomeBackgroundChoices();

        GridLayout grid = new GridLayout(context);
        grid.setColumnCount(3);
        int pad = UiUtils.dpRound(context, 8);
        grid.setPadding(pad, pad, pad, pad);
        int cell = UiUtils.dpRound(context, 92);
        int gap = UiUtils.dpRound(context, 6);

        ScrollView scroll = new ScrollView(context);
        scroll.addView(grid);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(scroll)
                .setNegativeButton(R.string.common_akatona, null)
                .create();

        if (allowDefault) {
            android.widget.TextView defaultCell = new android.widget.TextView(context);
            defaultCell.setText(R.string.settings_karatra_fon_default);
            defaultCell.setGravity(android.view.Gravity.CENTER);
            defaultCell.setTextSize(13);
            defaultCell.setTextColor(ContextCompat.getColor(context, R.color.blue));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cell;
            lp.height = cell;
            lp.setMargins(gap, gap, gap, gap);
            grid.addView(defaultCell, lp);
            defaultCell.setOnClickListener(v -> {
                listener.onPhotoPicked(0);
                dialog.dismiss();
            });
        }

        for (int resId : choices) {
            ImageView thumb = new ImageView(context);
            thumb.setImageResource(resId);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setContentDescription("Sary");
            thumb.setAlpha(resId == current ? 1f : 0.6f);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cell;
            lp.height = cell;
            lp.setMargins(gap, gap, gap, gap);
            grid.addView(thumb, lp);
            thumb.setOnClickListener(v -> {
                listener.onPhotoPicked(resId);
                dialog.dismiss();
            });
        }

        dialog.show();
    }

    // =========================
    // STYLE DES CARTES (SARY / FOND UNI)
    // =========================
    private void setupCardStyle() {
        updateCardStyleSummary();
        binding.rowCardStyle.setOnClickListener(v -> showCardStylePicker());
    }

    private void updateCardStyleSummary() {
        if (binding == null) return;
        boolean solid = AppBackgrounds.CARD_STYLE_SOLID.equals(
                AppBackgrounds.getCardBackgroundStyle(requireContext()));
        binding.txtCardStyleSummary.setText(solid
                ? "Mainty na fotsy"
                : "Sary");
    }

    /** Choix entre la photo des cartes et un fond uni noir/blanc. */
    private void showCardStylePicker() {
        Context context = requireContext();
        final String[] values = {
                AppBackgrounds.CARD_STYLE_IMAGE,
                AppBackgrounds.CARD_STYLE_SOLID
        };
        final String[] labels = {
                "Sary",
                "Mainty na fotsy"
        };
        int checked = AppBackgrounds.CARD_STYLE_SOLID.equals(
                AppBackgrounds.getCardBackgroundStyle(context)) ? 1 : 0;

        new AlertDialog.Builder(context)
                .setTitle(R.string.settings_endrik_ireo_karatra)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    AppBackgrounds.setCardBackgroundStyle(context, values[which]);
                    updateCardStyleSummary();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.common_akatona, null)
                .show();
    }

    // =========================
    // AI SETTINGS ENTRY (écran dédié)
    // =========================
    private void setupAiSettingsEntry() {
        binding.cardAiSettings.setOnClickListener(v -> {
            startActivity(
                    new android.content.Intent(requireContext(),
                            com.fa.baiboly.ui.settings.AiSettingsActivity.class));
        });

        refreshAiSummary();
    }

    /** Résumé des réglages IA courants, affiché sous le titre de la carte. */
    private void refreshAiSummary() {
        AiPreferencesService aiPrefs =
                new AiPreferencesService(requireContext());

        String style;
        switch (aiPrefs.getStyle()) {
            case AiPreferencesService.STYLE_HISTORY:
                style = getString(R.string.settings_ai_style_history); break;
            case AiPreferencesService.STYLE_CHILDREN:
                style = getString(R.string.settings_ai_style_children); break;
            case AiPreferencesService.STYLE_DEEP:
                style = getString(R.string.settings_ai_style_deep); break;
            case AiPreferencesService.STYLE_SUMMARY:
                style = getString(R.string.settings_ai_style_summary); break;
            default: style = getString(R.string.settings_ai_style_default); break;
        }

        String level;
        switch (aiPrefs.getLevel()) {
            case AiPreferencesService.LEVEL_BEGINNER:
                level = getString(R.string.settings_ai_level_beginner); break;
            case AiPreferencesService.LEVEL_ADVANCED:
                level = getString(R.string.settings_ai_level_advanced); break;
            default: level = getString(R.string.settings_ai_level_intermediate); break;
        }

        String length;
        switch (aiPrefs.getLength()) {
            case AiPreferencesService.LENGTH_SHORT:
                length = getString(R.string.settings_ai_length_short); break;
            case AiPreferencesService.LENGTH_DETAILED:
                length = getString(R.string.settings_ai_length_detailed); break;
            default: length = getString(R.string.settings_ai_length_standard); break;
        }

        binding.txtAiSummary.setText(
                getString(R.string.settings_ai_summary, style, level, length));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null) {
            refreshAiSummary();
        }
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).setBottomNavVisibility(false);
        }
        if (getActivity() instanceof AppCompatActivity) {
            AppCompatActivity activity = (AppCompatActivity) getActivity();
            if (activity.getSupportActionBar() != null) activity.getSupportActionBar().hide();
        }
    }

    // =========================
    // MODE NOËL : neige en décembre, désactivable
    // =========================
    private void setupChristmas() {
        binding.switchChristmas.setChecked(ChristmasMode.isEnabled(requireContext()));
        updateChristmasSummary();

        binding.switchChristmas.setOnCheckedChangeListener((buttonView, checked) -> {
            ChristmasMode.setEnabled(requireContext(), checked);
            updateChristmasSummary();
            // La neige apparaît / disparaît tout de suite, sans recréer l'écran.
            ChristmasMode.refresh(getActivity());
        });

        binding.rowChristmas.setOnClickListener(v -> binding.switchChristmas.toggle());
    }

    /** Résumé : mavitrika, miandry ny Desambra, na vonoina. */
    private void updateChristmasSummary() {
        if (binding == null) return;

        int text;
        if (!ChristmasMode.isEnabled(requireContext())) {
            text = R.string.settings_noely_disabled;
        } else if (ChristmasMode.isSeason()) {
            text = R.string.settings_noely_season_on;
        } else {
            text = R.string.settings_noely_season_off;
        }
        binding.txtChristmasSummary.setText(text);
    }

    // =========================
    // THEME (REAL-TIME) : trois cartes tapables
    // =========================
    private void setupThemeChanger() {

        binding.btnThemeLight.setOnClickListener(v -> setThemeMode(AppCompatDelegate.MODE_NIGHT_NO));
        binding.btnThemeDark.setOnClickListener(v -> setThemeMode(AppCompatDelegate.MODE_NIGHT_YES));
        binding.btnThemeSystem.setOnClickListener(v -> setThemeMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
    }

    /** Enregistre, applique et met à jour l'état visuel des cartes. */
    private void setThemeMode(int mode) {
        preferences.edit().putInt(KEY_THEME, mode).apply();
        AppCompatDelegate.setDefaultNightMode(mode);
        refreshThemeSelection();
    }

    /** Reflète le mode actif sur les trois cartes (fond + couleur du contenu). */
    private void refreshThemeSelection() {
        int savedMode = preferences.getInt(KEY_THEME, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);

        binding.btnThemeLight.setSelected(savedMode == AppCompatDelegate.MODE_NIGHT_NO);
        binding.btnThemeDark.setSelected(savedMode == AppCompatDelegate.MODE_NIGHT_YES);
        binding.btnThemeSystem.setSelected(savedMode == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);

        // Force les drawables d'état (fond, couleur du texte) à se retracer.
        binding.btnThemeLight.jumpDrawablesToCurrentState();
        binding.btnThemeDark.jumpDrawablesToCurrentState();
        binding.btnThemeSystem.jumpDrawablesToCurrentState();
    }

    // =========================
    // COLORS (LOKO) : deux couleurs de base appliquées partout
    // =========================
    private void setupColors() {
        updateColorPreviews();
        binding.rowColorPrimary.setOnClickListener(v -> showColorPicker(true));
        binding.rowColorSecondary.setOnClickListener(v -> showColorPicker(false));
    }

    /** Met à jour les deux pastilles de la carte. */
    private void updateColorPreviews() {
        tintSwatch(binding.swatchPrimary, ColorManager.getPrimary(requireContext()));
        tintSwatch(binding.swatchSecondary, ColorManager.getSecondary(requireContext()));
    }

    private void tintSwatch(View swatch, int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        swatch.setBackground(d);
    }

    /** Dialogue de choix : grille des nuances disponibles. */
    private void showColorPicker(boolean primary) {
        String key = primary ? ColorManager.KEY_PRIMARY : ColorManager.KEY_SECONDARY;
        int current = preferences.getInt(key, ColorManager.UNSET);

        final androidx.appcompat.app.AlertDialog[] holder = new androidx.appcompat.app.AlertDialog[1];

        float density = getResources().getDisplayMetrics().density;
        int size = (int) (44 * density);
        int pad = (int) (10 * density);

        GridLayout grid = new GridLayout(requireContext());
        grid.setColumnCount(4);

        int[] swatches = ColorManager.swatches(requireContext());
        for (int i = 0; i < swatches.length; i++) {
            final int index = i;
            View swatch = new View(requireContext());
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = size;
            lp.height = size;
            lp.setMargins(pad, pad, pad, pad);
            swatch.setLayoutParams(lp);

            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(swatches[i]);
            if (i == current) {
                d.setStroke((int) (3 * density), android.graphics.Color.WHITE);
            }
            swatch.setBackground(d);

            swatch.setOnClickListener(v -> {
                preferences.edit().putInt(key, index).apply();
                updateColorPreviews();
                if (holder[0] != null) holder[0].dismiss();
                if (getActivity() != null) getActivity().recreate();
            });

            grid.addView(swatch);
        }

        ScrollView scroll = new ScrollView(requireContext());
        scroll.addView(grid);

        holder[0] = new AlertDialog.Builder(requireContext())
                .setTitle(primary
                        ? R.string.settings_loko_voalohany
                        : R.string.settings_loko_faharoa)
                .setView(scroll)
                .setNeutralButton(R.string.settings_tadim_panahy, (d2, w) -> {
                    // Retour aux couleurs par défaut du thème
                    preferences.edit().putInt(key, ColorManager.UNSET).apply();
                    updateColorPreviews();
                    if (getActivity() != null) getActivity().recreate();
                })
                .setNegativeButton(R.string.common_hanafoana, null)
                .show();
    }

    /** Écran hôte (lecteur, mofonaina...) à prévenir quand un réglage
     *  de texte change, pour qu'il rafraîchisse son propre contenu. */
    public interface TextSettingsListener {
        void onTextSettingsChanged();
    }

    /** Trouve l'écran hôte qui implémente TextSettingsListener (s'il y en a un). */
    @Nullable
    private TextSettingsListener findTextSettingsListener() {
        android.app.Activity activity = getActivity();
        if (activity instanceof TextSettingsListener) {
            return (TextSettingsListener) activity;
        }
        return null;
    }

    /** Notifie l'écran hôte que taille/justification ont changé. */
    private void notifyTextSettingsChanged() {
        TextSettingsListener listener = findTextSettingsListener();
        if (listener != null) {
            listener.onTextSettingsChanged();
        }
    }

    // =========================
    // TEXT SIZE (REAL-TIME)
    // =========================
    private void setupTextSizeRealTime() {
        binding.textSizeSlider.addOnChangeListener((slider, value, fromUser) -> {
            // 1. Update Preview (aperçu local uniquement)
            binding.txtSizePreview.setTextSize(value);

            // 2. Save Preference
            preferences.edit().putFloat(KEY_TEXT_SIZE, value).apply();

            // 3. L'écran hôte (lecteur...) se rafraîchit lui-même — on ne
            //    touche plus à l'arbre de vues de tout le monde ici.
            notifyTextSettingsChanged();
        });
    }

    // =========================
    // JUSTIFICATION (REAL-TIME)
    // =========================
    private void setupJustificationRealTime() {
        binding.toggleJustification.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) {
                boolean isJustified = (checkedId == R.id.btnAlignJustify);

                // 1. Save Preference
                preferences.edit().putBoolean(KEY_JUSTIFICATION, isJustified).apply();

                // 2. L'écran hôte se rafraîchit lui-même
                notifyTextSettingsChanged();
            }
        });
    }

    // =========================
    // VERSE PER LINE (REAL-TIME)
    // =========================
    private void setupVersePerLine() {
        binding.switchVersePerLine.setOnCheckedChangeListener((buttonView, isChecked) -> {
            preferences.edit().putBoolean(KEY_VERSE_PER_LINE, isChecked).apply();
            notifyTextSettingsChanged();
        });
    }

    // =========================
    // AFFICHAGE DES LECTURES DE L'ACCUEIL
    // =========================

    /**
     * Masquer « Vakiteny anio » quand il fait doublon avec le Mofonaina
     * (désactivé par défaut : la carte reste toujours visible). Les autres
     * options par carte (affichage, fond, Perikopa) sont dans le rouage de
     * chaque ligne de la liste ci-dessous.
     */
    private void setupHomeReadingOptions() {

        binding.switchHideDuplicateReading.setChecked(
                preferences.getBoolean(KEY_HIDE_DUPLICATE_READING, false));
        binding.rowHideDuplicateReading.setOnClickListener(
                v -> binding.switchHideDuplicateReading.toggle());
        binding.switchHideDuplicateReading.setOnCheckedChangeListener(
                (buttonView, isChecked) -> preferences.edit()
                        .putBoolean(KEY_HIDE_DUPLICATE_READING, isChecked).apply());
    }

    // =========================
    // INITIAL LOAD
    // =========================
    private void loadAndApplySettings() {
        // Theme
        refreshThemeSelection();

        // Text Size : borné aux limites du slider (12–58 sp) — une valeur
        // sauvegardée hors bornes (ancien réglage) serait refusée par le
        // com.google.android.material.slider.Slider.
        float size = preferences.getFloat(KEY_TEXT_SIZE, 18f);
        size = Math.max(12f, Math.min(58f, size));
        binding.textSizeSlider.setValue(size);
        binding.txtSizePreview.setTextSize(size);

        // Justification
        boolean isJustified = preferences.getBoolean(KEY_JUSTIFICATION, true);
        binding.toggleJustification.check(isJustified ? R.id.btnAlignJustify : R.id.btnAlignLeft);

        // Verse per line
        binding.switchVersePerLine.setChecked(
                preferences.getBoolean(KEY_VERSE_PER_LINE, false));
    }

    // =========================
    // HOME CARD ORDER, VISIBILITÉ ET CARTES PERSONNALISÉES
    // =========================
    private CardOrderAdapter cardOrderAdapter;

    private void setupCardOrder() {
        binding.recyclerCardOrder.setLayoutManager(new LinearLayoutManager(requireContext()));
        rebuildCardOrderList();

        ItemTouchHelper touchHelper = new ItemTouchHelper(
                new CardOrderAdapter.CardTouchHelperCallback(cardOrderAdapter)
        );
        touchHelper.attachToRecyclerView(binding.recyclerCardOrder);

        binding.btnAddCustomCard.setOnClickListener(v -> showAddCardTypePicker());
    }

    /** Reconstruit la liste : cartes de l'accueil + cartes personnalisées. */
    private void rebuildCardOrderList() {
        Set<String> hidden = HomeCustomCards.getHidden(requireContext());
        List<CardOrderAdapter.Item> items = new ArrayList<>();

        for (String id : getCardOrder()) {
            if (CardOrderAdapter.isBuiltIn(id)) {
                items.add(new CardOrderAdapter.Item(
                        id, CardOrderAdapter.labelFor(id), "",
                        !hidden.contains(id), false));
                continue;
            }
            HomeCustomCards.Card card = HomeCustomCards.get(requireContext(), id);
            if (card == null) continue;
            // Andininy / hira / fanekena : le nom suffit (il EST le contenu).
            String subtitle = card.isNote() ? previewOf(card.content) : "";
            String label = card.title.trim().isEmpty() ? card.content : card.title;
            items.add(new CardOrderAdapter.Item(
                    card.id, label, subtitle,
                    !hidden.contains(card.id), true));
        }

        cardOrderAdapter = new CardOrderAdapter(items, cardOrderListener);
        binding.recyclerCardOrder.setAdapter(cardOrderAdapter);
    }

    private static String previewOf(String text) {
        if (text == null) return "";
        String oneLine = text.replace('\n', ' ').trim();
        return oneLine.length() > 60 ? oneLine.substring(0, 60) + "…" : oneLine;
    }

    private final CardOrderAdapter.Listener cardOrderListener =
            new CardOrderAdapter.Listener() {
                @Override
                public void onOrderChanged(List<String> newOrder) {
                    saveCardOrder(newOrder);
                }

                @Override
                public void onCardSettings(String cardId) {
                    showCardSettingsDialog(cardId);
                }

                @Override
                public void onCustomDeleted(String cardId) {
                    confirmDeleteCustomCard(cardId);
                }
            };

    /** Dialogue ouvert par le rouage d'une carte : affichage, fond, Perikopa. */
    private void showCardSettingsDialog(String cardId) {
        if (getContext() == null) return;
        Context context = requireContext();
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_card_settings, null);

        HomeCustomCards.Card custom = HomeCustomCards.get(context, cardId);
        String label;
        if (custom != null) {
            label = custom.title.trim().isEmpty()
                    ? custom.content.trim() : custom.title.trim();
        } else {
            label = CardOrderAdapter.labelFor(cardId);
        }

        com.google.android.material.materialswitch.MaterialSwitch switchShow =
                view.findViewById(R.id.switchCardShow);
        View rowShow = view.findViewById(R.id.rowCardShow);
        View rowBackground = view.findViewById(R.id.rowCardBackground);
        ImageView imgPreview = view.findViewById(R.id.imgCardBackgroundPreview);
        View rowPerikopa = view.findViewById(R.id.rowCardPerikopaMode);
        com.google.android.material.materialswitch.MaterialSwitch switchPerikopa =
                view.findViewById(R.id.switchCardPerikopaMode);

        switchShow.setChecked(!HomeCustomCards.isHidden(context, cardId));
        switchShow.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Set<String> hidden = HomeCustomCards.getHidden(context);
            if (isChecked) {
                hidden.remove(cardId);
            } else {
                hidden.add(cardId);
            }
            HomeCustomCards.setHidden(context, hidden);
            if (cardOrderAdapter != null) {
                cardOrderAdapter.updateVisibility(cardId, isChecked);
            }
        });
        rowShow.setOnClickListener(v -> switchShow.toggle());

        Runnable updatePreview = () -> {
            int saved = AppBackgrounds.getCardBackground(context, cardId);
            if (saved > 0) {
                imgPreview.setImageResource(saved);
                imgPreview.setAlpha(1f);
            } else {
                imgPreview.setImageResource(AppBackgrounds.getHomeBackground(context));
                imgPreview.setAlpha(0.5f);
            }
        };
        updatePreview.run();
        rowBackground.setOnClickListener(v -> {
            int saved = AppBackgrounds.getCardBackground(context, cardId);
            showPhotoPicker(getString(R.string.settings_karatra_fon), saved, true, resId -> {
                AppBackgrounds.setCardBackground(context, cardId, resId);
                updatePreview.run();
            });
        });

        if ("perikopa".equals(cardId)) {
            rowPerikopa.setVisibility(View.VISIBLE);
            switchPerikopa.setChecked(preferences.getBoolean(
                    KEY_PERIKOPA_ONLY_WHEN_AVAILABLE, false));
            switchPerikopa.setOnCheckedChangeListener((buttonView, isChecked) ->
                    preferences.edit().putBoolean(
                            KEY_PERIKOPA_ONLY_WHEN_AVAILABLE, isChecked).apply());
            rowPerikopa.setOnClickListener(v -> switchPerikopa.toggle());
        } else {
            rowPerikopa.setVisibility(View.GONE);
        }

        new AlertDialog.Builder(context)
                .setTitle(label)
                .setView(view)
                .setPositiveButton(R.string.common_akatona, null)
                .show();
    }

    private void confirmDeleteCustomCard(String cardId) {
        HomeCustomCards.Card card = HomeCustomCards.get(requireContext(), cardId);
        String label = card == null || card.title.trim().isEmpty()
                ? "ity karatra ity" : "« " + card.title + " »";

        new AlertDialog.Builder(requireContext())
                .setTitle("Fafao ity karatra ity ?")
                .setMessage(label + " tsy hiseho intsony amin'ny fandraisana.")
                .setPositiveButton("Fafao", (dialog, which) -> {
                    HomeCustomCards.remove(requireContext(), cardId);
                    Set<String> hidden = HomeCustomCards.getHidden(requireContext());
                    hidden.remove(cardId);
                    HomeCustomCards.setHidden(requireContext(), hidden);
                    if (cardOrderAdapter != null) cardOrderAdapter.removeById(cardId);
                })
                .setNegativeButton(R.string.common_akatona, null)
                .show();
    }

    // =========================
    // AJOUT D'UNE CARTE PERSONNALISÉE
    // =========================

    private void showAddCardTypePicker() {
        List<String> labels = HomeCustomCards.typeLabels();
        new AlertDialog.Builder(requireContext())
                .setTitle("Karatra manokana vaovao")
                .setItems(labels.toArray(new String[0]),
                        (dialog, which) -> openAddCard(HomeCustomCards.typeAt(which)))
                .setNegativeButton(R.string.common_akatona, null)
                .show();
    }

    /** Chaque type ouvre son sélecteur ; le résultat crée la carte. */
    private void openAddCard(String type) {
        switch (type) {
            case HomeCustomCards.TYPE_VERSE:
                new BiblePickerSheet((reference, title) ->
                        addCustomCard(type, title, reference))
                        .show(getChildFragmentManager(), "bible_picker");
                break;
            case HomeCustomCards.TYPE_SONG:
                new SongPickerSheet(song -> addCustomCard(type,
                        (song.getCategory() == null ? "HIRA"
                                : song.getCategory().toUpperCase())
                                + " " + song.getNumber(),
                        song.getId()))
                        .show(getChildFragmentManager(), "song_picker");
                break;
            case HomeCustomCards.TYPE_FANEKENA:
                new FanekenaPickerSheet((code, displayName) ->
                        addCustomCard(type, displayName, code))
                        .show(getChildFragmentManager(), "fanekena_picker");
                break;
            default:
                showAddNoteCardDialog();
                break;
        }
    }

    /** Carte « naoty » : titre + texte libre. */
    private void showAddNoteCardDialog() {
        View view = LayoutInflater.from(requireContext())
                .inflate(com.fa.baiboly.R.layout.dialog_add_note_card, null);
        android.widget.EditText title = view.findViewById(R.id.editNoteTitle);
        android.widget.EditText body = view.findViewById(R.id.editNoteBody);

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle("Karatra naoty")
                .setView(view)
                .setPositiveButton("Ampio", null)
                .setNegativeButton(R.string.common_akatona, null)
                .create();

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String titleText = title.getText() == null
                            ? "" : title.getText().toString().trim();
                    String bodyText = body.getText() == null
                            ? "" : body.getText().toString().trim();
                    if (titleText.isEmpty() && bodyText.isEmpty()) {
                        title.setError("Fenoy ny lohateny na ny votoatiny");
                        return;
                    }
                    addCustomCard(HomeCustomCards.TYPE_NOTE,
                            titleText.isEmpty() ? "Naoty" : titleText,
                            bodyText);
                    dialog.dismiss();
                }));

        dialog.show();
    }

    /** Enregistre la carte, la place à la fin de la liste et rafraîchit. */
    private void addCustomCard(String type, String title, String content) {
        HomeCustomCards.add(requireContext(), type, title, content);
        saveCardOrder(getCardOrder());
        rebuildCardOrderList();
        if (binding != null) {
            binding.recyclerCardOrder.smoothScrollToPosition(
                    Math.max(0, cardOrderAdapter.getItemCount() - 1));
        }
    }

    /**
     * Ordre complet : ordre enregistré, cartes intégrées normalisées, puis
     * cartes personnalisées (ajoutées depuis, ou jamais placées).
     */
    private List<String> getCardOrder() {
        String saved = preferences.getString(KEY_HOME_CARD_ORDER, null);
        List<String> parsed = new ArrayList<>();
        if (saved != null && !saved.isEmpty()) {
            for (String part : saved.split(",")) {
                if (!part.trim().isEmpty()) parsed.add(part.trim());
            }
        }

        List<String> order = parsed.isEmpty()
                ? CardOrderAdapter.getDefaultOrder()
                : CardOrderAdapter.normalize(parsed);

        Set<String> customIds = new java.util.HashSet<>(HomeCustomCards.ids(requireContext()));

        // Retire les cartes personnalisées supprimées, garde les intégrées.
        List<String> cleaned = new ArrayList<>();
        for (String id : order) {
            if (CardOrderAdapter.isBuiltIn(id) || customIds.contains(id)) {
                if (!cleaned.contains(id)) cleaned.add(id);
            }
        }
        // Cartes personnalisées jamais placées : à la fin.
        for (String id : customIds) {
            if (!cleaned.contains(id)) cleaned.add(id);
        }
        return cleaned;
    }

    private void saveCardOrder(List<String> order) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(order.get(i));
        }
        preferences.edit().putString(KEY_HOME_CARD_ORDER, sb.toString()).apply();
    }

    // =========================
    // WIDGET PINNING
    // =========================
    private void setupWidgetButtons() {
        binding.btnPinMofonainaWidget.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).pinWidgetByClass(MofonainaOfflineWidget.class);
            }
        });

        binding.btnPinMofonainaOnlineWidget.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).pinWidgetByClass(MofonainaOnlineWidget.class);
            }
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).setBottomNavVisibility(true);
        }
        if (getActivity() instanceof AppCompatActivity) {
            AppCompatActivity activity = (AppCompatActivity) getActivity();
            if (activity.getSupportActionBar() != null) activity.getSupportActionBar().show();
        }
        binding = null;
    }
}