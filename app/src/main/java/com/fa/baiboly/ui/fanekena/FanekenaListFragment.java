package com.fa.baiboly.ui.fanekena;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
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
import com.fa.baiboly.data.fanekena.FanekenaService;
import com.fa.baiboly.databinding.FragmentHubListBinding;
import com.fa.baiboly.models.Fanekena;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Page « Fanekena » du hub : la liste des fanekem-pinoana, filtrable par
 * code, titre ou texte. Un tap ouvre le credo complet.
 */
public class FanekenaListFragment extends Fragment {

    private FragmentHubListBinding binding;
    private CodeAdapter adapter;

    private final List<Fanekena> allItems = new ArrayList<>();
    private final List<Fanekena> shownItems = new ArrayList<>();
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

        binding.etHubSearch.setHint(R.string.hub_fanekena_search_hint);
        binding.textHubEmpty.setText(R.string.hub_fanekena_empty);

        adapter = new CodeAdapter(shownItems, code -> {
            Intent intent = new Intent(requireContext(), FanekenaActivity.class);
            intent.putExtra("code", code);
            startActivity(intent);
        });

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

        loadItems();
    }

    private void loadItems() {
        binding.textHubCount.setText(R.string.common_miandry_2);

        final Context appContext = requireContext().getApplicationContext();
        executor.execute(() -> {
            FanekenaService service = new FanekenaService(appContext);
            List<String> codes = service.getCodes();
            Map<String, String> texts = service.getTexts();
            Map<String, String> titres = service.getTitres();

            List<Fanekena> items = new ArrayList<>();
            for (String code : codes) {
                items.add(new Fanekena(0, code, texts.get(code), titres.get(code)));
            }

            mainHandler.post(() -> {
                if (binding == null || !isAdded()) return;

                allItems.clear();
                allItems.addAll(items);
                applyFilter(binding.etHubSearch.getText().toString());
            });
        });
    }

    /** CodeAdapter garde la liste par référence : on la vide/remplit puis
     *  on notifie, sans recréer d'adaptateur à chaque lettre. */
    private void applyFilter(String query) {
        if (binding == null) return;

        String q = query == null ? "" : query.trim().toLowerCase();

        shownItems.clear();
        for (Fanekena item : allItems) {
            if (q.isEmpty() || matches(item, q)) {
                shownItems.add(item);
            }
        }
        adapter.notifyDataSetChanged();

        boolean empty = shownItems.isEmpty();
        binding.recyclerHub.setVisibility(empty ? View.GONE : View.VISIBLE);
        binding.textHubEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);

        int shown = q.isEmpty() ? allItems.size() : shownItems.size();
        binding.textHubCount.setText(getString(R.string.hub_count_fanekena_found, shown));
    }

    private static boolean matches(Fanekena item, String q) {
        String code = item.getCode();
        String title = CodeAdapter.getItemTitle(item);
        String text = item.getText();
        return (code != null && code.toLowerCase().contains(q))
                || (title != null && title.toLowerCase().contains(q))
                || (text != null && text.toLowerCase().contains(q));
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
