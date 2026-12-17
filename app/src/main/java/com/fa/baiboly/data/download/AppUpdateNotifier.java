package com.fa.baiboly.data.download;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.Looper;

import com.fa.baiboly.models.DownloadEntry;

/**
 * Vérifie le catalogue downloads.json en arrière-plan et retient la version
 * que l'utilisateur a choisie de ne plus voir.
 *
 * Le point orange du menu et le pop-up de démarrage utilisent tous les deux
 * {@link #isDismissed(Context, DownloadEntry)} : la case « ne plus afficher »
 * ne vaut QUE pour la version qui était proposée au moment où on l'a cochée.
 * Dès que le manifeste publie une autre version (versionCode, versionName ou
 * APK différent), l'indication et le pop-up reviennent.
 */
public final class AppUpdateNotifier {

    private static final String PREFS_NAME = "app_settings";
    /** Clé de la version ignorée : "code:12", "name:1.2.0" ou "url:…". */
    private static final String KEY_DISMISSED_VERSION = "update_dismissed_version";

    /** Callback appelé sur le thread principal (entry null = pas de mise à jour). */
    public interface Callback {
        void onResult(DownloadEntry update);
    }

    private AppUpdateNotifier() {
    }

    /** Interroge downloads.json hors du thread principal. */
    public static void check(Context context, Callback callback) {
        final Context app = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());

        new Thread(() -> {
            DownloadEntry update = null;
            try {
                update = new ServerManifestClient(app).fetchAppUpdate();
            } catch (Exception ignored) {
            }

            if (update != null && !update.isNewerThan(
                    installedVersionCode(app), installedVersionName(app))) {
                update = null;
            }

            final DownloadEntry result = update;
            main.post(() -> callback.onResult(result));
        }, "app-update-check").start();
    }

    /** versionCode installé sur l'appareil, 0 si illisible. */
    public static int installedVersionCode(Context context) {
        try {
            PackageInfo pi = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    /** versionName installée, "" si illisible. */
    public static String installedVersionName(Context context) {
        try {
            PackageInfo pi = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "";
        } catch (Exception e) {
            return "";
        }
    }

    /** "v1.2.0" ou "v12", vide si inconnu. */
    public static String versionLabel(DownloadEntry entry) {
        if (entry == null) return "";
        String name = entry.getVersionName();
        if (name != null && !name.isEmpty()) return "v" + name;
        if (entry.getVersionCode() > 0) return "v" + entry.getVersionCode();
        return "";
    }

    /**
     * Identité de la mise à jour publiée : versionCode ET versionName, tous
     * ceux qui sont connus (url de l'APK seulement si le manifeste ne donne
     * aucune version).
     *
     * On combine volontairement code et nom : si le serveur ne fait bouger
     * qu'un seul des deux d'une publication à l'autre (typiquement le nom
     * sans le code), l'identité change quand même et le pop-up revient. Avec
     * un seul champ, un `version_code` figé dans update.json rendait la mise
     * à jour suivante invisible pour toujours.
     *
     * L'url n'entre pas dans la clé quand une version est connue : réhéberger
     * le même paquet ailleurs ne doit pas faire réapparaître le pop-up.
     */
    public static String versionKey(DownloadEntry entry) {
        if (entry == null) return "";

        StringBuilder key = new StringBuilder();
        if (entry.getVersionCode() > 0) {
            key.append("code:").append(entry.getVersionCode());
        }
        String name = entry.getVersionName();
        if (name != null && !name.trim().isEmpty()) {
            if (key.length() > 0) key.append('|');
            key.append("name:").append(name.trim());
        }
        if (key.length() == 0) {
            String url = entry.getUrl();
            if (url != null && !url.trim().isEmpty()) {
                key.append("url:").append(url.trim());
            }
        }
        return key.toString();
    }

    public static boolean isDismissed(Context context, DownloadEntry entry) {
        String key = versionKey(entry);
        if (key.isEmpty()) return false;
        SharedPreferences prefs =
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return key.equals(prefs.getString(KEY_DISMISSED_VERSION, null));
    }

    /**
     * Ne plus afficher le pop-up ni le point pour cette version précise :
     * l'identité mémorisée est celle de la mise à jour proposée maintenant,
     * donc la publication suivante (identité différente) sera de nouveau
     * annoncée, même si la case avait déjà été cochée auparavant.
     */
    public static void dismissForVersion(Context context, DownloadEntry entry) {
        String key = versionKey(entry);
        if (key.isEmpty()) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_DISMISSED_VERSION, key)
                .apply();
    }
}
