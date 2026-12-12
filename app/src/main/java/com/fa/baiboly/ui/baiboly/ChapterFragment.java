package com.fa.baiboly.ui.baiboly;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;

import com.fa.baiboly.R;
import com.fa.baiboly.data.bible.BibleService;
import com.fa.baiboly.data.fandaharana.FandaharanaService;
import com.fa.baiboly.databinding.FragmentChapterBinding;
import com.fa.baiboly.models.Book;
import com.fa.baiboly.models.Chapter;
import com.fa.baiboly.models.Program;
import com.fa.baiboly.ui.common.HardwareKeys;
import com.fa.baiboly.ui.common.RemoteUi;
import com.fa.baiboly.ui.verses.VersesActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * Fragment responsible for:
 *
 * - Chapter selection
 * - Start verse selection
 * - End verse selection
 * - Multi-chapter verse range selection
 *
 * Example:
 * Genesis 1:10-2:5
 */
public class ChapterFragment extends Fragment {

    private FragmentChapterBinding binding;
    private BibleService bibleService;
    private FandaharanaService fandaharanaService;
    private Book selectedBook;

    /**
     * Currently selected chapter
     */
    private Chapter selectedChapter = null;

    /**
     * Next chapter (used for cross-chapter selection)
     */
    private Chapter nextChapter = null;

    /**
     * Start verse selected by user
     */
    private int selectedStartVerse = -1;

    /**
     * End verse selected by user
     */
    private int selectedEndVerse = -1;

    /**
     * Chapter number of the end verse
     */
    private int selectedEndChapterNum = -1;

    /**
     * UI state controller
     */
    private enum SelectionState {
        CHAPTERS,
        START_VERSE,
        END_VERSE
    }

    private SelectionState currentState =
            SelectionState.CHAPTERS;

    // Mode: read or add to program
    private String currentMode = "read";
    private List<Program> programs = new ArrayList<>();
    private int selectedProgramIndex = -1;

    /** Toko du livre affiché dans la grille (pour la saisie au clavier). */
    private List<Chapter> chapters = new ArrayList<>();

    /** Numéro tapé au clavier / à la télécommande, avant validation. */
    private String typedChapter = "";

    /** Délai avant de valider un numéro tapé (ms). */
    private static final int TYPED_CHAPTER_TIMEOUT_MS = 900;

    private android.os.Handler keyHandler;
    private HardwareKeys.Registration hardwareKeys;

