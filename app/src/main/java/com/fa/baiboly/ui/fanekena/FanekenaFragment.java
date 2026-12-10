package com.fa.baiboly.ui.fanekena;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;

import com.fa.baiboly.R;
import com.fa.baiboly.data.fanekena.FanekenaService;
import com.fa.baiboly.databinding.FragmentFanekenaBinding;
import com.fa.baiboly.models.Fanekena;
import com.fa.baiboly.ui.common.RemoteUi;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Fragment handling song selection via a numeric keypad and category selector.
 */
public class FanekenaFragment extends Fragment {

    private FragmentFanekenaBinding binding;
    private FanekenaService service;
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {
        binding = FragmentFanekenaBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        service = new FanekenaService(requireContext());
        setupRecyclerView();
        loadCategories();
    }


    private void setupRecyclerView() {
        // Grand écran : 2 à 3 colonnes de credos au lieu d'une seule liste
        // étirée sur toute la largeur. Téléphone : une colonne, comme avant.
        int span = RemoteUi.columnsFor(requireContext(),
                RemoteUi.screenWidthDp(requireContext()), 460f, 1, 3);
        GridLayoutManager layoutManager = new GridLayoutManager(requireContext(), span);
        binding.recyclerCode.setLayoutManager(layoutManager);
        binding.recyclerCode.setHasFixedSize(true);
    }

    private void loadCategories() {
        startListSkeleton();

        // Chargement DB sur un thread à part : le skeleton reste visible
        // pendant la réponse, puis la liste réelle le remplace.
        new Thread(() -> {
            List<String> codes = service.getCodes();

            // Textes des credos, pour afficher un extrait dans la liste
            Map<String, String> texts = service.getTexts();

            // Titres des credos (colonne titre)
            Map<String, String> titres = service.getTitres();

            if (getActivity() == null) return;
            getActivity().runOnUiThread(() -> {
                if (binding == null) return;

                List<Fanekena> items = new ArrayList<>();
                for (String code : codes) {
                    items.add(new Fanekena(0, code, texts.get(code), titres.get(code)));
                }

                CodeAdapter adapter = new CodeAdapter(items, code -> {
                    Intent intent = new Intent(requireContext(), FanekenaActivity.class);
                    intent.putExtra("code", code);
                    startActivity(intent);
                });
                binding.recyclerCode.setAdapter(adapter);

                stopListSkeleton();
            });
        }).start();
    }

    // =========================================================
    // SKELETON DE CHARGEMENT (liste grise pulsée)
    // =========================================================

    /** Affiche le skeleton de la liste et masque le RecyclerView. */
    private void startListSkeleton() {
        binding.skeletonCodes.getRoot().setVisibility(View.VISIBLE);
        binding.recyclerCode.setVisibility(View.INVISIBLE);

        android.view.animation.Animation pulse =
                android.view.animation.AnimationUtils.loadAnimation(
                        requireContext(), R.anim.skeleton_pulse);
        binding.skeletonCodes.getRoot().startAnimation(pulse);
    }

    /** Masque le skeleton et révèle la liste réelle. */
    private void stopListSkeleton() {
        binding.skeletonCodes.getRoot().clearAnimation();
        binding.skeletonCodes.getRoot().setVisibility(View.GONE);
        binding.recyclerCode.setVisibility(View.VISIBLE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}