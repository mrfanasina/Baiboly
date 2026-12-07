package com.fa.baiboly.ui.fihirana;

import android.content.Context;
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
import com.fa.baiboly.data.fihirana.FihiranaService;
import com.fa.baiboly.databinding.FragmentHubListBinding;
import com.fa.baiboly.models.Song;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Page « Fihirana » du hub : tous les chants, avec un filtre instantané sur
 * le numéro et le titre. Un tap ouvre le chant dans le lecteur.
 */
public class SongBrowserFragment extends Fragment {

    private FragmentHubListBinding binding;
    private SongAdapter adapter;

    private final List<Song> allSongs = new ArrayList<>();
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

        binding.etHubSearch.setHint(R.string.hub_song_search_hint);
        binding.textHubEmpty.setText(R.string.hub_song_empty);

        adapter = new SongAdapter(new ArrayList<>(), song ->
                SongDetailActivity.open(requireContext(), song.getId(), song.getTitle()));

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

        loadSongs();
    }

    private void loadSongs() {
        binding.textHubCount.setText(R.string.common_miandry_2);

        final Context appContext = requireContext().getApplicationContext();
        executor.execute(() -> {
            final List<Song> songs = new FihiranaService(appContext).getAllSongs();

            // Tous les recueils sont mélangés : on regroupe par sokajy,
            // puis par numéro, pour une lecture cohérente.
            songs.sort(Comparator
                    .comparing((Song s) -> s.getCategory() == null
                            ? "" : s.getCategory().toLowerCase())
                    .thenComparingInt(Song::getNumber));

            mainHandler.post(() -> {
                if (binding == null || !isAdded()) return;

                allSongs.clear();
                allSongs.addAll(songs);
                applyFilter(binding.etHubSearch.getText().toString());
            });
        });
    }

    private void applyFilter(String query) {
        if (binding == null) return;

        String q = query == null ? "" : query.trim().toLowerCase();

        List<Song> filtered = new ArrayList<>();
        for (Song song : allSongs) {
            if (q.isEmpty() || matches(song, q)) {
                filtered.add(song);
            }
        }

        adapter.updateList(filtered);

        boolean empty = filtered.isEmpty();
        binding.recyclerHub.setVisibility(empty ? View.GONE : View.VISIBLE);
        binding.textHubEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);

        int shown = q.isEmpty() ? allSongs.size() : filtered.size();
        binding.textHubCount.setText(getString(R.string.hub_count_songs_found, shown));
    }

    private static boolean matches(Song song, String q) {
        String title = song.getTitle();
        String number = String.valueOf(song.getNumber());
        return (title != null && title.toLowerCase().contains(q))
                || number.contains(q);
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
