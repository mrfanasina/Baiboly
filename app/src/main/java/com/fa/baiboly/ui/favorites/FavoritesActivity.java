package com.fa.baiboly.ui.favorites;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fa.baiboly.ui.common.UiUtils;
import com.fa.baiboly.R;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.bible.BibleService;
import com.fa.baiboly.data.marks.MarkService;
import com.fa.baiboly.databinding.ActivityFavoritesBinding;
import com.fa.baiboly.models.Book;
import com.fa.baiboly.models.Reading;
import com.fa.baiboly.models.Verse;
import com.fa.baiboly.models.VerseMark;
import com.fa.baiboly.ui.common.AppBackgrounds;
import com.fa.baiboly.ui.verses.VersesActivity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FavoritesActivity extends AppCompatActivity {

    public static final String PREFS_NAME = "app_settings";
    public static final String KEY_FAVORITES_HOME_MODE = "favorites_home_mode";
    public static final String KEY_FAVORITES_HOME_SELECTED = "favorites_home_selected";
    public static final String KEY_FAVORITES_CARD_BG = "favorites_card_background";
    public static final String MODE_ALL = "all";
    public static final String MODE_SELECTED = "selected";

    private ActivityFavoritesBinding binding;
    private MarkService markService;
    private BibleService bibleService;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final List<FavoriteItem> items = new ArrayList<>();
    private FavoritesAdapter adapter;
    private Set<String> selectedHomeIds = new HashSet<>();
    private String mode = MODE_ALL;
    private boolean firstResume = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);
        WindowManager.LayoutParams params = getWindow().getAttributes();
        params.preferredRefreshRate = 120.0f;
        getWindow().setAttributes(params);

        super.onCreate(savedInstanceState);
        binding = ActivityFavoritesBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        com.fa.baiboly.ui.common.GlassTopBar.install(this, binding.getRoot());

        markService = new MarkService(this);
        bibleService = new BibleService(this);

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        mode = prefs.getString(KEY_FAVORITES_HOME_MODE, MODE_ALL);
        selectedHomeIds = new HashSet<>(prefs.getStringSet(KEY_FAVORITES_HOME_SELECTED, new HashSet<>()));

        adapter = new FavoritesAdapter();
        binding.recyclerFavorites.setLayoutManager(new LinearLayoutManager(this));
        binding.recyclerFavorites.setAdapter(adapter);

        setupModeToggle();
        setupBackgroundPicker();
        migrateLegacyCardBackground();
        updateBackgroundPreview();

        loadFavorites();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (firstResume) {
            // onCreate() a déjà lancé le chargement.
            firstResume = false;
            return;
        }
        // Un favori a pu être ajouté ou retiré depuis un écran de lecture.
        loadFavorites();
    }

    private void setupModeToggle() {
        binding.toggleDisplayMode.check(MODE_SELECTED.equals(mode) ? R.id.btnModeSelected : R.id.btnModeAll);
        binding.toggleDisplayMode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            mode = checkedId == R.id.btnModeSelected ? MODE_SELECTED : MODE_ALL;
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .edit().putString(KEY_FAVORITES_HOME_MODE, mode).apply();
            if (adapter != null) adapter.notifyDataSetChanged();
        });
    }

    private void setupBackgroundPicker() {
        binding.rowBackground.setOnClickListener(v -> showBackgroundPicker());
    }

    /** Ancien réglage propre à l'écran Favoris : migré vers le fond de carte. */
    private void migrateLegacyCardBackground() {
        if (AppBackgrounds.getCardBackground(this, "favorites") != 0) return;
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        int legacy = prefs.getInt(KEY_FAVORITES_CARD_BG, 0);
        if (legacy > 0) {
            AppBackgrounds.setCardBackground(this, "favorites", legacy);
            prefs.edit().remove(KEY_FAVORITES_CARD_BG).apply();
        }
    }

    private void updateBackgroundPreview() {
        int bgRes = AppBackgrounds.getCardBackground(this, "favorites");
        if (bgRes != 0) {
            binding.imgBackgroundPreview.setImageResource(bgRes);
            binding.imgBackgroundPreview.setAlpha(1f);
        } else {
            binding.imgBackgroundPreview.setImageResource(AppBackgrounds.getHomeBackground(this));
            binding.imgBackgroundPreview.setAlpha(0.5f);
        }
    }

    private void showBackgroundPicker() {
        int[] choices = AppBackgrounds.getHomeBackgroundChoices();
        int current = AppBackgrounds.getCardBackground(this, "favorites");

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        int pad = UiUtils.dpRound(this, 8);
        grid.setPadding(pad, pad, pad, pad);
        int cell = UiUtils.dpRound(this, 92);
        int gap = UiUtils.dpRound(this, 6);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(grid);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.favorites_fon_ny_karatra)
                .setView(scroll)
                .setNegativeButton(R.string.common_akatona, null)
                .create();

        for (int resId : choices) {
            ImageView thumb = new ImageView(this);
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
                AppBackgrounds.setCardBackground(this, "favorites", resId);
                updateBackgroundPreview();
                dialog.dismiss();
            });
        }
        dialog.show();
    }

    private void loadFavorites() {
        executor.execute(() -> {
            List<VerseMark> marks = markService.getFavorites();
            List<FavoriteItem> loaded = new ArrayList<>();
            for (VerseMark m : marks) {
                String ref = m.getBookShortName() + " " + m.getChapter() + ":" + m.getVerseNumber();
                String text = resolveVerseText(m);
                loaded.add(new FavoriteItem(m, ref, text));
            }
            runOnUiThread(() -> {
                if (isFinishing() || binding == null) return;
                items.clear();
                items.addAll(loaded);
                binding.textCount.setText(
                        getString(R.string.common_verses_count, items.size()));
                binding.textEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                adapter.notifyDataSetChanged();
            });
        });
    }

    private String resolveVerseText(VerseMark mark) {
        try {
            Book book = bibleService.findBookByBookName(mark.getBookShortName());
            if (book == null) return "";
            Reading reading = new Reading(book, mark.getChapter(), mark.getVerseNumber(),
                    mark.getChapter(), mark.getVerseNumber());
            List<Verse> verses = bibleService.getVerseObjectsFromReading(reading);
            if (verses != null && !verses.isEmpty()) {
                String text = verses.get(0).getText();
                return text != null ? text.trim() : "";
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private void saveSelectedIds() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit().putStringSet(KEY_FAVORITES_HOME_SELECTED, new HashSet<>(selectedHomeIds)).apply();
    }

    private boolean isSelectedForHome(VerseMark mark) {
        return selectedHomeIds.contains(String.valueOf(mark.getId()));
    }

    private void setSelectedForHome(VerseMark mark, boolean selected) {
        String id = String.valueOf(mark.getId());
        if (selected) selectedHomeIds.add(id);
        else selectedHomeIds.remove(id);
        saveSelectedIds();
    }

    private void removeFavorite(FavoriteItem item) {
        VerseMark m = item.mark;
        markService.toggleFavorite(m.getBookShortName(), m.getChapter(), m.getVerseNumber(), false);
        selectedHomeIds.remove(String.valueOf(m.getId()));
        saveSelectedIds();
        int idx = items.indexOf(item);
        if (idx >= 0) {
            items.remove(idx);
            adapter.notifyItemRemoved(idx);
            binding.textCount.setText(
                    getString(R.string.common_verses_count, items.size()));
            binding.textEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private static class FavoriteItem {
        final VerseMark mark;
        final String ref;
        final String text;

        FavoriteItem(VerseMark mark, String ref, String text) {
            this.mark = mark;
            this.ref = ref;
            this.text = text;
        }
    }

    private class FavoritesAdapter extends RecyclerView.Adapter<FavoritesAdapter.VH> {

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_favorite_manage, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            FavoriteItem item = items.get(position);
            h.textRef.setText(item.ref);
            h.textVerse.setText(item.text);

            boolean selectedMode = MODE_SELECTED.equals(mode);
            h.checkHome.setVisibility(selectedMode ? View.VISIBLE : View.GONE);
            h.checkHome.setOnCheckedChangeListener(null);
            h.checkHome.setChecked(isSelectedForHome(item.mark));
            h.checkHome.setOnCheckedChangeListener((btn, checked) -> setSelectedForHome(item.mark, checked));

            h.itemView.setOnClickListener(v -> {
                Intent intent = new Intent(FavoritesActivity.this, VersesActivity.class);
                intent.putExtra("reading", item.ref);
                startActivity(intent);
            });

            h.btnRemove.setOnClickListener(v -> removeFavorite(item));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final CheckBox checkHome;
            final TextView textRef;
            final TextView textVerse;
            final ImageButton btnRemove;

            VH(@NonNull View itemView) {
                super(itemView);
                checkHome = itemView.findViewById(R.id.checkHome);
                textRef = itemView.findViewById(R.id.textRef);
                textVerse = itemView.findViewById(R.id.textVerse);
                btnRemove = itemView.findViewById(R.id.btnRemove);
            }
        }
    }
}
