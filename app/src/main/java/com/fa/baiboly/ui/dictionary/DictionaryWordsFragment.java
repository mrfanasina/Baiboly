package com.fa.baiboly.ui.dictionary;

import android.os.Bundle;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.fa.baiboly.R;
import com.fa.baiboly.data.dictionary.DictionaryService;
import com.fa.baiboly.databinding.FragmentHubListBinding;
import com.fa.baiboly.models.DictionaryEntry;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Page « Diksionera » du hub : la liste complète des mots avec un filtre
 * de recherche instantané. Un tap ouvre la fiche détaillée stylée.
 */
public class DictionaryWordsFragment extends Fragment {

    private FragmentHubListBinding binding;
    private DictionaryAdapter adapter;

    private final List<DictionaryEntry> allEntries = new ArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentHubListBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        binding.etHubSearch.setHint(R.string.dictionary_list_hikaroka_teny);
        binding.textHubEmpty.setText(R.string.dictionary_list_tsy_misy_teny_hita);

        adapter = new DictionaryAdapter(
                entry -> DictionaryDetailActivity.open(requireContext(), entry.getId()));

        binding.recyclerHub.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recyclerHub.setAdapter(adapter);

        binding.etHubSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilter(s == null ? "" : s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        loadEntries();
    }

    private void loadEntries() {
        binding.textHubCount.setText(R.string.common_miandry_2);

        final Context appContext = requireContext().getApplicationContext();
        executor.execute(() -> {
            final List<DictionaryEntry> entries =
                    DictionaryService.get(appContext).getAll();

            mainHandler.post(() -> {
                if (binding == null || !isAdded()) return;

                allEntries.clear();
                allEntries.addAll(entries);
                applyFilter(binding.etHubSearch.getText().toString());
            });
        });
    }

    private void applyFilter(String query) {
        if (binding == null) return;

        String q = query == null ? "" : query.trim().toLowerCase();

        List<DictionaryEntry> filtered = new ArrayList<>();
        for (DictionaryEntry entry : allEntries) {
            if (q.isEmpty() || matches(entry, q)) {
                filtered.add(entry);
            }
        }

        adapter.submit(filtered);

        boolean empty = filtered.isEmpty();
        binding.recyclerHub.setVisibility(empty ? View.GONE : View.VISIBLE);
        binding.textHubEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);

        int shown = q.isEmpty() ? allEntries.size() : filtered.size();
        binding.textHubCount.setText(
                getString(R.string.hub_count_words_found, shown));
    }

    private static boolean matches(DictionaryEntry entry, String q) {
        String headword = entry.getHeadword();
        String norm = entry.getHeadwordNorm();
        return (headword != null && headword.toLowerCase().contains(q))
                || (norm != null && norm.toLowerCase().contains(q));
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
