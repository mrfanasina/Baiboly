package com.fa.baiboly.ui.dictionary;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.viewpager2.adapter.FragmentStateAdapter;

import com.fa.baiboly.models.DictionaryEntry;

import java.util.List;

/**
 * ViewPager2 du dictionnaire : une fiche par page, dans l'ordre alphabétique
 * de la liste. Les ids stables évitent de recréer les fiches quand le pager
 * se réattache.
 */
public class DictionaryPagerAdapter extends FragmentStateAdapter {

    private final List<DictionaryEntry> entries;

    public DictionaryPagerAdapter(@NonNull FragmentActivity activity,
                                  List<DictionaryEntry> entries) {
        super(activity);
        this.entries = entries;
    }

    @NonNull
    @Override
    public Fragment createFragment(int position) {
        DictionaryEntry entry = entries.get(position);
        return DictionaryPageFragment.newInstance(entry.getId(), position);
    }

    @Override
    public int getItemCount() {
        return entries.size();
    }

    @Override
    public long getItemId(int position) {
        return entries.get(position).getId();
    }

    @Override
    public boolean containsItem(long itemId) {
        for (DictionaryEntry entry : entries) {
            if (entry.getId() == itemId) {
                return true;
            }
        }
        return false;
    }
}