    private final Runnable commitTypedChapterRunnable = () -> commitTypedChapter();

    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            ViewGroup container,
            Bundle savedInstanceState
    ) {

        binding = FragmentChapterBinding.inflate(
                inflater,
                container,
                false
        );

        bibleService = new BibleService(requireContext());
        fandaharanaService = new FandaharanaService(requireContext());

        // Get selected book from arguments
        if (getArguments() != null) {
            selectedBook =
                    (Book) getArguments().getSerializable("book");
        }

        return binding.getRoot();
    }

    @Override
    public void onViewCreated(
            @NonNull View view,
            @Nullable Bundle savedInstanceState
    ) {

        super.onViewCreated(view, savedInstanceState);

        if (selectedBook != null) {

            // Set toolbar title
            if (getActivity() != null &&
                    ((AppCompatActivity) getActivity())
                            .getSupportActionBar() != null) {

                ((AppCompatActivity) getActivity())
                        .getSupportActionBar()
                        .setTitle(selectedBook.getLongName());
            }

            updateInputText();
            showChapters();
        }

        // Back navigation button
        binding.btnBackToChapters
                .setOnClickListener(v -> handleBackNavigation());

        // Open reading from input icon
        binding.layoutInput
                .setEndIconOnClickListener(v -> openReading());

        // Open reading button
        binding.btnRead
                .setOnClickListener(v -> openReading());

        // Mode selector
        binding.modeLire.setOnClickListener(v -> selectMode("read"));
        binding.modeAddProgram.setOnClickListener(v -> selectMode("program"));

        loadPrograms();
    }

    private void selectMode(String mode) {
        currentMode = mode;
        int selectedColor = ContextCompat.getColor(requireContext(), R.color.white);
        int unselectedColor = ContextCompat.getColor(requireContext(), R.color.muted);
        if ("read".equals(mode)) {
            binding.modeLire.setBackgroundResource(R.drawable.bg_badge_verset);
            binding.modeLire.setTextColor(selectedColor);
            binding.modeAddProgram.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            binding.modeAddProgram.setTextColor(unselectedColor);
            binding.programSelector.setVisibility(android.view.View.GONE);
            binding.btnRead.setText(R.string.chapter_vakiana);
        } else {
            binding.modeAddProgram.setBackgroundResource(R.drawable.bg_badge_verset);
            binding.modeAddProgram.setTextColor(selectedColor);
            binding.modeLire.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            binding.modeLire.setTextColor(unselectedColor);
            binding.programSelector.setVisibility(android.view.View.VISIBLE);
            binding.btnRead.setText(R.string.chapter_ampidiro);
        }
    }

    private void loadPrograms() {
        programs = fandaharanaService.getAllPrograms();
        List<String> names = new ArrayList<>();
        for (Program p : programs) { names.add(p.getName()); }
        if (names.isEmpty()) names.add("Fandaharana voalohany");

        android.widget.ArrayAdapter<String> spinnerAdapter = new android.widget.ArrayAdapter<>(
                requireContext(), android.R.layout.simple_spinner_item, names);
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spinnerPrograms.setAdapter(spinnerAdapter);
        binding.spinnerPrograms.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> p, android.view.View v, int pos, long id) { selectedProgramIndex = pos; }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) {}
        });
    }

    /**
     * Display chapters list
     */
    private void showChapters() {

        currentState = SelectionState.CHAPTERS;

        binding.btnBackToChapters.setVisibility(View.GONE);
        binding.btnRead.setVisibility(View.GONE);
        binding.tvLabelAction.setText(R.string.chapter_toko_faha);

        chapters = bibleService.getChapters(selectedBook.getId());
        typedChapter = "";

        ChapterAdapter adapter =
                new ChapterAdapter(chapters, this::selectChapter);

        // Cartes carrées : davantage de colonnes sur tablette / TV.
        binding.recyclerChapters.setLayoutManager(
                new GridLayoutManager(getContext(), gridColumns(4, 92f, 8))
        );

        binding.recyclerChapters.setAdapter(adapter);
    }

    /**
     * Sélection d'un toko : au tap sur la carte, ou par le numéro tapé au
     * clavier physique / à la télécommande.
     */
    private void selectChapter(Chapter chapter) {

        if (keyHandler != null) {
            keyHandler.removeCallbacks(commitTypedChapterRunnable);
        }
        typedChapter = "";

        selectedChapter = chapter;

        selectedEndChapterNum =
                chapter.getChapterNumber();

        selectedStartVerse = -1;
        selectedEndVerse = -1;

        prepareNextChapter(chapters, chapter);

        updateInputText();
        updateReadButton();

        showStartVerseSelection();
    }

    /**
     * Colonnes d'une grille de chiffres : celles du téléphone, et davantage
     * sur tablette / TV pour garder des cartes carrées.
     */
    private int gridColumns(int phoneColumns, float targetItemWidthDp,
                            int maxColumns) {

        Context context = requireContext();

        int widthPx = binding.recyclerChapters.getWidth();
        float widthDp = widthPx > 0
                ? widthPx / context.getResources().getDisplayMetrics().density
                : RemoteUi.screenWidthDp(context) - 32f;

        return RemoteUi.columnsFor(context, widthDp, targetItemWidthDp,
                phoneColumns, maxColumns);
    }

    /**
     * Prepare next chapter for cross-chapter selection
     */
    private void prepareNextChapter(
            List<Chapter> allChapters,
            Chapter current
    ) {

        nextChapter = null;

        for (int i = 0; i < allChapters.size(); i++) {

            if (allChapters.get(i).getChapterNumber()
                    == current.getChapterNumber()) {

                if (i + 1 < allChapters.size()) {
                    nextChapter = allChapters.get(i + 1);
                }

                break;
            }
        }
    }

    /**
     * Start verse selection (current chapter only)
     */
    private void showStartVerseSelection() {

        currentState = SelectionState.START_VERSE;

        binding.btnBackToChapters.setVisibility(View.VISIBLE);
        binding.btnRead.setVisibility(View.VISIBLE);
        binding.tvLabelAction.setText(R.string.chapter_andininy_faha);

        int currentCount = selectedChapter.getVerseCount();

        VerseNumberAdapter adapter =
                new VerseNumberAdapter(
                        currentCount,
                        0,
                        -1,
                        (chapterOffset, verse) -> {

                            // Start verse always belongs to current chapter
                            selectedStartVerse = verse;
                            selectedEndVerse = verse;

                            selectedEndChapterNum =
                                    selectedChapter.getChapterNumber();

                            updateInputText();
                            updateReadButton();

                            showEndVerseSelection();
                        }
                );

        binding.recyclerChapters.setLayoutManager(
                new GridLayoutManager(getContext(), gridColumns(5, 72f, 12))
        );

        binding.recyclerChapters.setAdapter(adapter);
    }

    /**
     * End verse selection (supports multi-chapter)
     */
    private void showEndVerseSelection() {

        currentState = SelectionState.END_VERSE;

        binding.tvLabelAction.setText(R.string.chapter_ka_hatramin_ny);

        int currentCount = selectedChapter.getVerseCount();

        int nextCount =
                (nextChapter != null)
                        ? nextChapter.getVerseCount()
                        : 0;

        VerseNumberAdapter adapter =
                new VerseNumberAdapter(
                        currentCount,
                        nextCount,
                        nextChapter != null
                                ? nextChapter.getChapterNumber()
                                : -1,
                        (chapterOffset, verse) -> {

                            // Current chapter
                            if (chapterOffset == 0) {

                                selectedEndChapterNum =
                                        selectedChapter.getChapterNumber();

                                selectedEndVerse = verse;

                            } else {

                                // Next chapter
                                selectedEndChapterNum =
                                        nextChapter.getChapterNumber();

                                selectedEndVerse = verse;
                            }

                            updateInputText();
                            updateReadButton();
                            openReading();
                        }
                );

        adapter.setMinVerse(selectedStartVerse);

        final int span = gridColumns(5, 72f, 12);

        GridLayoutManager layoutManager =
                new GridLayoutManager(getContext(), span);

        layoutManager.setSpanSizeLookup(
                new GridLayoutManager.SpanSizeLookup() {

                    @Override
                    public int getSpanSize(int position) {

                        // Header takes full width
                        if (adapter.getItemViewType(position) == 1) {
                            return span;
                        }

                        return 1;
                    }
                }
        );

        binding.recyclerChapters.setLayoutManager(layoutManager);
        binding.recyclerChapters.setAdapter(adapter);
    }

    /**
     * Handle back navigation between states
     */
    private void handleBackNavigation() {

        if (currentState == SelectionState.END_VERSE) {

            selectedStartVerse = -1;
            selectedEndChapterNum =
                    selectedChapter.getChapterNumber();

            showStartVerseSelection();

        } else if (currentState == SelectionState.START_VERSE) {

            selectedChapter = null;
            showChapters();
        }

        updateInputText();
        updateReadButton();
    }

    /**
     * Build Bible reference string
     */
    private void updateInputText() {

        if (selectedBook == null) return;

        StringBuilder sb =
                new StringBuilder(selectedBook.getShortName())
                        .append(" ");

        if (selectedChapter != null) {

            sb.append(selectedChapter.getChapterNumber());

            if (selectedStartVerse != -1) {

                sb.append(":").append(selectedStartVerse);

                if (selectedEndVerse != -1) {

                    if (selectedEndChapterNum
                            != selectedChapter.getChapterNumber()) {

                        sb.append("-")
                                .append(selectedEndChapterNum)
                                .append(":")
                                .append(selectedEndVerse);

                    } else if (selectedEndVerse
                            != selectedStartVerse) {

                        sb.append("-")
                                .append(selectedEndVerse);
                    }
                }
            }
        }

        binding.inputReference.setText(sb.toString());

        binding.inputReference.setSelection(
                binding.inputReference.getText().length()
        );
    }

    /**
     * Update read button UI
     */
    private void updateReadButton() {

        if (selectedChapter == null) {
            binding.btnRead.setVisibility(View.GONE);
            return;
        }

        binding.btnRead.setVisibility(View.VISIBLE);

        if ("read".equals(currentMode)) {
            binding.btnRead.setText(binding.inputReference.getText().toString());
        } else {
            binding.btnRead.setText(getString(R.string.chapter_ampidiro_fmt,
                    binding.inputReference.getText().toString()));
        }
    }

    private void openReading() {
        String ref = binding.inputReference.getText().toString().trim();
        if (selectedChapter == null) return;

        if ("program".equals(currentMode)) {
            if (programs.isEmpty()) {
                long id = fandaharanaService.createProgram("Fandaharana voalohany");
                fandaharanaService.addItem(id, "verse", ref, ref);
                android.widget.Toast.makeText(getContext(),
                        R.string.chapter_added_to_program,
                        android.widget.Toast.LENGTH_SHORT).show();
                loadPrograms();
            } else {
                Program targetProgram = programs.get(selectedProgramIndex);
                fandaharanaService.addItem(targetProgram.getId(), "verse", ref, ref);
                android.widget.Toast.makeText(getContext(),
                        getString(R.string.chapter_added_to_program_named,
                                targetProgram.getName()),
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        } else {
            Intent intent = new Intent(getContext(), VersesActivity.class);
            intent.putExtra("reading", ref);
            // Choix direct : on passe le numéro canonique + les nombres
            // sélectionnés. VersesActivity construit la lecture SANS
            // re-parser le nom du livre (résolution 100% fiable).
            if (selectedBook != null) {
                intent.putExtra("bookNumber", selectedBook.getId());
                intent.putExtra("startChapter", selectedChapter.getChapterNumber());
                intent.putExtra("endChapter",
                        selectedEndChapterNum > 0
                                ? selectedEndChapterNum
                                : selectedChapter.getChapterNumber());
                if (selectedStartVerse > 0) {
                    intent.putExtra("startVerse", selectedStartVerse);
                    intent.putExtra("endVerse",
                            selectedEndVerse > 0 ? selectedEndVerse : selectedStartVerse);
                }
            }
            startActivity(intent);
        }
    }

    // =========================================================
    // SAISIE AU CLAVIER PHYSIQUE / À LA TÉLÉCOMMANDE
    // =========================================================

    /**
     * Un numéro tapé au clavier physique ou à la télécommande choisit
     * directement le toko correspondant, sans clavier virtuel : la grille
     * des toko n'a donc plus besoin d'être cliquée.
     */
    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() == null) return;

        keyHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        hardwareKeys = HardwareKeys.attach(getActivity(), new HardwareKeys.Handler() {
            @Override
            public void onDigit(int digit) {
                appendTypedChapter(digit);
            }

            @Override
            public void onBackspace() {
                removeTypedChapterDigit();
            }

            @Override
            public void onConfirm() {
                commitTypedChapter();
            }
        });
    }

    @Override
    public void onPause() {
        if (hardwareKeys != null) {
            hardwareKeys.detach();
            hardwareKeys = null;
        }
        if (keyHandler != null) {
            keyHandler.removeCallbacks(commitTypedChapterRunnable);
        }
        super.onPause();
    }

    /** Accumule les chiffres tapés et les affiche dans le champ de référence. */
    private void appendTypedChapter(int digit) {

        if (binding == null || selectedBook == null) return;

        // Seule la grille des toko accepte un numéro.
        if (currentState != SelectionState.CHAPTERS) return;

        // Le champ de référence a le focus : le clavier écrit dedans.
        if (binding.inputReference.hasFocus()) return;

        if (typedChapter.isEmpty() && digit == 0) return;
        if (typedChapter.length() >= 3) return;

        typedChapter = typedChapter + digit;
        showTypedChapter();

        if (keyHandler != null) {
            keyHandler.removeCallbacks(commitTypedChapterRunnable);
            keyHandler.postDelayed(commitTypedChapterRunnable,
                    TYPED_CHAPTER_TIMEOUT_MS);
        }
    }

    private void removeTypedChapterDigit() {

        if (binding == null || typedChapter.isEmpty()) return;

        typedChapter = typedChapter.substring(0, typedChapter.length() - 1);

        if (typedChapter.isEmpty()) {
            updateInputText();
        } else {
            showTypedChapter();
        }
    }

    private void showTypedChapter() {
        binding.inputReference.setText(typedChapter);
        binding.inputReference.setSelection(typedChapter.length());
    }

    /** Ouvre le toko dont le numéro vient d'être tapé. */
    private void commitTypedChapter() {

        if (keyHandler != null) {
            keyHandler.removeCallbacks(commitTypedChapterRunnable);
        }
        if (binding == null || typedChapter.isEmpty()) return;

        final int number = Integer.parseInt(typedChapter);
        typedChapter = "";

        if (currentState != SelectionState.CHAPTERS) {
            updateInputText();
            return;
        }

        for (Chapter chapter : chapters) {
            if (chapter.getChapterNumber() == number) {
                selectChapter(chapter);
                return;
            }
        }

        updateInputText();
        if (getContext() != null) {
            android.widget.Toast.makeText(getContext(), R.string.common_tsy_hita,
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}