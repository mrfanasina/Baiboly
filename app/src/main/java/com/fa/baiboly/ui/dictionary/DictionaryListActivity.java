package com.fa.baiboly.ui.dictionary;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import com.fa.baiboly.R;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.databinding.ActivityDictionaryListBinding;
import com.fa.baiboly.ui.fanekena.FanekenaListFragment;
import com.fa.baiboly.ui.fihirana.SongBrowserFragment;
import com.google.android.material.tabs.TabLayoutMediator;

import java.util.Arrays;
import java.util.List;

/**
 * « Diksionera Baiboly » : un hub à onglets, balayable à gauche / à droite.
 *
 * <p>La barre d'onglets montre toujours les sections voisines (Diksionera,
 * Fihirana, Fanekena) : on voit ce qui va s'afficher avant même de swiper.
 * Chaque page garde sa propre recherche instantanée.</p>
 */
public class DictionaryListActivity extends AppCompatActivity {

    private ActivityDictionaryListBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);
        super.onCreate(savedInstanceState);

        binding = ActivityDictionaryListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        com.fa.baiboly.ui.common.GlassTopBar.install(this, binding.getRoot());

        binding.toolbar.setNavigationOnClickListener(v -> finish());

        final List<Fragment> pages = Arrays.asList(
                new DictionaryWordsFragment(),
                new SongBrowserFragment(),
                new FanekenaListFragment());

        binding.pagerHub.setAdapter(new HubPagerAdapter(this, pages));
        // Les pages voisines sont prêtes : le swipe montre leur contenu
        // immédiatement, sans écran vide.
        binding.pagerHub.setOffscreenPageLimit(1);

        new TabLayoutMediator(binding.tabHub, binding.pagerHub,
                (tab, position) -> tab.setText(tabTitle(position))).attach();

        binding.pagerHub.registerOnPageChangeCallback(
                new ViewPager2.OnPageChangeCallback() {
                    @Override
                    public void onPageSelected(int position) {
                        binding.toolbarTitle.setText(tabTitle(position));
                    }
                });

        binding.toolbarTitle.setText(tabTitle(0));
    }

    /** Libellé de chaque section (aussi utilisé comme titre de la barre). */
    private int tabTitle(int position) {
        if (position == 1) return R.string.song_detail_fihirana;
        if (position == 2) return R.string.hub_tab_fanekena;
        return R.string.hub_tab_dictionary;
    }

    /** Adaptateur des trois pages balayables. */
    private static class HubPagerAdapter extends FragmentStateAdapter {

        private final List<Fragment> pages;

        HubPagerAdapter(@NonNull AppCompatActivity activity, List<Fragment> pages) {
            super(activity);
            this.pages = pages;
        }

        @NonNull
        @Override
        public Fragment createFragment(int position) {
            return pages.get(position);
        }

        @Override
        public int getItemCount() {
            return pages.size();
        }
    }
}
