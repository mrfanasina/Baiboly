package com.fa.baiboly.ui.download;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.fa.baiboly.R;
import com.fa.baiboly.data.ColorManager;
import com.fa.baiboly.data.download.AppUpdateNotifier;
import com.fa.baiboly.data.download.DownloadHistoryStore;
import com.fa.baiboly.data.download.DownloadQueue;
import com.fa.baiboly.data.download.ServerManifestClient;
import com.fa.baiboly.data.playback.PlaybackStore;
import com.fa.baiboly.databinding.ActivityDownloadCenterBinding;
import com.fa.baiboly.models.DownloadEntry;
import com.fa.baiboly.models.Playback;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Écran centré sur les téléchargements :
 *
 * - Mandeha / miandry : file de téléchargement (plusieurs à la fois,
 *   pause / reprise / annulation) ;
 * - Voasintonà : ce qui est déjà téléchargé, supprimable (sauf contenu
 *   importé dans la base, qui reste pour toujours) ;
 * - Feo voasintona : historique des playbacks téléchargés ;
 * - Misy hisintona : catalogue du serveur, sélection multiple et
 *   « Alaina manontolo ».
 *
 * Hors ligne : rien n'est supprimé. Dès que le serveur répond de nouveau,
 * un téléchargement qui n'y existe plus est retiré (les contenus importés
 * dans la base sont protégés).
 */
