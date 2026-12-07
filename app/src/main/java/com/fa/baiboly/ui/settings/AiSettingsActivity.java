package com.fa.baiboly.ui.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;

import com.fa.baiboly.ui.common.UiUtils;
import com.fa.baiboly.R;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.ai.AiPreferencesService;
import com.fa.baiboly.databinding.ActivityAiSettingsBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * Écran dédié aux réglages de l'assistant IA. Chaque catégorie (style,
 * niveau, langue, longueur) présente ses options sous forme de grandes
 * cartes : icône ronde colorée + titre + description + coche. Le choix
 * est enregistré immédiatement dans AiPreferencesService.
 */
public class AiSettingsActivity extends AppCompatActivity {

    private ActivityAiSettingsBinding binding;
    private AiPreferencesService aiPrefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);
        super.onCreate(savedInstanceState);
        binding = ActivityAiSettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        com.fa.baiboly.ui.common.GlassTopBar.install(this, binding.getRoot());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {

            WindowManager.LayoutParams params =
                    getWindow().getAttributes();

            params.preferredRefreshRate = 120.0f;

            getWindow().setAttributes(params);
        }

        aiPrefs = new AiPreferencesService(this);

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        binding.recyclerStyle.setLayoutManager(new LinearLayoutManager(this));
        binding.recyclerLevel.setLayoutManager(new LinearLayoutManager(this));
        binding.recyclerLength.setLayoutManager(new LinearLayoutManager(this));

        binding.recyclerStyle.setAdapter(new OptionAdapter(buildStyleOptions()));
        binding.recyclerLevel.setAdapter(new OptionAdapter(buildLevelOptions()));
        binding.recyclerLength.setAdapter(new OptionAdapter(buildLengthOptions()));
    }

    // =========================================================
    // DONNÉES DES OPTIONS
    // =========================================================

    private List<Option> buildStyleOptions() {
        List<Option> options = new ArrayList<>();
        options.add(new Option(AiPreferencesService.STYLE_DEFAULT,
                R.string.ai_style_default_title, R.string.ai_style_default_desc,
                R.drawable.ic_bible, R.color.ai_option_green));
        options.add(new Option(AiPreferencesService.STYLE_HISTORY,
                R.string.ai_style_history_title, R.string.ai_style_history_desc,
                R.drawable.ic_history, R.color.ai_option_brown));
        options.add(new Option(AiPreferencesService.STYLE_CHILDREN,
                R.string.ai_style_children_title, R.string.ai_style_children_desc,
                R.drawable.ic_prayer, R.color.ai_option_teal));
        options.add(new Option(AiPreferencesService.STYLE_DEEP,
                R.string.ai_style_deep_title, R.string.ai_style_deep_desc,
                R.drawable.ic_school, R.color.ai_option_blue));
        options.add(new Option(AiPreferencesService.STYLE_SUMMARY,
                R.string.ai_style_summary_title, R.string.ai_style_summary_desc,
                R.drawable.ic_note, R.color.ai_option_gray));
        return options;
    }

    private List<Option> buildLevelOptions() {
        List<Option> options = new ArrayList<>();
        options.add(new Option(AiPreferencesService.LEVEL_BEGINNER,
                R.string.ai_level_beginner_title, R.string.ai_level_beginner_desc,
                R.drawable.ic_star_outline, R.color.ai_option_sky));
        options.add(new Option(AiPreferencesService.LEVEL_INTERMEDIATE,
                R.string.ai_level_intermediate_title, R.string.ai_level_intermediate_desc,
                R.drawable.ic_settings, R.color.ai_option_green));
        options.add(new Option(AiPreferencesService.LEVEL_ADVANCED,
                R.string.ai_level_advanced_title, R.string.ai_level_advanced_desc,
                R.drawable.ic_school, R.color.ai_option_purple));
        return options;
    }

    private List<Option> buildLanguageOptions() {
        List<Option> options = new ArrayList<>();
        options.add(new Option(AiPreferencesService.LANG_MALAGASY,
                R.string.ai_lang_malagasy_title, R.string.ai_lang_malagasy_desc,
                R.drawable.ic_bible, R.color.ai_option_pink));
        options.add(new Option(AiPreferencesService.LANG_FRENCH,
                R.string.ai_lang_french_title, R.string.ai_lang_french_desc,
                R.drawable.ic_bible, R.color.ai_option_blue));
        options.add(new Option(AiPreferencesService.LANG_SAME_AS_TEXT,
                R.string.ai_lang_auto_title, R.string.ai_lang_auto_desc,
                R.drawable.ic_auto_mode, R.color.ai_option_gray));
        return options;
    }

    private List<Option> buildLengthOptions() {
        List<Option> options = new ArrayList<>();
        options.add(new Option(AiPreferencesService.LENGTH_SHORT,
                R.string.ai_length_short_title, R.string.ai_length_short_desc,
                R.drawable.ic_note, R.color.ai_option_cyan));
        options.add(new Option(AiPreferencesService.LENGTH_STANDARD,
                R.string.ai_length_standard_title, R.string.ai_length_standard_desc,
                R.drawable.ic_settings, R.color.ai_option_green));
        options.add(new Option(AiPreferencesService.LENGTH_DETAILED,
                R.string.ai_length_detailed_title, R.string.ai_length_detailed_desc,
                R.drawable.ic_study, R.color.ai_option_violet));
        return options;
    }

    // =========================================================
    // ADAPTER GÉNÉRIQUE D'OPTIONS
    // =========================================================

    /** Une option de réglage : libellés, icône et couleur de la pastille. */
    static class Option {
        final String value;
        @StringRes final int titleRes;
        @StringRes final int descriptionRes;
        @DrawableRes final int iconRes;
        @ColorRes final int colorRes;

        Option(String value, int titleRes, int descriptionRes,
               int iconRes, int colorRes) {
            this.value = value;
            this.titleRes = titleRes;
            this.descriptionRes = descriptionRes;
            this.iconRes = iconRes;
            this.colorRes = colorRes;
        }
    }

    class OptionAdapter extends RecyclerView.Adapter<OptionAdapter.VH> {

        private final List<Option> options;

        OptionAdapter(List<Option> options) {
            this.options = options;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_ai_option, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            Option option = options.get(position);

            holder.textTitle.setText(option.titleRes);
            holder.textDescription.setText(option.descriptionRes);
            holder.icon.setImageResource(option.iconRes);

            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(ContextCompat.getColor(
                    AiSettingsActivity.this, option.colorRes));
            holder.iconBg.setBackground(circle);

            renderSelection(holder, option);

            holder.itemView.setOnClickListener(v -> {
                select(option);
                notifyDataSetChanged();
            });
        }

        private void renderSelection(VH holder, Option option) {
            boolean selected = isSelected(option);
            holder.check.setVisibility(selected ? View.VISIBLE : View.GONE);
            holder.card.setStrokeWidth(selected
                    ? UiUtils.dp(holder.itemView.getContext(), 2)
                    : UiUtils.dp(holder.itemView.getContext(), 1));
            holder.card.setStrokeColor(selected
                    ? ContextCompat.getColor(AiSettingsActivity.this, R.color.green)
                    : ContextCompat.getColor(AiSettingsActivity.this, R.color.card_stroke));
        }

        private boolean isSelected(Option option) {
            // Chaque adapter connaît sa catégorie via la valeur courante
            return option.value.equals(currentValueFor(option));
        }

        /** Renvoie la valeur actuellement sauvegardée pour cette option. */
        private String currentValueFor(Option option) {
            // Simple : teste chaque catégorie — la comparaison se fait sur
            // la valeur, les espaces de valeurs sont disjoints.
            if (isStyleValue(option.value)) return aiPrefs.getStyle();
            if (isLevelValue(option.value)) return aiPrefs.getLevel();
            if (isLanguageValue(option.value)) return aiPrefs.getLanguage();
            return aiPrefs.getLength();
        }

        private boolean isStyleValue(String v) {
            return AiPreferencesService.STYLE_DEFAULT.equals(v)
                    || AiPreferencesService.STYLE_HISTORY.equals(v)
                    || AiPreferencesService.STYLE_CHILDREN.equals(v)
                    || AiPreferencesService.STYLE_DEEP.equals(v)
                    || AiPreferencesService.STYLE_SUMMARY.equals(v);
        }

        private boolean isLevelValue(String v) {
            return AiPreferencesService.LEVEL_BEGINNER.equals(v)
                    || AiPreferencesService.LEVEL_INTERMEDIATE.equals(v)
                    || AiPreferencesService.LEVEL_ADVANCED.equals(v);
        }

        private boolean isLanguageValue(String v) {
            return AiPreferencesService.LANG_MALAGASY.equals(v)
                    || AiPreferencesService.LANG_FRENCH.equals(v)
                    || AiPreferencesService.LANG_SAME_AS_TEXT.equals(v);
        }

        private void select(Option option) {
            if (isStyleValue(option.value)) aiPrefs.setStyle(option.value);
            else if (isLevelValue(option.value)) aiPrefs.setLevel(option.value);
            else if (isLanguageValue(option.value)) aiPrefs.setLanguage(option.value);
            else aiPrefs.setLength(option.value);
        }

        @Override
        public int getItemCount() {
            return options.size();
        }

        class VH extends RecyclerView.ViewHolder {
            MaterialCardView card;
            View iconBg;
            ImageView icon, check;
            TextView textTitle, textDescription;

            VH(View v) {
                super(v);
                card = (MaterialCardView) v;
                iconBg = v.findViewById(R.id.optionIconBg);
                icon = v.findViewById(R.id.optionIcon);
                check = v.findViewById(R.id.optionCheck);
                textTitle = v.findViewById(R.id.optionTitle);
                textDescription = v.findViewById(R.id.optionDescription);
            }
        }
    }

}
