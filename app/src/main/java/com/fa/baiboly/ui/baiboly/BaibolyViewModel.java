package com.fa.baiboly.ui.baiboly;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

/** ViewModel minimal de l'onglet Baiboly (texte d'en-tête). */
public class BaibolyViewModel extends ViewModel {

    private final MutableLiveData<String> mText;

    public BaibolyViewModel() {
        mText = new MutableLiveData<>();
        mText.setValue("Baiboly");
    }

    public LiveData<String> getText() {
        return mText;
    }
}