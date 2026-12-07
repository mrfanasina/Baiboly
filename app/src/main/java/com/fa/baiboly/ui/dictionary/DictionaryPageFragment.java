package com.fa.baiboly.ui.dictionary;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.fa.baiboly.R;
import com.fa.baiboly.data.dictionary.DictionaryService;
import com.fa.baiboly.databinding.FragmentDictionaryPageBinding;
import com.fa.baiboly.models.DictionaryEntry;
import com.fa.baiboly.models.DictionaryOccurrence;
import com.fa.baiboly.ui.common.EdgeBars;
import com.fa.baiboly.ui.common.GlassCardHelper;
import com.fa.baiboly.ui.common.ReadingLinks;
import com.fa.baiboly.ui.common.ReadingTypography;
import com.fa.baiboly.ui.verses.VersesActivity;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Une fiche du dictionnaire, page du ViewPager2 de
 * {@link DictionaryDetailActivity} : le swipe horizontal fait défiler les
 * fiches voisines, exactement comme les chants et les chapitres de la Bible.
 *
 * <p>Le mot glisse dans la barre du haut quand son en-tête passe dessous :
 * la position de l'en-tête est remontée à l'activité, qui ne retient que le
 * rapport de la page affichée.</p>
 */
public class DictionaryPageFragment extends Fragment {

    private static final String ARG_DICT_ID = "dict_id";
    private static final String ARG_POSITION = "position";

    /** Aperçu sur la fiche : au-delà, le bouton ouvre la liste complète. */
    private static final int PREVIEW_OCCURRENCES = 3;

    private static final String PREFS_NAME = "app_settings";
    private static final String KEY_TEXT_SIZE = "text_size";
    private static final String KEY_JUSTIFICATION = "justification_mode";

    /** Activité hôte : titre de la barre selon la page et son défilement. */
    public interface Host {
        void onDictionaryHeaderScrolled(int position, String headword, boolean showing);
    }

    public static DictionaryPageFragment newInstance(int dictId, int position) {
        DictionaryPageFragment fragment = new DictionaryPageFragment();
        Bundle args = new Bundle();
        args.putInt(ARG_DICT_ID, dictId);
        args.putInt(ARG_POSITION, position);
        fragment.setArguments(args);
        return fragment;
    }

    private FragmentDictionaryPageBinding binding;
    private SharedPreferences preferences;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private int dictId;
    private int position;
    private String headword = "";
    private boolean titleShowing;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentDictionaryPageBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();
        if (args == null) {
            return;
        }
        dictId = args.getInt(ARG_DICT_ID, -1);
        position = args.getInt(ARG_POSITION, 0);
        if (dictId <= 0) {
            return;
        }

        preferences = requireContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        setupInsets(view);

        binding.mainScroll.setOnScrollChangeListener(
                (View.OnScrollChangeListener)
                        (v, scrollX, scrollY, oldScrollX, oldScrollY)
                                -> updateHeaderState());

