package com.fa.baiboly.ui.baiboly;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.GridLayoutManager;

import com.fa.baiboly.R;
import com.fa.baiboly.databinding.FragmentBaibolyBinding;
import com.fa.baiboly.models.Book;
import com.fa.baiboly.data.bible.BibleService;
import com.fa.baiboly.ui.common.RemoteUi;
import com.fa.baiboly.ui.common.UiUtils;
import com.fa.baiboly.ui.verses.VersesActivity; // Assurez-vous que l'import est correct

import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public class BaibolyFragment extends Fragment {

    private FragmentBaibolyBinding binding;
    private BibleService bibleService;

    private final Executor executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {
        binding = FragmentBaibolyBinding.inflate(inflater, container, false);
        bibleService = new BibleService(requireContext());
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Afficher skeleton immédiatement (perception de chargement)
        startSkeleton();

        // Tablette / TV : mise en page large (champ de référence compact).
        applyLargeScreenLayout();

        // Champ de référence : même verre flouté que les cartes.
        // Posté : la photo de fond de l'écran est posée sur la racine juste
        // avant, et la vue doit déjà avoir sa taille pour aligner le flou.
        view.post(() -> {
            if (binding != null) {
                com.fa.baiboly.ui.common.AppBackgrounds
                        .applyGlassSurface(binding.inputGlass, 28f);
            }
        });

        // Configuration du bouton "Check" (endIcon) du TextInputLayout
        binding.layoutInput.setEndIconOnClickListener(v -> {
            String reference = binding.inputReference.getText().toString().trim();
            if (!reference.isEmpty()) {
                lancerLectureDirecte(reference);
            } else {
                binding.layoutInput.setError(getString(R.string.baiboly_error_reference));
            }
        });

        // ⌨ Lancer aussi la recherche avec la touche "Entrée" du clavier
        binding.inputReference.setOnEditorActionListener((v, actionId, event) -> {
            String reference = binding.inputReference.getText().toString().trim();
            if (!reference.isEmpty()) {
                lancerLectureDirecte(reference);
            }
            return true;
        });

        // Charger les livres
        loadBooks();
    }

    // =========================================================
    // SKELETON DE CHARGEMENT (deux colonnes de lignes grises)
    // =========================================================

    /** Affiche le skeleton (avec pulse) et masque les listes réelles. */
    private void startSkeleton() {
        binding.skeletonBooks.getRoot().setVisibility(View.VISIBLE);
        binding.booksContainer.setVisibility(View.INVISIBLE);
        binding.progressBar.setVisibility(View.GONE);

        android.view.animation.Animation pulse =
                android.view.animation.AnimationUtils.loadAnimation(
                        requireContext(), R.anim.skeleton_pulse);
        binding.skeletonBooks.getRoot().startAnimation(pulse);
    }

    /** Masque le skeleton et révèle les listes de livres. */
    private void stopSkeleton() {
        binding.skeletonBooks.getRoot().clearAnimation();
        binding.skeletonBooks.getRoot().setVisibility(View.GONE);
        binding.booksContainer.setVisibility(View.VISIBLE);
    }

    private void loadBooks() {
        executor.execute(() -> {
            // Chargement en background
            List<Book> oldTestament = bibleService.getBooks("AT", "mg");
            List<Book> newTestament = bibleService.getBooks("NT", "mg");

            mainHandler.post(() -> {
                if (binding == null) return;

                // Masque le skeleton : les vraies listes prennent le relais
                stopSkeleton();

                // Colonnes de livres par testament : 1 sur téléphone, 2 à 3
                // sur tablette / TV.
                final int span = testamentSpan();

                // Adapters
                BookAdapter oldAdapter = new BookAdapter(oldTestament, this::onBookSelected);
                BookAdapter newAdapter = new BookAdapter(newTestament, this::onBookSelected);

                // UI OLD TESTAMENT (Scroll indépendant géré par le layout XML sans NestedScrollView)
                binding.recyclerOld.setLayoutManager(new GridLayoutManager(requireContext(), span));
                binding.recyclerOld.setAdapter(oldAdapter);
                binding.recyclerOld.setHasFixedSize(true);

                // UI NEW TESTAMENT
                binding.recyclerNew.setLayoutManager(new GridLayoutManager(requireContext(), span));
                binding.recyclerNew.setAdapter(newAdapter);
                binding.recyclerNew.setHasFixedSize(true);

                // Cacher loader
                binding.progressBar.setVisibility(View.GONE);
            });
        });
    }

    /**
     * Tablette / TV : le champ de référence devient une pilule centrée (une
     * barre étirée sur 1000dp n'a aucun sens) et les testaments affichent
     * plusieurs colonnes de livres. Aucun effet sur téléphone.
     */
    private void applyLargeScreenLayout() {
        if (binding == null) return;

        android.content.Context context = requireContext();
        if (!RemoteUi.isWide(context)) return;

        int width = Math.min(UiUtils.dp(context, 680),
                Math.round(UiUtils.dp(context, RemoteUi.screenWidthDp(context) * 0.72f)));

        android.view.ViewGroup.LayoutParams params = binding.inputGlass.getLayoutParams();
        if (params instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) params;
            lp.width = width;
            lp.gravity = android.view.Gravity.CENTER_HORIZONTAL;
            binding.inputGlass.setLayoutParams(lp);
        }
    }

    /** Colonnes de livres dans chaque testament (1 sur téléphone). */
    private int testamentSpan() {
        float perTestament = RemoteUi.screenWidthDp(requireContext()) / 2f;
        return RemoteUi.columnsFor(requireContext(), perTestament, 260f, 1, 3);
    }

    /**
     * Appelé lors du clic sur le bouton "Check"
     */
    private void lancerLectureDirecte(String reference) {
        // Optionnel : masquer l'erreur si elle était affichée
        binding.layoutInput.setError(null);

        // Lancement de l'Activity comme demandé
        Intent intent = new Intent(requireContext(), VersesActivity.class);
        intent.putExtra("reading", reference); // On passe la chaîne saisie (ex: "Gen 1:1")
        startActivity(intent);
    }

    /**
     * Appelé lors du clic sur un livre de la liste
     */
    private void onBookSelected(Book book) {
        Bundle bundle = new Bundle();
        bundle.putSerializable("book", book);

        NavController navController = Navigation.findNavController(requireView());
        navController.navigate(R.id.navigation_chapter, bundle);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}