package com.fa.baiboly.ui.about;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.fa.baiboly.BuildConfig;
import com.fa.baiboly.R;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.databinding.ActivityAboutBinding;
import com.fa.baiboly.databinding.ItemAboutFeatureBinding;

import java.util.ArrayList;
import java.util.List;

/**
 * Page « Mombamomba » (à propos), remplaçante du dialog historique :
 * présentation de l'application, liste de ses fonctions, coordonnées de
 * contact et informations de version.
 *
 * Les coordonnées (mail, nom du développeur, site) ne sont PAS écrites
 * dans le code : elles viennent de local.properties, injectées en
 * BuildConfig à la compilation. Ce fichier est ignoré par git, donc rien
 * de personnel n'est publié. Si un champ est vide, sa ligne est masquée.
 */
public class AboutActivity extends AppCompatActivity {

    private ActivityAboutBinding binding;

    /** Coordonnées lues à la compilation depuis local.properties. */
    private final String contactEmail = BuildConfig.CONTACT_EMAIL.trim();
    private final String developerName = BuildConfig.DEVELOPER_NAME.trim();
    private final String websiteUrl = BuildConfig.WEBSITE_URL.trim();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);
        super.onCreate(savedInstanceState);

        binding = ActivityAboutBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        com.fa.baiboly.ui.common.GlassTopBar.install(this, binding.getRoot());

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        setupVersion();
        setupFeatures();
        setupContact();
    }

    // =========================================================
    // VERSION
    // =========================================================

    private void setupVersion() {
        String versionName = BuildConfig.VERSION_NAME;
        long versionCode = BuildConfig.VERSION_CODE;

        binding.textVersion.setText(
                getString(R.string.about_version_prefix, versionName));
        binding.textVersionInfo.setText(
                getString(R.string.about_version_info, versionName, versionCode));
    }

    // =========================================================
    // FONCTIONNALITÉS
    // =========================================================

    private void setupFeatures() {
        List<Feature> features = new ArrayList<>();
        features.add(new Feature(R.drawable.ic_bible, "Baiboly",
                "Vakio ny boky sy toko rehetra, karohy ny teny ao anatin'ny Baiboly"));
        features.add(new Feature(R.drawable.ic_prayer, "Mofonaina",
                "Vakiteny isan'andro, kalandrie isam-bolana, Aina sy Fahasalamana"));
        features.add(new Feature(R.drawable.ic_music_note, "Fihirana",
                "Tononkira, solfa ary onjam-peo ho an'ny fivoriana"));
        features.add(new Feature(R.drawable.ic_event, "Litorjia sy Fandaharana",
                "Fandaharana fivoriana, litorjia ary fanarahana ny lesona"));
        features.add(new Feature(R.drawable.ic_note, "Fanamarihana",
                "Soraty sy tehirizo ny hevitrao amin'ny andininy tianao"));
        features.add(new Feature(R.drawable.ic_dictionary, "Diksionera Baiboly",
                "Hazavaina ny teny sarotra hita ao amin'ny Soratra Masina"));
        features.add(new Feature(R.drawable.ic_ai_chat, "Fanazavana amin'ny IA",
                "Fanazavana andininy sy teny, amin'ny fiteny sy fomba safidinao"));
        features.add(new Feature(R.drawable.ic_transfer, "Transferto (WiFi)",
                "Finday roa mifampizara data tsy mila Internet"));
        features.add(new Feature(R.drawable.ic_download, "Fanavaozana",
                "Sintomy avy ao anatin'ny application ny votoaty vaovao"));

        LayoutInflater inflater = LayoutInflater.from(this);

        for (Feature feature : features) {
            ItemAboutFeatureBinding row = ItemAboutFeatureBinding
                    .inflate(inflater, binding.featuresContainer, false);

            row.featureIcon.setImageResource(feature.iconRes);
            row.featureTitle.setText(feature.title);
            row.featureDescription.setText(feature.description);

            binding.featuresContainer.addView(row.getRoot());
        }
    }

    private static final class Feature {
        final int iconRes;
        final String title;
        final String description;

        Feature(int iconRes, String title, String description) {
            this.iconRes = iconRes;
            this.title = title;
            this.description = description;
        }
    }

    // =========================================================
    // CONTACT
    // =========================================================

    private void setupContact() {
        boolean hasEmail = !contactEmail.isEmpty();
        boolean hasWebsite = !websiteUrl.isEmpty();

        // Sans aucune coordonnée configurée, la section reste cachée.
        if (!hasEmail && !hasWebsite) return;

        binding.contactSection.setVisibility(View.VISIBLE);

        if (hasEmail) {
            binding.textEmail.setText(contactEmail);
            binding.rowEmail.setVisibility(View.VISIBLE);
            binding.rowEmail.setOnClickListener(v -> sendEmail());
            // Appui long : copie l'adresse (utile si aucune appli mail).
            binding.rowEmail.setOnLongClickListener(v -> {
                copyEmail();
                return true;
            });
        } else {
            binding.rowEmail.setVisibility(View.GONE);
        }

        if (hasWebsite) {
            binding.textWebsite.setText(websiteUrl);
            binding.rowWebsite.setVisibility(View.VISIBLE);
            binding.rowWebsite.setOnClickListener(v -> openWebsite());
        } else {
            binding.rowWebsite.setVisibility(View.GONE);
        }
    }

    /** Ouvre l'application mail avec l'adresse de contact préremplie. */
    private void sendEmail() {
        Intent intent = new Intent(Intent.ACTION_SENDTO);
        intent.setData(Uri.parse("mailto:" + Uri.encode(contactEmail)));
        intent.putExtra(Intent.EXTRA_SUBJECT,
                "Baiboly Malagasy " + BuildConfig.VERSION_NAME);

        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            // Aucune application mail installée : on copie l'adresse.
            copyEmail();
        }
    }

    private void copyEmail() {
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);

        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Mailaka", contactEmail));
            Toast.makeText(this, getString(R.string.about_email_saved, contactEmail),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void openWebsite() {
        String url = websiteUrl;
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }

        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.about_tsy_misy_navigateur_hita, Toast.LENGTH_SHORT).show();
        }
    }
}