        loadEntry();
    }

    /**
     * Le contenu démarre sous la barre translucide de l'activité puis défile
     * dessous.
     */
    private void setupInsets(View view) {
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            int top = bars.top + EdgeBars.actionBarSizePx(v.getContext());
            EdgeBars.scrollUnderBars(binding.mainScroll, top, bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(view);
    }

    private void loadEntry() {
        final int id = dictId;
        final Context appContext = requireContext().getApplicationContext();

        executor.execute(() -> {
            DictionaryService service = DictionaryService.get(appContext);

            final DictionaryEntry entry = service.getById(id);
            final int total = service.countOccurrences(id);
            final List<DictionaryOccurrence> preview =
                    service.getOccurrences(id, PREVIEW_OCCURRENCES);

            mainHandler.post(() -> {
                if (binding == null || !isAdded()) return;
                bind(entry, total, preview);
                if (entry != null) {
                    buildLinks(entry);
                }
            });
        });
    }

    /**
     * Calcule les liens de la définition hors du thread principal, puis les
     * pose si la page est toujours affichée. Le texte brut est déjà visible
     * pendant ce calcul.
     */
    private void buildLinks(DictionaryEntry entry) {
        final int id = entry.getId();
        final String definition = entry.getDefinition() == null
                ? "" : entry.getDefinition();
        final int color = ReadingLinks.linkColor(binding.tvDictDefinition);
        final Context appContext = requireContext().getApplicationContext();

        executor.execute(() -> {
            DictionaryService service = DictionaryService.get(appContext);
            final Map<String, Integer> wordIndex = service.getWordIndex();
            final ReadingLinks.Result result = ReadingLinks.build(
                    definition, wordIndex, id, color,
                    this::openVerse,
                    targetId -> DictionaryDetailActivity.open(requireContext(), targetId));

            mainHandler.post(() -> {
                if (binding == null || !isAdded() || dictId != id) return;
                ReadingLinks.applyResult(binding.tvDictDefinition, result);
            });
        });
    }

    private void bind(DictionaryEntry entry, int total,
                      List<DictionaryOccurrence> preview) {

        if (entry == null) {
            return;
        }

        headword = entry.getHeadword() == null ? "" : entry.getHeadword();
        binding.tvDictWord.setText(entry.getHeadword());

        String qualifier = entry.getQualifier();
        if (qualifier != null && !qualifier.trim().isEmpty()) {
            binding.tvDictQualifier.setText(qualifier);
            binding.tvDictQualifier.setVisibility(View.VISIBLE);
        } else {
            binding.tvDictQualifier.setVisibility(View.GONE);
        }

        // Même confort de lecture que dans Verses : taille réglable et
        // justification à gauche et à droite.
        float size = preferences.getFloat(KEY_TEXT_SIZE, 18f);
        boolean justified = preferences.getBoolean(KEY_JUSTIFICATION, true);
        binding.tvDictDefinition.setTextSize(size);
        ReadingTypography.applyJustification(binding.tvDictDefinition, justified);

        // Affichage immédiat : le texte brut apparaît tout de suite, les
        // soulignements sont ajoutés ensuite par buildLinks().
        ReadingLinks.clear(binding.tvDictDefinition);
        binding.tvDictDefinition.setText(
                entry.getDefinition() == null ? "" : entry.getDefinition());

        // Trois versets en aperçu ; le bouton ouvre la liste complète sur son
        // propre écran.
        binding.containerDictVerses.removeAllViews();

        if (total <= 0 || preview == null || preview.isEmpty()) {
            binding.cardDictVerses.setVisibility(View.GONE);
        } else {
            binding.cardDictVerses.setVisibility(View.VISIBLE);
            binding.tvDictCount.setText(getString(R.string.common_verses_count, total));
            binding.btnDictAllVerses.setText(
                    getString(R.string.dictionary_detail_all_verses, total));

            final String word = headword;
            binding.btnDictAllVerses.setOnClickListener(v ->
                    DictionaryOccurrencesActivity.open(requireContext(), dictId, word));

            LayoutInflater inflater = LayoutInflater.from(requireContext());
            int gap = Math.round(6 * getResources().getDisplayMetrics().density);

            for (DictionaryOccurrence occurrence : preview) {
                View row = inflater.inflate(
                        R.layout.item_dictionary_verse,
                        binding.containerDictVerses,
                        false);

                TextView reference = row.findViewById(R.id.tvOccurrenceRef);
                reference.setText(occurrence.getReference());

                GlassCardHelper.styleRow(row, false);

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, 0, 0, gap);
                row.setLayoutParams(lp);

                row.setOnClickListener(v -> openVerse(occurrence.getReference()));
                binding.containerDictVerses.addView(row);
            }
        }

        binding.mainScroll.post(this::updateHeaderState);
    }

    private void openVerse(String reference) {
        Intent intent = new Intent(requireContext(), VersesActivity.class);
        intent.putExtra("reading", reference);
        startActivity(intent);
    }

    /**
     * Quand l'en-tête du mot passe sous la barre, le titre de la barre prend
     * la vedette ; inversement en remontant.
     */
    private void updateHeaderState() {
        if (binding == null || headword.isEmpty()) {
            return;
        }

        // Le contenu est décalé du padding haut (barre d'état + toolbar) :
        // l'en-tête est « sous la barre » quand son bas passe à 0 à l'écran.
        int headerBottom = binding.cardDictHeader.getBottom()
                - binding.mainScroll.getScrollY();
        boolean show = headerBottom <= 0;

        if (show == titleShowing) {
            return;
        }
        titleShowing = show;

        if (getActivity() instanceof Host) {
            ((Host) getActivity()).onDictionaryHeaderScrolled(position, headword, show);
        }
    }

    /**
     * La page redevient celle qui est affichée : si elle était restée défilée
     * après un swipe, la barre du haut doit de nouveau montrer la vedette.
     */
    @Override
    public void onResume() {
        super.onResume();
        titleShowing = false;
        if (binding != null) {
            binding.mainScroll.post(this::updateHeaderState);
        }
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