public class DownloadCenterActivity extends AppCompatActivity
        implements DownloadQueue.Listener {

    private static final String PREFS = "app_settings";
    private static final String KEY_PENDING_APK = "pending_apk_path";
    private static final String KEY_PENDING_APK_VERSION = "pending_apk_version";

    private ActivityDownloadCenterBinding binding;
    private DownloadHistoryStore historyStore;
    private ServerManifestClient manifestClient;
    private PlaybackStore playbackStore;
    private DownloadQueue queue;

    /** Téléchargements terminés (base locale). */
    private List<DownloadEntry> downloadedList = new ArrayList<>();
    /** Playbacks venus du serveur (historique des feo téléchargés). */
    private List<Playback> playbackList = new ArrayList<>();
    /** Lignes affichées : en-têtes de catégorie + éléments du serveur. */
    private List<DownloadEntry> availableList = new ArrayList<>();
    private final Set<String> selectedUrls = new LinkedHashSet<>();

    /** Paquet de mise à jour de l'app proposé par le manifest (ou null). */
    private DownloadEntry appUpdate;
    private boolean updateDownloading;
    /** Entrée dont l'APK est en cours d'enregistrement vers le dossier choisi. */
    private DownloadEntry pendingSaveEntry;

    /** Suivi du téléchargement de l'APK : octets, total et minuteur. */
    private long updateStartMs;
    private long updateBytes;
    private long updateTotal = -1;
    private final Handler progressHandler = new Handler(Looper.getMainLooper());
    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            if (!updateDownloading) return;
            renderUpdateProgress();
            progressHandler.postDelayed(this, 1000);
        }
    };

    /** Sélecteur de dossier : « Alaina » enregistre l'APK où l'utilisateur veut. */
    private final ActivityResultLauncher<String> saveApkLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.CreateDocument(
                            "application/vnd.android.package-archive"),
                    uri -> {
                        if (uri != null) saveApkTo(uri);
                    });

    /** Écoute du réseau : dès qu'une connexion est disponible, on revérifie. */
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback networkCallback;
    private boolean networkCallbackRegistered;
    /** Évite deux chargements simultanés (création + retour du réseau). */
    private boolean loadingData;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ColorManager.applyGlobalTheme(this);

        WindowManager.LayoutParams params = getWindow().getAttributes();
        params.preferredRefreshRate = 120.0f;
        getWindow().setAttributes(params);

        super.onCreate(savedInstanceState);

        binding = ActivityDownloadCenterBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        com.fa.baiboly.ui.common.GlassTopBar.install(this, binding.getRoot());

        historyStore = new DownloadHistoryStore(this);
        manifestClient = new ServerManifestClient(this);
        playbackStore = new PlaybackStore(this);
        queue = DownloadQueue.get(this);
        queue.addListener(this);

        setSupportActionBar(binding.toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowTitleEnabled(false);
        }
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        // Pull to refresh : recharge le manifest du serveur
        binding.swipeRefresh.setColorSchemeColors(
                androidx.core.content.ContextCompat.getColor(this, R.color.success));
        binding.swipeRefresh.setOnRefreshListener(() -> {
            loadData();
            binding.swipeRefresh.setRefreshing(false);
        });

        // File : vider les lignes terminées
        binding.btnClearFinished.setOnClickListener(v -> queue.clearFinished());

        // Sélection multiple
        binding.btnSelectAll.setOnClickListener(v -> toggleSelectAll());
        binding.btnDownloadAll.setOnClickListener(v -> downloadSelectedOrAll());

        cleanInstalledApk();
        loadData();
        refreshMemoryInfo();
        renderQueue();

        // Mise à jour de l'app : carte en haut de l'écran
        binding.btnUpdateNow.setOnClickListener(v -> {
            if (appUpdate != null && !updateDownloading) installUpdate();
        });
        binding.btnDownloadApk.setOnClickListener(v -> {
            if (appUpdate != null && !updateDownloading) downloadApkToChosenFolder();
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerNetworkWatcher();
    }

    @Override
    protected void onStop() {
        unregisterNetworkWatcher();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        queue.removeListener(this);
        super.onDestroy();
    }

    /** Détecte le retour du réseau et recharge automatiquement le serveur. */
    private void registerNetworkWatcher() {
        if (networkCallbackRegistered) return;
        connectivityManager =
                (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connectivityManager == null) return;

        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull Network network) {
                runOnUiThread(() -> {
                    if (!isFinishing()) loadData();
                });
            }
        };

        try {
            connectivityManager.registerNetworkCallback(
                    new NetworkRequest.Builder()
                            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            .build(),
                    networkCallback);
            networkCallbackRegistered = true;
        } catch (Exception ignored) {
        }
    }

    private void unregisterNetworkWatcher() {
        if (!networkCallbackRegistered || connectivityManager == null) return;
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback);
        } catch (Exception ignored) {
        }
        networkCallbackRegistered = false;
    }
    // =========================================================
    // DONNÉES
    // =========================================================
    private void loadData() {
        if (loadingData) return;
        loadingData = true;

        // Historique local
        downloadedList = historyStore.getAll();
        playbackList = serverPlaybacks();
        renderDownloaded();
        renderPlayback();
        renderQueue();

        new Thread(() -> {
            // Catalogue unique : downloads.json contient l'APK de l'app ET
            // les lectures (perikopa, Aina…), avec le lien de chaque fichier.
            List<DownloadEntry> catalog = new ArrayList<>();
            boolean reachable = false;
            try {
                catalog = manifestClient.fetchDownloads();
                reachable = true;
            } catch (Exception ignored) {
            }

            // Mise à jour de l'APK : update.json (fichier dédié, inchangé).
            DownloadEntry update = null;
            try {
                update = manifestClient.fetchAppUpdate();
            } catch (Exception ignored) {
            }

            final boolean serverOk = reachable;
            final List<DownloadEntry> dataResult = catalog;
            final DownloadEntry updateResult = update;
            runOnUiThread(() -> {
                loadingData = false;
                appUpdate = updateResult;
                applyUpdateCard();

                if (serverOk) {
                    // Le serveur répond : on retire ce qui n'y existe plus
                    // (les contenus importés dans la base sont protégés).
                    Set<String> serverUrls = new HashSet<>();
                    for (DownloadEntry e : dataResult) {
                        if (e.getUrl() != null) serverUrls.add(e.getUrl());
                    }
                    int removed = historyStore.reconcile(serverUrls);
                    if (removed > 0) {
                        downloadedList = historyStore.getAll();
                        renderDownloaded();
                    }
                }

                availableList = withCategoryHeaders(dataResult);
                pruneSelection();
                updateAvailableSection(serverOk);
                renderQueue();
            });
        }).start();
    }

    /**
     * Transforme la liste en lignes affichables : un en-tête par catégorie
     * (downloads.json) suivi de ses éléments.
     */
    private List<DownloadEntry> withCategoryHeaders(List<DownloadEntry> entries) {
        List<DownloadEntry> rows = new ArrayList<>();
        String currentCategory = null;
        for (DownloadEntry entry : entries) {
            String category = entry.getCategoryTitle();
            if (category != null && !category.isEmpty()
                    && !category.equals(currentCategory)) {
                rows.add(DownloadEntry.header(category));
                currentCategory = category;
            }
            rows.add(entry);
        }
        return rows;
    }

    private List<Playback> serverPlaybacks() {
        List<Playback> result = new ArrayList<>();
        for (Playback p : playbackStore.getAllPlaybacks()) {
            if (Playback.SOURCE_SERVER.equals(p.getSource())) result.add(p);
        }
        return result;
    }

    // =========================================================
    // MISE À JOUR DE L'APP (carte en haut)
    // =========================================================

    private void applyUpdateCard() {
        if (appUpdate == null) {
            binding.cardUpdate.setVisibility(View.GONE);
            return;
        }
        // 1 = le serveur publie plus récent, 0 = même version,
        // -1 = la version installée est plus récente (build debug / beta).
        int comparison = appUpdate.compareToInstalled(
                installedVersionCode(), installedVersionName());
        boolean newer = comparison > 0;

        String current = installedVersionName();
        String currentLabel = current.isEmpty() ? "?" : "v" + current;
        // La carte affiche toujours la version présente sur le serveur.
        String serverLabel = AppUpdateNotifier.versionLabel(appUpdate);

        binding.cardUpdate.setVisibility(View.VISIBLE);
        binding.textUpdateVersion.setText(serverLabel);

        if (newer) {
            binding.textUpdateStatus.setVisibility(View.VISIBLE);
            binding.textUpdateStatus.setText(R.string.download_center_update_available);
            binding.textCurrentVersion.setText(getString(
                    R.string.download_center_update_versions,
                    currentLabel, serverLabel));
            binding.layoutUpdateActions.setVisibility(View.VISIBLE);
        } else {
            // Rien à installer : on indique seulement où l'on se situe.
            binding.textUpdateStatus.setVisibility(View.GONE);
            binding.textCurrentVersion.setText(comparison == 0
                    ? getString(R.string.download_center_version_current_stable)
                    : getString(R.string.download_center_version_debug_newer,
                            currentLabel));
            binding.layoutUpdateActions.setVisibility(View.GONE);
        }

        StringBuilder desc = new StringBuilder();
        List<String> notes = newer ? appUpdate.getChangelog() : null;
        if (notes != null && !notes.isEmpty()) {
            for (String note : notes) {
                if (desc.length() > 0) desc.append('\n');
                desc.append("• ").append(note);
            }
            binding.textUpdateDesc.setText(desc.toString());
            binding.textUpdateDesc.setVisibility(View.VISIBLE);
        } else {
            binding.textUpdateDesc.setVisibility(View.GONE);
        }

        if (newer && appUpdate.getSize() > 0) {
            binding.textUpdateSize.setVisibility(View.VISIBLE);
            binding.textUpdateSize.setText(
                    getString(R.string.download_center_size,
                            formatBytes(appUpdate.getSize())));
        } else {
            binding.textUpdateSize.setVisibility(View.GONE);
        }
        binding.btnUpdateNow.setEnabled(!updateDownloading);
        binding.btnUpdateNow.setText(R.string.download_center_havaozina);
        binding.btnDownloadApk.setEnabled(!updateDownloading);
        binding.btnDownloadApk.setText(R.string.common_alaina);
    }

    private int installedVersionCode() {
        try {
            android.content.pm.PackageInfo pi = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            return pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    private String installedVersionName() {
        try {
            android.content.pm.PackageInfo pi = getPackageManager()
                    .getPackageInfo(getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "";
        } catch (Exception e) {
            return "";
        }
    }

    /** Télécharge l'APK depuis le serveur puis lance l'installation. */
    private void installUpdate() {
        if (appUpdate == null) return;
        binding.btnUpdateNow.setEnabled(false);
        binding.btnUpdateNow.setText(R.string.common_miandry_2);
        binding.btnDownloadApk.setEnabled(false);
        beginUpdateProgress();

        final DownloadEntry entry = appUpdate;
        new Thread(() -> {
            File apk = null;
            String error = null;
            try {
                apk = manifestClient.download(entry,
                        (received, total) -> runOnUiThread(
                                () -> onUpdateProgress(received, total)),
                        null);
            } catch (Exception e) {
                error = e.getMessage();
            }
            final File result = apk;
            final String msg = error;
            runOnUiThread(() -> {
                endUpdateProgress();
                if (result != null && result.length() > 0) {
                    historyStore.record(entry, result);
                    // L'APK sera supprimé dès que la nouvelle version est
                    // réellement installée (voir cleanInstalledApk()).
                    rememberApkForCleanup(result, entry.getVersionCode());
                    openApkInstaller(result);
                    binding.cardUpdate.setVisibility(View.GONE);
                } else {
                    Toast.makeText(this,
                            "Tsy mety nalaina : "
                                    + (msg != null ? msg : "olana avy aty am-potony"),
                            Toast.LENGTH_LONG).show();
                }
                applyUpdateCard();
                loadData();
            });
        }, "update-download").start();
    }

    /** « Alaina » : choisir le dossier puis y enregistrer l'APK. */
    private void downloadApkToChosenFolder() {
        pendingSaveEntry = appUpdate;
        saveApkLauncher.launch(suggestedApkName(appUpdate));
    }

    /** Copie l'APK téléchargé vers l'emplacement choisi par l'utilisateur. */
    private void saveApkTo(Uri uri) {
        final DownloadEntry entry = pendingSaveEntry != null ? pendingSaveEntry : appUpdate;
        if (entry == null) return;

        binding.btnUpdateNow.setEnabled(false);
        binding.btnDownloadApk.setEnabled(false);
        binding.btnDownloadApk.setText(R.string.download_center_mahandry);
        beginUpdateProgress();

        new Thread(() -> {
            File apk = null;
            String error = null;
            try {
                apk = manifestClient.download(entry,
                        (received, total) -> runOnUiThread(
                                () -> onUpdateProgress(received, total)),
                        null);
                java.io.InputStream in = new java.io.FileInputStream(apk);
                java.io.OutputStream out = getContentResolver().openOutputStream(uri);
                if (out == null) throw new Exception("Tsy afaka alaina");
                byte[] buffer = new byte[8192];
                int len;
                while ((len = in.read(buffer)) > 0) out.write(buffer, 0, len);
                out.flush();
                out.close();
                in.close();
            } catch (Exception e) {
                error = e.getMessage();
            }
            final File result = apk;
            final String msg = error;
            runOnUiThread(() -> {
                endUpdateProgress();
                if (result != null && msg == null) {
                    historyStore.record(entry, result);
                    Toast.makeText(this,
                            "Voatahiry ny APK : " + suggestedApkName(entry),
                            Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this,
                            "Tsy nety : " + (msg != null ? msg : "tsy misy serveur"),
                            Toast.LENGTH_LONG).show();
                }
                applyUpdateCard();
                loadData();
            });
        }, "update-save").start();
    }

    // =========================================================
    // PROGRESSION DE L'APK (barre, % et minuteur)
    // =========================================================

    /** Démarre la barre de progression et le minuteur du téléchargement. */
    private void beginUpdateProgress() {
        updateDownloading = true;
        updateStartMs = System.currentTimeMillis();
        updateBytes = 0;
        updateTotal = appUpdate != null && appUpdate.getSize() > 0
                ? appUpdate.getSize() : -1;
        binding.layoutUpdateProgress.setVisibility(View.VISIBLE);
        renderUpdateProgress();
        progressHandler.removeCallbacks(progressTick);
        progressHandler.postDelayed(progressTick, 1000);
    }

    /** Arrête la barre et le minuteur (succès, échec ou annulation). */
    private void endUpdateProgress() {
        updateDownloading = false;
        progressHandler.removeCallbacks(progressTick);
        binding.layoutUpdateProgress.setVisibility(View.GONE);
    }

    private void onUpdateProgress(long received, long total) {
        updateBytes = received;
        if (total > 0) updateTotal = total;
        renderUpdateProgress();
    }

    /** Barre + « 45 % · 12.3 MB / 38.9 MB · 00:12 ». */
    private void renderUpdateProgress() {
        int percent = updateTotal > 0
                ? (int) Math.max(0, Math.min(100, updateBytes * 100 / updateTotal))
                : -1;
        binding.barUpdateProgress.setIndeterminate(percent < 0);
        if (percent >= 0) {
            binding.barUpdateProgress.setProgressCompat(percent, true);
        }

        StringBuilder text = new StringBuilder(percent >= 0
                ? getString(R.string.common_percent, percent)
                : getString(R.string.download_center_starting));
        if (updateBytes > 0) {
            text.append(" · ").append(formatBytes(updateBytes));
            if (updateTotal > 0) {
                text.append(" / ").append(formatBytes(updateTotal));
            }
        }
        text.append(" · ").append(formatElapsed(
                System.currentTimeMillis() - updateStartMs));
        binding.textUpdateProgress.setText(text.toString());
    }

    /** « 01:07 » : temps écoulé depuis le début du téléchargement. */
    private static String formatElapsed(long millis) {
        long seconds = Math.max(0, millis / 1000);
        long minutes = seconds / 60;
        return String.format(Locale.US, "%02d:%02d", minutes, seconds % 60);
    }

    private static String suggestedApkName(DownloadEntry entry) {
        if (entry == null) return "Baiboly.apk";
        String url = entry.getUrl();
        if (url != null) {
            int slash = url.lastIndexOf('/');
            if (slash >= 0 && slash < url.length() - 1) {
                String name = url.substring(slash + 1);
                if (name.toLowerCase(Locale.US).endsWith(".apk")) return name;
            }
        }
        String version = entry.getVersionName();
        return version != null && !version.isEmpty()
                ? "Baiboly-v" + version + ".apk"
                : "Baiboly.apk";
    }

    /** Passe la main au système pour installer l'APK téléchargé. */
    private void openApkInstaller(File apk) {
        try {
            android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(
                    this, getPackageName() + ".fileprovider", apk);
            Intent install = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri,
                            "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(install);
        } catch (Exception e) {
            Toast.makeText(this,
                    "Tsy azo apetraka : " + e.getMessage(),
                    Toast.LENGTH_SHORT).show();
        }
    }

    // =========================================================
    // APK : suppression après installation
    // =========================================================
    private void rememberApkForCleanup(File apk, int versionCode) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_PENDING_APK, apk.getAbsolutePath())
                .putInt(KEY_PENDING_APK_VERSION, versionCode)
                .apply();
    }

    /**
     * Au démarrage : si la version installée a atteint (ou dépassé) celle
     * de l'APK téléchargé, l'APK n'a plus d'utilité → on le supprime.
     */
    private void cleanInstalledApk() {
        SharedPreferences prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String path = prefs.getString(KEY_PENDING_APK, null);
        if (path == null || path.isEmpty()) return;

        int expected = prefs.getInt(KEY_PENDING_APK_VERSION, 0);
        if (expected > 0 && installedVersionCode() < expected) return;

        File apk = new File(path);
        if (apk.exists()) //noinspection ResultOfMethodCallIgnored
            apk.delete();

        prefs.edit().remove(KEY_PENDING_APK)
                .remove(KEY_PENDING_APK_VERSION).apply();
    }

    // =========================================================
    // SÉLECTION & TÉLÉCHARGEMENT GROUPÉ
    // =========================================================
    private List<DownloadEntry> selectableEntries() {
        List<DownloadEntry> list = new ArrayList<>();
        for (DownloadEntry e : availableList) {
            if (e.isHeader() || e.getUrl() == null || e.getUrl().isEmpty()) continue;
            // Les APK se téléchargent un par un (carte de mise à jour) :
            // « Alaina manontolo » ne concerne que les fichiers de données.
            if (DownloadEntry.TYPE_APP.equals(e.getType())) continue;
            list.add(e);
        }
        return list;
    }

    private void toggleSelectAll() {
        List<DownloadEntry> selectable = selectableEntries();
        boolean allSelected = !selectable.isEmpty();
        for (DownloadEntry e : selectable) {
            if (!selectedUrls.contains(e.getUrl())) {
                allSelected = false;
                break;
            }
        }
        if (allSelected) {
            selectedUrls.clear();
        } else {
            for (DownloadEntry e : selectable) selectedUrls.add(e.getUrl());
        }
        renderAvailable();
    }

    /** « Alaina manontolo » : télécharge la sélection, ou tout si rien n'est coché. */
    private void downloadSelectedOrAll() {
        List<DownloadEntry> selectable = selectableEntries();
        List<DownloadEntry> toDownload = new ArrayList<>();
        for (DownloadEntry e : selectable) {
            if (selectedUrls.isEmpty() || selectedUrls.contains(e.getUrl())) {
                toDownload.add(e);
            }
        }
        if (toDownload.isEmpty()) {
            Toast.makeText(this, R.string.download_center_tsy_misy_rakitra_azo_alaina,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        int already = 0;
        for (DownloadEntry e : toDownload) {
            if (historyStore.isDownloaded(e)) already++;
        }
        if (already == toDownload.size()) {
            Toast.makeText(this, R.string.download_center_efa_ao_daholo_ireo_rakitra_ireo,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        queue.enqueue(toDownload);
        Toast.makeText(this,
                (toDownload.size() - already)
                        + " rakitra napetraka ao amin'ny fila",
                Toast.LENGTH_SHORT).show();
        renderQueue();
    }

    private void pruneSelection() {
        Set<String> known = new HashSet<>();
        for (DownloadEntry e : selectableEntries()) known.add(e.getUrl());
        selectedUrls.retainAll(known);
    }

    private void toggleSelection(DownloadEntry entry) {
        if (entry.getUrl() == null) return;
        if (!selectedUrls.remove(entry.getUrl())) selectedUrls.add(entry.getUrl());
        renderAvailable();
    }

    // =========================================================
    // ⏳ FILE D'ATTENTE
    // =========================================================
    @Override
    public void onQueueChanged() {
        runOnUiThread(() -> {
            renderQueue();
            renderAvailable();
            refreshMemoryInfo();
        });
    }

    private void renderQueue() {
        List<DownloadQueue.Task> tasks = queue.getActiveTasks();
        boolean empty = tasks.isEmpty();
        binding.textQueueEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.recyclerQueue.setVisibility(empty ? View.GONE : View.VISIBLE);
        binding.chipQueue.setText(
                getString(R.string.download_center_running_count, queue.activeCount()));

        boolean hasFailed = false;
        for (DownloadQueue.Task task : tasks) {
            if (task.state == DownloadQueue.STATE_FAILED) hasFailed = true;
        }
        binding.btnClearFinished.setVisibility(hasFailed ? View.VISIBLE : View.GONE);

        if (binding.recyclerQueue.getLayoutManager() == null) {
            binding.recyclerQueue.setLayoutManager(new LinearLayoutManager(this));
        }
        if (binding.recyclerQueue.getAdapter() == null) {
            binding.recyclerQueue.setAdapter(new QueueAdapter());
        } else {
            binding.recyclerQueue.getAdapter().notifyDataSetChanged();
        }
    }

    // =========================================================
    // VOASINTONÀ
    // =========================================================
    private void renderDownloaded() {
        binding.chipRecent.setText(
                getString(R.string.download_center_downloaded_count, downloadedList.size()));
        binding.chipDownloaded.setText(
                getString(R.string.download_center_files_count, downloadedList.size()));
        boolean empty = downloadedList.isEmpty();
        binding.textDownloadedEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.recyclerDownloaded.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) return;

        binding.recyclerDownloaded.setLayoutManager(new LinearLayoutManager(this));
        binding.recyclerDownloaded.setAdapter(new DownloadedAdapter());
    }

    private void renderPlayback() {
        binding.chipPlayback.setText(
                getString(R.string.download_center_audio_count, playbackList.size()));
        boolean empty = playbackList.isEmpty();
        binding.textPlaybackEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.recyclerPlayback.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) return;

        binding.recyclerPlayback.setLayoutManager(new LinearLayoutManager(this));
        binding.recyclerPlayback.setAdapter(new PlaybackAdapter());
    }

    // =========================================================
    // MISY HISINTONA
    // =========================================================
    private int countDownloads() {
        int count = 0;
        for (DownloadEntry entry : availableList) {
            if (!entry.isHeader()) count++;
        }
        return count;
    }

    private void renderAvailable() {
        if (binding.recyclerAvailable.getLayoutManager() == null) {
            binding.recyclerAvailable.setLayoutManager(new LinearLayoutManager(this));
        }
        if (binding.recyclerAvailable.getAdapter() == null) {
            binding.recyclerAvailable.setAdapter(new AvailableAdapter());
        } else {
            binding.recyclerAvailable.getAdapter().notifyDataSetChanged();
        }
        int total = selectableEntries().size();
        binding.textSelectedCount.setText(getString(
                R.string.download_center_selected_count, selectedUrls.size(), total));
        binding.btnDownloadAll.setEnabled(total > 0);
    }

    private void updateAvailableSection(boolean fromServer) {
        int count = countDownloads();
        binding.chipAvailable.setText(
                getString(R.string.download_center_available_count, count));
        binding.textAvailableEmpty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        if (count == 0) {
            binding.textAvailableEmpty.setText(fromServer
                    ? "Tsy misy rakitra azo alaina amin'izao fotoana izao."
                    : "Tsy misy réseau : ny voasintona dia tehirizina.");
        }
        if (fromServer) {
            binding.textServerState.setText(R.string.download_center_misy);
            binding.textServerState.setTextColor(
                    androidx.core.content.ContextCompat.getColor(this, R.color.success));
        } else {
            // Hors ligne : on ne supprime RIEN, on le dit simplement.
            binding.textServerState.setText(R.string.download_center_tsy_misy_reseau);
            binding.textServerState.setTextColor(
                    androidx.core.content.ContextCompat.getColor(this, R.color.orange));
        }
        renderAvailable();
    }

    // =========================================================
    // MÉMOIRE
    // =========================================================
    private void refreshMemoryInfo() {
        File dbDir = getDatabasePath("download_center.db").getParentFile();
        long dbSize = folderSize(dbDir);
        long downloads = ServerManifestClient.downloadsSize(this);
        binding.textStorage.setText(formatBytes(dbSize + downloads));
    }

    private long folderSize(File dir) {
        if (dir == null || !dir.isDirectory()) return 0;
        long size = 0;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                size += f.isDirectory() ? folderSize(f) : f.length();
            }
        }
        return size;
    }

    private static String formatBytes(long bytes) {
        if (bytes <= 0) return "0 B";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f kB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    // =========================================================
    // ADAPTER : FILE D'ATTENTE
    // =========================================================
    class QueueAdapter extends RecyclerView.Adapter<QueueAdapter.VH> {

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_download_progress, parent, false);
            return new VH(view);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            List<DownloadQueue.Task> tasks = queue.getActiveTasks();
            if (position >= tasks.size()) return;
            DownloadQueue.Task task = tasks.get(position);

            holder.itemIcon.setImageResource(iconFor(task.entry.getType()));
            holder.textTitle.setText(task.entry.getTitle());

            String state;
            switch (task.state) {
                case DownloadQueue.STATE_RUNNING:
                    state = (task.progress() >= 0
                            ? task.progress() + " %"
                            : "Mandeha…")
                            + " · " + formatElapsed(task.elapsedMillis());
                    holder.btnPauseResume.setText(R.string.download_center_ajanona);
                    holder.bar.setIndeterminate(task.total <= 0);
                    if (task.total > 0) {
                        holder.bar.setProgressCompat(task.progress(), true);
                    }
                    break;
                case DownloadQueue.STATE_QUEUED:
                    state = "Miandry…";
                    holder.btnPauseResume.setText(R.string.download_center_ajanona);
                    holder.bar.setIndeterminate(true);
                    break;
                case DownloadQueue.STATE_PAUSED:
                    state = "Najanona";
                    holder.btnPauseResume.setText(R.string.download_center_tohizo);
                    holder.bar.setIndeterminate(false);
                    holder.bar.setProgressCompat(
                            Math.max(0, task.progress()), false);
                    break;
                case DownloadQueue.STATE_FAILED:
                    state = "Tsy nety" + (task.error == null ? "" : " : " + task.error);
                    holder.btnPauseResume.setText(R.string.download_center_haverina);
                    holder.bar.setIndeterminate(false);
                    holder.bar.setProgressCompat(
                            Math.max(0, task.progress()), false);
                    break;
                case DownloadQueue.STATE_CANCELLED:
                    state = "Nofoanana";
                    holder.btnPauseResume.setText(R.string.download_center_haverina);
                    holder.bar.setIndeterminate(false);
                    break;
                default:
                    state = "Vita";
                    holder.btnPauseResume.setText(R.string.download_center_ajanona);
                    holder.bar.setIndeterminate(false);
                    break;
            }

            String size = task.total > 0
                    ? formatBytes(task.bytes) + " / " + formatBytes(task.total)
                    : formatBytes(task.bytes);
            holder.textProgressSub.setText(
                    holder.itemView.getContext().getString(
                            R.string.download_center_state_size, state, size));
            holder.textPercent.setText(
                    task.state == DownloadQueue.STATE_RUNNING && task.total > 0
                            ? getString(R.string.common_percent, task.progress()) : "");

            holder.btnPauseResume.setOnClickListener(v -> {
                if (task.state == DownloadQueue.STATE_RUNNING
                        || task.state == DownloadQueue.STATE_QUEUED) {
                    queue.pause(task.url);
                } else {
                    queue.resume(task.url);
                }
            });
            holder.btnCancelProgress.setOnClickListener(v -> {
                queue.cancel(task.url);
                queue.remove(task.url);
            });
        }

        @Override
        public int getItemCount() {
            return queue.getActiveTasks().size();
        }

        class VH extends RecyclerView.ViewHolder {
            ImageView itemIcon;
            TextView textTitle, textProgressSub, textPercent;
            com.google.android.material.button.MaterialButton btnPauseResume,
                    btnCancelProgress;
            com.google.android.material.progressindicator.LinearProgressIndicator bar;

            VH(View view) {
                super(view);
                itemIcon = view.findViewById(R.id.itemIcon);
                textTitle = view.findViewById(R.id.textTitle);
                textProgressSub = view.findViewById(R.id.textProgressSub);
                textPercent = view.findViewById(R.id.textPercent);
                btnPauseResume = view.findViewById(R.id.btnPauseResume);
                btnCancelProgress = view.findViewById(R.id.btnCancelProgress);
                bar = view.findViewById(R.id.barProgress);
            }
        }
    }

    // =========================================================
    // ADAPTER : VOASINTONÀ
    // =========================================================
    class DownloadedAdapter extends RecyclerView.Adapter<DownloadedAdapter.VH> {

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_download_recent, parent, false);
            return new VH(view);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            if (position >= downloadedList.size()) return;
            DownloadEntry entry = downloadedList.get(position);

            holder.itemIcon.setImageResource(iconFor(entry.getType()));
            holder.textTitle.setText(entry.getTitle());
            holder.textSubtitle.setText(entry.getSubtitle() == null
                    ? "" : entry.getSubtitle());

            if (entry.isImported()) {
                // Importé dans la base : conservé pour toujours.
                holder.textStatus.setText(R.string.download_center_ao_amin_ny_base);
                holder.textStatus.setTextColor(
                        androidx.core.content.ContextCompat.getColor(
                                DownloadCenterActivity.this, R.color.success));
                holder.btnDelete.setVisibility(View.GONE);
            } else {
                holder.textStatus.setText(entry.getSize() > 0
                        ? formatBytes(entry.getSize()) : "Vita");
                holder.textStatus.setTextColor(
                        androidx.core.content.ContextCompat.getColor(
                                DownloadCenterActivity.this, R.color.secondary_text));
                holder.btnDelete.setVisibility(View.VISIBLE);
                holder.btnDelete.setOnClickListener(v -> confirmDelete(entry));
            }
        }

        @Override
        public int getItemCount() {
            return downloadedList.size();
        }

        class VH extends RecyclerView.ViewHolder {
            ImageView itemIcon;
            TextView textTitle, textSubtitle, textStatus;
            com.google.android.material.button.MaterialButton btnDelete;

            VH(View view) {
                super(view);
                itemIcon = view.findViewById(R.id.itemIcon);
                textTitle = view.findViewById(R.id.textTitle);
                textSubtitle = view.findViewById(R.id.textSubtitle);
                textStatus = view.findViewById(R.id.textStatus);
                btnDelete = view.findViewById(R.id.btnDelete);
            }
        }
    }

    private void confirmDelete(DownloadEntry entry) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.common_hamafa_2)
                .setMessage(getString(R.string.download_center_delete_message,
                        entry.getTitle()))
                .setPositiveButton(R.string.common_hamafa, (d, w) -> {
                    if (historyStore.deleteByUrl(entry.getUrl(), true)) {
                        downloadedList = historyStore.getAll();
                        renderDownloaded();
                        refreshMemoryInfo();
                        Toast.makeText(this, R.string.common_voafafa, Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, R.string.common_tsy_voafafa, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(R.string.common_tsia, null)
                .show();
    }

    // =========================================================
    // ADAPTER : FEO VOASINTONA
    // =========================================================
    class PlaybackAdapter extends RecyclerView.Adapter<PlaybackAdapter.VH> {

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_download_recent, parent, false);
            return new VH(view);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            if (position >= playbackList.size()) return;
            Playback pb = playbackList.get(position);

            holder.itemIcon.setImageResource(R.drawable.ic_music_note);
            holder.textTitle.setText(pb.getTitle() != null && !pb.getTitle().isEmpty()
                    ? pb.getTitle()
                    : pb.getCategory().toUpperCase(Locale.US) + " " + pb.getNumber());
            holder.textSubtitle.setText(pb.getCategory().toUpperCase(Locale.US)
                    + " " + pb.getNumber() + " · "
                    + (pb.getLabel() == null ? "Serveur" : pb.getLabel()));
            holder.textStatus.setText(R.string.download_center_feo);
            holder.textStatus.setTextColor(
                    androidx.core.content.ContextCompat.getColor(
                            DownloadCenterActivity.this, R.color.secondary_text));
            holder.btnDelete.setVisibility(View.VISIBLE);
            holder.btnDelete.setOnClickListener(v -> {
                if (playbackStore.delete(pb.getId())) {
                    playbackList = serverPlaybacks();
                    renderPlayback();
                    refreshMemoryInfo();
                    Toast.makeText(DownloadCenterActivity.this,
                            R.string.download_center_voafafa_ny_feo, Toast.LENGTH_SHORT).show();
                }
            });
        }

        @Override
        public int getItemCount() {
            return playbackList.size();
        }

        class VH extends RecyclerView.ViewHolder {
            ImageView itemIcon;
            TextView textTitle, textSubtitle, textStatus;
            com.google.android.material.button.MaterialButton btnDelete;

            VH(View view) {
                super(view);
                itemIcon = view.findViewById(R.id.itemIcon);
                textTitle = view.findViewById(R.id.textTitle);
                textSubtitle = view.findViewById(R.id.textSubtitle);
                textStatus = view.findViewById(R.id.textStatus);
                btnDelete = view.findViewById(R.id.btnDelete);
            }
        }
    }

    // =========================================================
    // ADAPTER : MISY HISINTONA
    // =========================================================
    class AvailableAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        @Override
        public int getItemViewType(int position) {
            return availableList.get(position).isHeader() ? 0 : 1;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == 0) {
                View view = LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_download_category_header, parent, false);
                return new HeaderVH(view);
            }
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_download_available, parent, false);
            return new VH(view);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder baseHolder, int position) {
            DownloadEntry entry = availableList.get(position);

            if (baseHolder instanceof HeaderVH) {
                ((HeaderVH) baseHolder).textCategory.setText(entry.getTitle());
                return;
            }

            VH holder = (VH) baseHolder;
            holder.itemIcon.setImageResource(iconFor(entry.getType()));
            holder.textTitle.setText(entry.getTitle());

            String label = "";
            String version = entry.getVersionName();
            boolean isApk = DownloadEntry.TYPE_APP.equals(entry.getType())
                    || "apk".equals(entry.getType());
            if (version != null && !version.isEmpty()) {
                label = "v" + version;
            } else if (entry.getVersionCode() > 0) {
                label = "v" + entry.getVersionCode();
            }
            holder.textVersion.setText(label);
            holder.textVersion.setVisibility(
                    label.isEmpty() ? View.GONE : View.VISIBLE);

            String description = entry.getSubtitle();
            holder.textSubtitle.setText(description == null ? "" : description);
            holder.textSubtitle.setVisibility(
                    description == null || description.isEmpty() ? View.GONE : View.VISIBLE);

            String meta = buildMeta(entry);
            holder.textMeta.setText(meta);
            holder.textMeta.setVisibility(meta.isEmpty() ? View.GONE : View.VISIBLE);

            String url = entry.getUrl();
            boolean selectable = !DownloadEntry.TYPE_APP.equals(entry.getType());
            holder.checkItem.setVisibility(selectable ? View.VISIBLE : View.GONE);
            boolean imported = historyStore.isImported(url);
            boolean done = historyStore.isDownloaded(entry);

            // Téléchargement en cours pour cette ligne : barre + % + minuteur.
            DownloadQueue.Task task = activeTaskFor(url);
            if (task != null) {
                bindItemProgress(holder, task);
            } else {
                holder.layoutProgress.setVisibility(View.GONE);
                holder.btnDownload.setEnabled(true);
                holder.btnDownload.setText(imported
                        ? R.string.download_center_havaozina
                        : done ? R.string.download_center_redownload
                        : R.string.common_alaina);

                if (isApk) {
                    // APK du catalogue : version actuelle / stable / beta.
                    String status = apkVersionStatus(entry);
                    int cmp = apkVersionCmp(entry);
                    holder.textState.setText(status);
                    holder.textState.setTextColor(cmp > 0 || cmp == -2
                            ? MaterialColors.getColor(holder.itemView,
                            androidx.appcompat.R.attr.colorPrimary)
                            : ContextCompat.getColor(DownloadCenterActivity.this,
                            cmp == 0 ? R.color.success : R.color.orange));
                    holder.textState.setVisibility(
                            status.isEmpty() ? View.GONE : View.VISIBLE);
                } else if (imported) {
                    holder.textState.setText(R.string.download_center_ao_amin_ny_base_tsy_voafafa);
                    holder.textState.setTextColor(
                            ContextCompat.getColor(DownloadCenterActivity.this,
                                    R.color.success));
                    holder.textState.setVisibility(View.VISIBLE);
                } else if (done) {
                    holder.textState.setText(R.string.download_center_efa_voasintona);
                    holder.textState.setTextColor(
                            ContextCompat.getColor(DownloadCenterActivity.this,
                                    R.color.secondary_text));
                    holder.textState.setVisibility(View.VISIBLE);
                } else {
                    holder.textState.setVisibility(View.GONE);
                }
            }

            holder.btnDownload.setOnClickListener(v -> {
                DownloadQueue.Task running = activeTaskFor(url);
                if (running != null) {
                    if (running.state == DownloadQueue.STATE_PAUSED
                            || running.state == DownloadQueue.STATE_FAILED) {
                        queue.resume(url);
                        renderQueue();
                    }
                    return;
                }
                if (isApk) {
                    confirmApkDownload(entry);
                    return;
                }
                List<DownloadEntry> one = new ArrayList<>();
                one.add(entry);
                queue.enqueue(one, true);
                renderQueue();
            });

            boolean selected = url != null && selectedUrls.contains(url);
            MaterialCardView card = (MaterialCardView) holder.itemView;
            card.setStrokeWidth(selected ? 2 : 1);
            card.setStrokeColor(selected
                    ? MaterialColors.getColor(card,
                    androidx.appcompat.R.attr.colorPrimary)
                    : ContextCompat.getColor(DownloadCenterActivity.this,
                    R.color.card_stroke));

            holder.checkItem.setOnCheckedChangeListener(null);
            holder.checkItem.setChecked(selected);
            holder.checkItem.setOnCheckedChangeListener((b, checked) -> {
                if (url == null) return;
                if (checked) selectedUrls.add(url);
                else selectedUrls.remove(url);
                binding.textSelectedCount.setText(
                        selectedUrls.size() + " / " + selectableEntries().size()
                                + " voasafidy");
                int pos = holder.getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) notifyItemChanged(pos);
            });
            holder.itemView.setOnClickListener(
                    selectable ? v -> toggleSelection(entry) : null);
        }

        @Override
        public int getItemCount() {
            return availableList.size();
        }

        class VH extends RecyclerView.ViewHolder {
            ImageView itemIcon;
            TextView textTitle, textVersion, textSubtitle, textMeta, textState;
            TextView textItemPercent;
            View layoutProgress;
            CheckBox checkItem;
            com.google.android.material.button.MaterialButton btnDownload;
            com.google.android.material.progressindicator.LinearProgressIndicator barProgress;

            VH(View view) {
                super(view);
                itemIcon = view.findViewById(R.id.itemIcon);
                textTitle = view.findViewById(R.id.textTitle);
                textVersion = view.findViewById(R.id.textVersion);
                textSubtitle = view.findViewById(R.id.textSubtitle);
                textMeta = view.findViewById(R.id.textMeta);
                textState = view.findViewById(R.id.textState);
                textItemPercent = view.findViewById(R.id.textItemPercent);
                layoutProgress = view.findViewById(R.id.layoutItemProgress);
                checkItem = view.findViewById(R.id.checkItem);
                btnDownload = view.findViewById(R.id.btnDownload);
                barProgress = view.findViewById(R.id.barItemProgress);
            }
        }

        class HeaderVH extends RecyclerView.ViewHolder {
            TextView textCategory;

            HeaderVH(View view) {
                super(view);
                textCategory = view.findViewById(R.id.textCategory);
            }
        }
    }

    /** Tâche encore visible dans la file pour cette URL (null sinon). */
    private DownloadQueue.Task activeTaskFor(String url) {
        if (url == null) return null;
        for (DownloadQueue.Task task : queue.getActiveTasks()) {
            if (url.equals(task.url)) return task;
        }
        return null;
    }

    /**
     * Barre de progression de la ligne : « Manomboka… », pourcentage,
     * octets reçus et minuteur.
     */
    private void bindItemProgress(AvailableAdapter.VH holder, DownloadQueue.Task task) {
        holder.layoutProgress.setVisibility(View.VISIBLE);
        int percent = task.progress();
        boolean waiting = task.state == DownloadQueue.STATE_QUEUED;
        holder.barProgress.setIndeterminate(waiting || task.total <= 0);
        if (task.total > 0) {
            holder.barProgress.setProgressCompat(Math.max(0, percent), true);
        }

        StringBuilder state = new StringBuilder();
        switch (task.state) {
            case DownloadQueue.STATE_RUNNING:
                state.append(percent >= 0
                        ? getString(R.string.common_percent, percent)
                        : getString(R.string.download_center_starting));
                break;
            case DownloadQueue.STATE_QUEUED:
                state.append(getString(R.string.download_center_waiting));
                break;
            case DownloadQueue.STATE_PAUSED:
                state.append(getString(R.string.download_progress_ajanona));
                if (percent >= 0) {
                    state.append(" · ").append(getString(R.string.common_percent, percent));
                }
                break;
            default:
                state.append(getString(R.string.download_center_haverina));
                break;
        }
        if (task.bytes > 0) {
            state.append(" · ").append(task.total > 0
                    ? formatBytes(task.bytes) + " / " + formatBytes(task.total)
                    : formatBytes(task.bytes));
        }
        if (task.state == DownloadQueue.STATE_RUNNING) {
            state.append(" · ").append(formatElapsed(task.elapsedMillis()));
        }
        holder.textState.setText(state.toString());
        holder.textState.setTextColor(ContextCompat.getColor(
                DownloadCenterActivity.this, R.color.secondary_text));
        holder.textState.setVisibility(View.VISIBLE);

        holder.textItemPercent.setText(percent >= 0
                ? getString(R.string.common_percent, percent) : "");

        boolean canResume = task.state == DownloadQueue.STATE_PAUSED
                || task.state == DownloadQueue.STATE_FAILED;
        holder.btnDownload.setEnabled(canResume);
        if (task.state == DownloadQueue.STATE_PAUSED) {
            holder.btnDownload.setText(R.string.download_center_tohizo);
        } else if (task.state == DownloadQueue.STATE_FAILED) {
            holder.btnDownload.setText(R.string.download_center_haverina);
        } else if (task.state == DownloadQueue.STATE_QUEUED) {
            holder.btnDownload.setText(R.string.common_miandry_2);
        } else {
            holder.btnDownload.setText(percent >= 0
                    ? getString(R.string.common_percent, percent)
                    : getString(R.string.download_center_starting));
        }
    }

    /**
     * APK du catalogue : avertit si la version téléchargée est identique ou
     * plus ancienne que celle déjà installée, puis lance le téléchargement.
     */
    private void confirmApkDownload(DownloadEntry entry) {
        String version = entry.getVersionName();
        String current = installedVersionName();
        int cmp = apkVersionCmp(entry);

        if (version == null || version.isEmpty() || current.isEmpty() || cmp > 0) {
            // Version plus récente (ou indéterminée) : téléchargement direct.
            queue.enqueue(java.util.Collections.singletonList(entry), true);
            renderQueue();
            return;
        }

        boolean same = cmp == 0;
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(same ? R.string.download_center_apk_same_title
                        : R.string.download_center_apk_older_title)
                .setMessage(same
                        ? getString(R.string.download_center_apk_same_message,
                        entry.getTitle(), "v" + version)
                        : getString(R.string.download_center_apk_older_message,
                        entry.getTitle(), "v" + version, "v" + current))
                .setPositiveButton(R.string.download_center_apk_download,
                        (d, w) -> {
                            queue.enqueue(java.util.Collections.singletonList(entry), true);
                            renderQueue();
                        })
                .setNegativeButton(R.string.common_tsia, null)
                .show();
    }

    /**
     * Statut d'une version d'APK du catalogue : version actuelle (identique
     * à la stable), version stable plus récente, ou version beta/debug
     * lorsque la version installée la dépasse.
     */
    private String apkVersionStatus(DownloadEntry entry) {
        String version = entry.getVersionName();
        if (version == null || version.isEmpty()) return "";
        String published = "v" + version;
        int cmp = apkVersionCmp(entry);
        boolean testBuild = entry.hasStatus("beta") || entry.hasStatus("debug");

        if (cmp == -2) {
            return getString(R.string.download_center_version_new_stable, published);
        }
        if (cmp > 0) {
            return getString(R.string.download_center_version_new_stable, published);
        }
        if (cmp == 0 && !testBuild) {
            return getString(R.string.download_center_version_current_stable);
        }
        return getString(R.string.download_center_version_beta_stable, published);
    }

    /**
     * Compare la version publiée à la version installée : négatif si la
     * version publiée est plus ancienne, 0 si identique, positif si elle est
     * plus récente, -2 si elle est inconnue.
     */
    private int apkVersionCmp(DownloadEntry entry) {
        String version = entry.getVersionName();
        String current = installedVersionName();
        if (version == null || version.isEmpty() || current.isEmpty()) return -2;
        return DownloadEntry.compareVersions(version, current);
    }

    /** "38.0 MB · 24 Nov 2026" (morceaux disponibles seulement). */
    private static String buildMeta(DownloadEntry entry) {
        StringBuilder meta = new StringBuilder();
        if (entry.getSize() > 0) meta.append(formatBytes(entry.getSize()));
        if (entry.getPublishedAt() != null && !entry.getPublishedAt().isEmpty()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(entry.getPublishedAt());
        }
        return meta.toString();
    }

    private static int iconFor(String type) {
        if (DownloadEntry.TYPE_MOFONAINA.equals(type)) {
            return R.drawable.ic_bible;
        }
        if (DownloadEntry.TYPE_PERIKOPA.equals(type)) {
            return R.drawable.book_open;
        }
        if (DownloadEntry.TYPE_AINA.equals(type)) {
            return R.drawable.ic_bible;
        }
        if (DownloadEntry.TYPE_APP.equals(type) || "apk".equals(type)) {
            return R.drawable.ic_download;
        }
        return R.drawable.book_bookmark_svgrepo_com;
    }

    // =========================================================
    // OUVERTURE DEPUIS N'IMPORTE QUELLE PARTIE DE L'APP
    // =========================================================
    public static void open(Context context) {
        context.startActivity(new Intent(context, DownloadCenterActivity.class));
    }
}
