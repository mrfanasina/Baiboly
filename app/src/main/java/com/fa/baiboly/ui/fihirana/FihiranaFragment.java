package com.fa.baiboly.ui.fihirana;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;

import com.fa.baiboly.R;
import com.fa.baiboly.data.fihirana.FihiranaService;
import com.fa.baiboly.databinding.FragmentFihiranaBinding;
import com.fa.baiboly.models.Song;
import com.fa.baiboly.ui.common.HardwareKeys;
import com.fa.baiboly.ui.common.RemoteUi;

import java.util.ArrayList;
import java.util.List;

/**
 * Fragment handling song selection via a numeric keypad and category selector.
 */
public class FihiranaFragment extends Fragment {

    private FragmentFihiranaBinding binding;
    private FihiranaService service;
    private String currentInput = "";
    private String selectedCategory = "";

    /** Nombre de chants de la catégorie choisie (évite une requête DB par
     *  touche du pavé numérique). */
    private int selectedCategoryCount;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {
        binding = FragmentFihiranaBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        service = new FihiranaService(requireContext());

        setupNumPad();
        setupRecyclerView();
        applyLargeScreenLayout();
        loadCategoriesAndSetup();

        // Setup click on the central number to open the song directly
        binding.tvSongNumber.setOnClickListener(v -> validateAndOpenSong());
    }

    /**
     * Initializes the numeric keypad logic and constraints.
     */
    private void setupNumPad() {
        View.OnClickListener numberListener = v -> appendDigit((String) v.getTag());

        for (int i = 0; i < binding.numPad.getChildCount(); i++) {
            View child = binding.numPad.getChildAt(i);
            if (child instanceof Button && child.getTag() != null) {
                child.setOnClickListener(numberListener);
            }
        }

        binding.btnBackspace.setOnClickListener(v -> backspaceAction());

        binding.btnBackspacePad.setOnClickListener(v -> {
            currentInput = "";
            updateDisplay();
        });

        binding.btnValidate.setOnClickListener(v -> validateAndOpenSong());
    }

    /**
     * Ajoute un chiffre à la saisie. La touche peut venir du pavé numérique,
     * du clavier physique ou de la télécommande : les contraintes sont les
     * mêmes dans les trois cas.
     */
    private void appendDigit(String val) {
        if (binding == null || val == null || val.isEmpty()) return;

        // Constraint: Prevent leading zeros
        if (currentInput.isEmpty() && val.equals("0")) {
            showInputError();
            return;
        }

        int maxSongs = selectedCategoryCount;
        int maxChars = String.valueOf(maxSongs).length();

        if (currentInput.length() < maxChars) {
            String nextInput = currentInput + val;
            try {
                // Constraint: Check if current typing exceeds max songs
                if (Integer.parseInt(nextInput) <= maxSongs) {
                    currentInput = nextInput;
                    updateDisplay();
                } else {
                    showInputError(); // Feedback if number is too high
                }
            } catch (NumberFormatException ignored) {
                showInputError();
            }
        } else {
            showInputError(); // Feedback if max characters reached
        }
    }

    // =========================================================
    // CLAVIER PHYSIQUE / TÉLÉCOMMANDE
    // =========================================================

    private HardwareKeys.Registration hardwareKeys;

    /**
     * Les chiffres tapés au clavier physique ou à la télécommande alimentent
     * la même saisie que le pavé numérique, sans ouvrir de clavier virtuel.
     */
    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() == null) return;

        hardwareKeys = HardwareKeys.attach(getActivity(), new HardwareKeys.Handler() {
            @Override
            public void onDigit(int digit) {
                appendDigit(String.valueOf(digit));
            }

            @Override
            public void onBackspace() {
                backspaceAction();
            }

            @Override
            public void onConfirm() {
                validateAndOpenSong();
            }
        });
    }

    @Override
    public void onPause() {
        if (hardwareKeys != null) {
            hardwareKeys.detach();
            hardwareKeys = null;
        }
        super.onPause();
    }

    private final Runnable resetColorRunnable = () -> {
        if (binding != null) {
            binding.tvSongNumber.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.blue)
            );
        }
    };

    /**
     * Shows a visual feedback (shake + red color)
     * when input is invalid or exceeds max.
     */
    private void showInputError() {

        // Animation
        Animation shake = AnimationUtils.loadAnimation(
                requireContext(),
                android.R.anim.fade_in
        );

        binding.tvSongNumber.startAnimation(shake);

        // Rouge temporaire
        binding.tvSongNumber.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.danger)
        );

        // Annule anciens callbacks
        binding.tvSongNumber.removeCallbacks(resetColorRunnable);

        // Revenir à la couleur d'origine
        binding.tvSongNumber.postDelayed(
                resetColorRunnable,
                500
        );
    }

    /**
     * Validates input and opens the corresponding song activity.
     */
    private void validateAndOpenSong() {
        if (currentInput.isEmpty()) return;

        if (selectedCategory == null || selectedCategory.isEmpty()) {
            Toast.makeText(requireContext(), R.string.common_mifidiana_sokajy, Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            int number = Integer.parseInt(currentInput);
            Song song = service.getSongByNumberAndCategory(number, selectedCategory);

            if (song != null) {
                SongDetailActivity.open(requireContext(), song.getId(), song.getTitle());
                // Reset after successful open
                currentInput = "";
                updateDisplay();
            } else {
                showInputError();
                Toast.makeText(requireContext(), R.string.common_tsy_hita, Toast.LENGTH_SHORT).show();
            }
        } catch (NumberFormatException e) {
            e.printStackTrace();
        }
    }

    private void backspaceAction() {
        if (!currentInput.isEmpty()) {
            currentInput = currentInput.substring(0, currentInput.length() - 1);
            updateDisplay();
        }
    }

    /**
     * Charge les catégories en une seule requête de fond, puis installe la
     * liste, la catégorie par défaut et le sélecteur. Évite plusieurs lectures
     * DB sur le thread principal à chaque affichage de l'onglet.
     */
    private void loadCategoriesAndSetup() {
        startListSkeleton();

        final FihiranaService backgroundService =
                new FihiranaService(requireContext().getApplicationContext());

        new Thread(() -> {
            final List<String> categories = backgroundService.getCategories();
            final int defaultIndex = categories == null || categories.isEmpty()
                    ? -1 : Math.min(categories.size() - 1, 2);
            final String defaultCategory = defaultIndex >= 0
                    ? categories.get(defaultIndex) : "";
            final int defaultCount = defaultCategory.isEmpty()
                    ? 0 : backgroundService.getSongCountByCategory(defaultCategory);

            if (getActivity() == null) return;
            getActivity().runOnUiThread(() -> {
                if (binding == null || categories == null) return;

                CategoryAdapter adapter = new CategoryAdapter(categories, category -> {
                    Intent intent = new Intent(requireContext(), SongListActivity.class);
                    intent.putExtra("category", category);
                    startActivity(intent);
                });
                binding.recyclerCategories.setAdapter(adapter);
                stopListSkeleton();

                if (!defaultCategory.isEmpty()) {
                    selectedCategory = defaultCategory;
                    selectedCategoryCount = defaultCount;
                    binding.tvCategorySelected.setText(defaultCategory);
                    binding.tvSongCount.setText(
                            getString(R.string.common_song_count, defaultCount));
                }

                setupCategorySelector(categories);
            });
        }).start();
    }

    private void setupCategorySelector(List<String> categories) {
        if (categories == null || categories.isEmpty()) return;

        binding.btnSelectCategory.setOnClickListener(v -> {
            PopupMenu popup = new PopupMenu(requireContext(), v);
            for (String cat : categories) {
                popup.getMenu().add(cat);
            }

            popup.setOnMenuItemClickListener(item -> {
                selectedCategory = item.getTitle().toString();
                binding.tvCategorySelected.setText(selectedCategory);
                currentInput = "";
                updateDisplay();
                updateSongCount();
                return true;
            });
            popup.show();
        });
    }

    private void updateSongCount() {
        if (!selectedCategory.isEmpty()) {
            selectedCategoryCount = service.getSongCountByCategory(selectedCategory);
            binding.tvSongCount.setText(
                    getString(R.string.common_song_count, selectedCategoryCount));
        }
    }

    private void updateDisplay() {
        binding.tvSongNumber.setText(currentInput.isEmpty() ? "---" : currentInput);

        boolean hasInput = !currentInput.isEmpty();
        binding.btnValidate.setEnabled(hasInput);
        binding.btnValidate.setAlpha(hasInput ? 1.0f : 0.5f);

        // Make the textview clickable only when there is input
        binding.tvSongNumber.setClickable(hasInput);
    }

    private void setupRecyclerView() {
        // Téléphone : 2 colonnes. Tablette / TV : la liste occupe la moitié
        // droite de l'écran. Les cartes sont carrées : on vise donc des
        // colonnes d'environ 180dp pour qu'elles ne s'étirent pas en
        // rectangles, et on en affiche 3 sur un grand écran.
        float paneWidth = RemoteUi.screenWidthDp(requireContext()) * 0.55f;
        int span = RemoteUi.columnsFor(requireContext(), paneWidth, 180f, 2, 4);
        GridLayoutManager layoutManager = new GridLayoutManager(requireContext(), span);
        binding.recyclerCategories.setLayoutManager(layoutManager);
        binding.recyclerCategories.setHasFixedSize(true);
    }

    /**
     * Tablette / TV : deux zones côte à côte. À gauche la saisie (barre des
     * catégories et pavé numérique, donc exactement la même largeur), à
     * droite la liste des catégories. Plus rien n'occupe toute la largeur.
     * Sur téléphone, l'écran reste empilé comme avant.
     */
    private void applyLargeScreenLayout() {
        if (binding == null) return;

        final Context context = requireContext();
        if (!RemoteUi.isWide(context)) return;

        final LinearLayout content = binding.fihiranaContent;

        // Déjà réorganisé : la racine ne contient plus que la ligne à deux zones.
        if (content.getChildCount() == 1
                && content.getChildAt(0) instanceof LinearLayout) {
            return;
        }

        final List<View> children = new ArrayList<>();
        while (content.getChildCount() > 0) {
            children.add(content.getChildAt(0));
            content.removeViewAt(0);
        }
        if (children.size() < 6) {
            // Structure inattendue : on remet tout en place, rien n'est cassé.
            for (View child : children) content.addView(child);
            return;
        }

        // Le dernier bloc est la section « liste des catégories ».
        final View listSection = children.remove(children.size() - 1);

        final LinearLayout leftPane = new LinearLayout(context);
        leftPane.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout rightPane = new LinearLayout(context);
        rightPane.setOrientation(LinearLayout.VERTICAL);

        // Barre de catégorie, compteur et pavé numérique : mêmes marges, donc
        // mêmes largeurs (le pavé n'est plus centré ni rétréci).
        for (View child : children) leftPane.addView(child);

        if (listSection.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams lp =
                    (LinearLayout.LayoutParams) listSection.getLayoutParams();
            lp.topMargin = 0;
            listSection.setLayoutParams(lp);
        }
        rightPane.addView(listSection);

        final LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);

        final int gap = context.getResources()
                .getDimensionPixelSize(R.dimen.home_card_gap);

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f);
        rightLp.setMarginStart(gap);

        row.addView(leftPane, leftLp);
        row.addView(rightPane, rightLp);

        content.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    // =========================================================
    // SKELETON DE CHARGEMENT (liste grise pulsée)
    // =========================================================

    /** Affiche le skeleton de la liste et masque le RecyclerView. */
    private void startListSkeleton() {
        binding.skeletonCategories.getRoot().setVisibility(View.VISIBLE);
        binding.recyclerCategories.setVisibility(View.INVISIBLE);

        android.view.animation.Animation pulse =
                android.view.animation.AnimationUtils.loadAnimation(
                        requireContext(), R.anim.skeleton_pulse);
        binding.skeletonCategories.getRoot().startAnimation(pulse);
    }

    /** Masque le skeleton et révèle la liste réelle. */
    private void stopListSkeleton() {
        binding.skeletonCategories.getRoot().clearAnimation();
        binding.skeletonCategories.getRoot().setVisibility(View.GONE);
        binding.recyclerCategories.setVisibility(View.VISIBLE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}