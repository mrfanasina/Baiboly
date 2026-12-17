package com.fa.baiboly.data.transfer;

import android.content.Context;
import android.net.Uri;

import com.fa.baiboly.data.cache.MofonainaCache;
import com.fa.baiboly.data.download.DataImportService;
import com.fa.baiboly.data.download.ServerManifestClient;
import com.fa.baiboly.data.fandaharana.FandaharanaService;
import com.fa.baiboly.data.playback.PlaybackStore;
import com.fa.baiboly.models.Playback;
import com.fa.baiboly.models.Program;
import com.fa.baiboly.models.ProgramItem;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Calendar;
import java.util.Locale;

/**
 * Prépare ce qui va partir (sender) et importe ce qui arrive (receiver) :
 *
 * - SENDER : sélection de programmes + playbacks → {@link TransferItem}s.
 *   Les playbacks venant d'un dossier SAF (source "folder") sont conservés
 *   sous forme d'URI content:// : le serveur les streamera à la demande,
 *   SANS copie préalable — ainsi on peut envoyer des centaines de playbacks
 *   importés depuis le téléphone, pas seulement ceux téléchargés.
 * - RECEIVER : JSON du programme → recréé dans la base via
 *   {@link FandaharanaService} ; fichier audio reçu → enregistré via
 *   {@link PlaybackStore} comme version locale (source "local").
 */
public final class TransferData {

    /** Jeu de données « mofonaina androany » (cache du site, hors base). */
    public static final String DATASET_MOFONAINA = "mofonaina";
    private static final String FORMAT_MOFONAINA = "baiboly-mofonaina";

    private TransferData() {
    }

    // =========================================================
    // SENDER
    // =========================================================

    /**
     * Combine programmes et playbacks choisis en liste d'items servables.
     * Résolution rapide uniquement (rien n'est copié ici) : les playbacks
     * introuvables sont signalés dans {@code skipped}, pas copiés.
     */
    public static java.util.List<TransferItem> buildSenderItems(
            Context context, java.util.List<Program> programs,
            java.util.List<Playback> playbacks,
            java.util.List<String> skipped) {

        java.util.List<TransferItem> items = new java.util.ArrayList<>();

        if (programs != null) {
            for (Program p : programs) {
                if (p == null) continue;
                TransferItem it = new TransferItem();
                it.type = TransferItem.TYPE_PROGRAM;
                it.title = p.getName();
                it.subtitle = p.getItemCount() + " item";
                it.program = p;
                it.size = 0;
                items.add(it);
            }
        }

        if (playbacks != null) {
            for (Playback pb : playbacks) {
                if (pb == null) continue;
                TransferItem it = resolvePlayback(context, pb);
                if (it == null) {
                    if (skipped != null) {
                        skipped.add(pb.getCategory() + " " + pb.getNumber());
                    }
                    continue;
                }
                items.add(it);
            }
        }

        // Données reconstruites depuis la base + fichiers déjà téléchargés
        // (JSON perikopa/aina, APK de mise à jour…).
        addDataItems(context, items);
        addDownloadedItems(context, items);
        return items;
    }

    /**
     * Ajoute les jeux de données présents dans la base : ils sont
     * reconstruits en JSON au moment où le récepteur les demande.
     */
    private static void addDataItems(Context context, java.util.List<TransferItem> items) {
        DataImportService service = new DataImportService(context);
        // La base Aina est alimentée à la première ouverture de l'écran
        // Aina ; on la prépare ici pour pouvoir l'envoyer dans tous les cas.
        if (!service.hasAina()) {
            try {
                new com.fa.baiboly.data.AinaMofonainaRepository(context)
                        .syncFromJson();
            } catch (Exception ignored) {
            }
        }
        int year = Calendar.getInstance().get(Calendar.YEAR);

        for (int y : new int[]{year, year + 1}) {
            if (!service.hasPerikopa(y)) continue;
            TransferItem it = new TransferItem();
            it.type = TransferItem.TYPE_DATA;
            it.dataset = DataImportService.DATASET_PERIKOPA;
            it.datasetYear = y;
            it.title = "Perikopa " + y + " (BD)";
            it.subtitle = "Vakiteny isam-andro · averina avy amin'ny base";
            it.size = 0;
            items.add(it);
        }

        if (service.hasAina()) {
            TransferItem it = new TransferItem();
            it.type = TransferItem.TYPE_DATA;
            it.dataset = DataImportService.DATASET_AINA;
            it.datasetYear = year;
            it.title = "Aina sy Fahasalamana (BD)";
            it.subtitle = "Mofonaina isan-andro · averina avy amin'ny base";
            it.size = 0;
            items.add(it);
        }

        // Mofonaina androany : part TOUJOURS, sans sélection (voir
        // TransferActivity#servableSelection). Le récepteur ne le remplace
        // que s'il est plus ancien que le sien (MofonainaCache#saveIfNewer).
        MofonainaCache cache = new MofonainaCache(context);
        String mofonaina = cache.getHtml();
        if (mofonaina != null && !mofonaina.isEmpty()) {
            TransferItem it = new TransferItem();
            it.type = TransferItem.TYPE_DATA;
            it.dataset = DATASET_MOFONAINA;
            it.datasetYear = year;
            it.auto = true;
            it.day = cache.getSavedDay();
            it.title = "Mofonaina androany";
            String date = cache.getDate();
            it.subtitle = (date == null || date.trim().isEmpty() ? "Mofonaina"
                    : date.trim()) + " · mifindra ho azy";
            it.size = mofonaina.getBytes().length;
            items.add(it);
        }
    }

    /** Ajoute les fichiers déjà téléchargés (JSON + APK) du dossier downloads. */
    private static void addDownloadedItems(Context context,
                                          java.util.List<TransferItem> items) {
        File[] files = ServerManifestClient.downloadsDir(context).listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f == null || !f.isFile()) continue;
            String name = f.getName().toLowerCase(Locale.US);
            if (name.endsWith(".part")) continue;
            boolean apk = name.endsWith(".apk");
            if (!apk && !name.endsWith(".json")) continue;

            TransferItem it = new TransferItem();
            it.type = TransferItem.TYPE_FILE;
            it.dataFile = f;
            it.title = f.getName();
            it.subtitle = (apk ? "APK" : "JSON") + " · " + humanSize(f.length());
            it.size = f.length();
            items.add(it);
        }
    }

    /** JSON d'un jeu de données, reconstruit depuis la base au moment de l'envoi. */
    public static JSONObject datasetToJson(Context context, TransferItem item)
            throws Exception {
        if (DATASET_MOFONAINA.equals(item.dataset)) {
            MofonainaCache cache = new MofonainaCache(context);
            JSONObject root = new JSONObject();
            root.put("format", FORMAT_MOFONAINA);
            root.put("date", cache.getDate() == null ? "" : cache.getDate());
            root.put("html", cache.getHtml() == null ? "" : cache.getHtml());
            return root;
        }
        DataImportService service = new DataImportService(context);
        if (DataImportService.DATASET_PERIKOPA.equals(item.dataset)) {
            return service.exportPerikopa(item.datasetYear);
        }
        return service.exportAina();
    }

    /** Importe un jeu de données reçu (perikopa ou Aina) dans la base. */
    public static String importReceivedData(Context context, File json)
            throws Exception {
        JSONObject root = new JSONObject(readText(json));

        // Mofonaina du jour : on garde le plus récent des deux appareils.
        if (FORMAT_MOFONAINA.equals(root.optString("format", ""))) {
            boolean updated = new MofonainaCache(context).saveIfNewer(
                    root.optString("html", ""), root.optString("date", ""));
            return updated ? "Mofonaina · nohavaozina" : "Mofonaina · efa vaovao";
        }

        DataImportService.ImportResult result =
                new DataImportService(context).importFile(json, null);
        if (!result.success) throw new Exception(result.message);
        return root.optString("format", "data") + " · " + result.message;
    }

    /** Enregistre un fichier reçu (JSON/APK) dans le dossier downloads. */
    public static File importReceivedFile(Context context, File temp) throws Exception {
        return importReceivedFile(context, temp, null);
    }

    /**
     * Même chose avec le nom d'origine : le fichier poussé par l'autre
     * appareil arrive dans un fichier temporaire au nom aléatoire, il
     * faut donc lui rendre son nom (extension comprise) pour qu'un APK
     * reste installable et un JSON reconnaissable.
     */
    public static File importReceivedFile(Context context, File temp,
                                          String name) throws Exception {
        File dir = ServerManifestClient.downloadsDir(context);
        String safe = name == null ? null : new File(name).getName();
        File dest = new File(dir, safe == null || safe.trim().isEmpty()
                ? temp.getName() : safe);
        // Déjà dans downloads/ : le fichier EST le fichier final (le copier
        // sur lui-même le viderait — un APK de 0 octet n'est pas installable).
        if (temp.getAbsoluteFile().equals(dest.getAbsoluteFile())) return dest;
        copy(new java.io.FileInputStream(temp), new FileOutputStream(dest));
        return dest;
    }

    private static String readText(File file) throws Exception {
        java.io.FileInputStream fis = new java.io.FileInputStream(file);
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int len;
        while ((len = fis.read(buffer)) > 0) bos.write(buffer, 0, len);
        fis.close();
        return bos.toString("UTF-8");
    }

    /**
     * Résout un playback en item transférable : soit un fichier direct
     * lisible, soit une URI content:// (dossier SAF) streamée à la volée.
     * Renvoie null si le fichier n'est pas accessible.
     */
    private static TransferItem resolvePlayback(Context context, Playback pb) {
        TransferItem it = new TransferItem();
        it.type = TransferItem.TYPE_PLAYBACK;
        it.category = pb.getCategory();
        it.number = pb.getNumber();
        it.playTitle = pb.getTitle();
        it.label = pb.getLabel();

        String path = pb.getFilePath();
        String docUri = pb.getDocUri();

        // 1) URI content:// — priorité aux fichiers du dossier choisi (SAF)
        String uriText = (docUri != null && docUri.startsWith("content"))
                ? docUri
                : (path != null && path.startsWith("content") ? path : null);
        if (uriText != null) {
            try {
                Uri uri = Uri.parse(uriText);
                // Une SEULE ouverture : taille + preuve de lisibilité
                // (2 appels de moins par item : chargement bien plus rapide)
                android.os.ParcelFileDescriptor pfd;
                try {
                    pfd = context.getContentResolver().openFileDescriptor(uri, "r");
                } catch (Exception e) {
                    return null;
                }
                if (pfd == null) return null;
                long len = pfd.getStatSize();
                try {
                    pfd.close();
                } catch (Exception ignored) {
                }

                it.contentUri = uri;
                it.size = len;
                // Extension déduite du MIME type (fallback sur le nom ensuite)
            } catch (Exception ignored) {
                return null;
            }
        } else if (path != null && !path.isEmpty() && !path.startsWith("content")) {
            // 2) Fichier direct (interne ou stockage lisible)
            File f = new File(path);
            if (!f.exists() || !f.canRead()) return null;
            it.file = f;
            it.size = f.length();
        } else {
            return null;
        }

        // Extension : du fichier, sinon du nom d'URI (content://)
        if (it.file != null) {
            it.ext = extensionOf(it.file.getName());
        } else {
            it.ext = extensionOf(uriLastSegment(uriText));
        }

        it.playback = pb;
        it.title = pb.getTitle() != null && !pb.getTitle().trim().isEmpty()
                ? pb.getTitle().trim()
                : pb.getCategory().toUpperCase() + " " + pb.getNumber();
        it.subtitle = (pb.getLabel() != null && !pb.getLabel().isEmpty()
                ? pb.getLabel() + " · " : "")
                + (it.size > 0 ? humanSize(it.size) : "fichier dossier");
        return it;
    }

    private static String uriLastSegment(String uriText) {
        try {
            String s = Uri.parse(uriText).getLastPathSegment();
            return s == null ? "" : s;
        } catch (Exception e) {
            return "";
        }
    }

    /** Extension déduite d'un type MIME audio (null si inconnu). */
    public static String extensionFromMime(String mime) {
        if (mime == null) return null;
        String m = mime.toLowerCase();
        if (m.contains("mpeg")) return "mp3";
        if (m.contains("mp4") || m.contains("m4a")) return "m4a";
        if (m.contains("wav")) return "wav";
        if (m.contains("ogg")) return "ogg";
        if (m.contains("flac")) return "flac";
        if (m.contains("aac")) return "aac";
        if (m.contains("opus")) return "opus";
        return null;
    }

    public static String extensionOf(String name) {
        if (name == null) return "mp3";
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "mp3";
        return name.substring(dot + 1).toLowerCase();
    }

    public static String humanSize(long bytes) {
        if (bytes <= 0) return "0 kB";
        if (bytes < 1024 * 1024)
            return (bytes / 1024) + " kB";
        return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024));
    }

    // =========================================================
    // JSON PROGRAM
    // =========================================================

    public static JSONObject programToJson(Program p) throws Exception {
        JSONObject o = new JSONObject();
        o.put("name", p.getName() == null ? "" : p.getName());
        o.put("created_at", p.getCreatedAt());
        JSONArray arr = new JSONArray();
        if (p.getItems() != null) {
            for (ProgramItem i : p.getItems()) {
                JSONObject io = new JSONObject();
                io.put("type", i.getType());
                io.put("reference", i.getReference() == null ? "" : i.getReference());
                io.putOpt("title", i.getTitle());
                io.putOpt("description", i.getDescription());
                io.put("favorite", i.isFavorite());
                io.put("position", i.getPosition());
                arr.put(io);
            }
        }
        o.put("items", arr);
        return o;
    }

    // =========================================================
    // RECEIVER : IMPORT
    // =========================================================

    /**
     * Recrée un programme reçu dans la base. Renvoie le nom créé,
     * ou lance une Exception si le JSON est invalide.
     */
    public static String importProgram(Context context, JSONObject json) throws Exception {
        FandaharanaService service = new FandaharanaService(context);

        String name = json.optString("name", "Fandaharana");
        long createdAt = json.optLong("created_at", System.currentTimeMillis());

        long newId = service.createProgram(name);
        JSONArray items = json.optJSONArray("items");
        if (items != null && newId > 0) {
            for (int k = 0; k < items.length(); k++) {
                JSONObject io = items.getJSONObject(k);
                long itemId = service.addItem(
                        newId,
                        io.optString("type", "other"),
                        io.optString("reference", ""),
                        io.optString("title", null));
                if (itemId > 0) {
                    service.updateItemDetails(itemId,
                            io.optString("title", null),
                            io.isNull("description") ? null : io.optString("description"),
                            io.optBoolean("favorite", false));
                }
            }
        }
        return name;
    }

    /**
     * Enregistre un fichier audio reçu comme nouvelle version du chant
     * (sokajy + laharana). Renvoie le titre affichable.
     */
    public static String importPlayback(Context context, File audio,
                                        String category, int number,
                                        String playTitle, String label) throws Exception {
        return importPlayback(context, audio, category, number,
                playTitle, label, null);
    }

    /**
     * Même chose avec l'extension annoncée par l'émetteur : le fichier
     * reçu (temporaire, sans extension) serait sinon toujours enregistré
     * en .mp3, même pour un m4a/ogg.
     */
    public static String importPlayback(Context context, File audio,
                                        String category, int number,
                                        String playTitle, String label,
                                        String extHint) throws Exception {
        PlaybackStore store = new PlaybackStore(context);
        String ext = extHint != null && !extHint.trim().isEmpty()
                ? extHint.trim().toLowerCase(Locale.US)
                : extensionOf(audio.getName());
        File dest = store.internalFileFor(category, number, ext);
        copy(new java.io.FileInputStream(audio), new FileOutputStream(dest));

        String version = label != null && !label.trim().isEmpty()
                ? label.trim() : "Voaray";

        store.save(category, number, playTitle, dest.getAbsolutePath(),
                Playback.SOURCE_LOCAL, version, null);

        return category.toUpperCase() + " " + number;
    }

    // =========================================================
    // SENS INVERSE : ENVOYER NOS ÉLÉMENTS À L'HÔTE
    // =========================================================

    /**
     * Pousse un élément local vers l'hôte de la session (POST /q/push).
     * C'est le pendant de {@link #importPlayback}/{@link #importProgram} :
     * le rôle d'hôte ne bloque plus aucun partage, les deux appareils
     * peuvent envoyer ET recevoir.
     *
     * @return true si l'hôte a bien importé l'élément.
     */
    public static boolean pushItem(Context context, TransferItem item,
                                   String baseUrl, String tokenParam,
                                   TransferClient.Progress progress) throws Exception {
        if (item == null || baseUrl == null) return false;

        byte[] json = null;
        InputStream in = null;
        long size = 0;
        String contentType = "application/octet-stream";

        if (TransferItem.TYPE_PROGRAM.equals(item.type)) {
            if (item.program == null) return false;
            json = programToJson(item.program).toString().getBytes("UTF-8");
            contentType = "application/json; charset=utf-8";
        } else if (TransferItem.TYPE_DATA.equals(item.type)) {
            // Le mofonaina a déjà son propre envoi (seulement s'il est
            // plus récent) : pas de doublon.
            if (DATASET_MOFONAINA.equals(item.dataset)) return false;
            json = datasetToJson(context, item).toString().getBytes("UTF-8");
            contentType = "application/json; charset=utf-8";
        } else if (TransferItem.TYPE_FILE.equals(item.type)) {
            File f = item.dataFile;
            if (f == null || !f.exists() || !f.canRead()) return false;
            in = new java.io.FileInputStream(f);
            size = f.length();
        } else {
            if (item.contentUri != null) {
                in = context.getContentResolver().openInputStream(item.contentUri);
                size = item.size;
            } else if (item.file != null && item.file.canRead()) {
                in = new java.io.FileInputStream(item.file);
                size = item.file.length();
            }
            if (in == null) return false;
            contentType = item.contentType != null && !item.contentType.isEmpty()
                    ? item.contentType : mimeForExt(item.ext);
        }

        InputStream body = json != null
                ? new java.io.ByteArrayInputStream(json) : in;
        long bodySize = json != null ? json.length : size;
        try {
            return TransferClient.pushStream(baseUrl, tokenParam,
                    pushQuery(item), body, bodySize, contentType, progress);
        } finally {
            try {
                body.close();
            } catch (Exception ignored) {
            }
        }
    }

    /** Paramètres décrivant l'élément poussé (métadonnées uniquement). */
    private static String pushQuery(TransferItem item) {
        StringBuilder q = new StringBuilder("type=").append(item.type);
        if (TransferItem.TYPE_PLAYBACK.equals(item.type)) {
            appendParam(q, "category", item.category);
            q.append("&number=").append(item.number);
            appendParam(q, "ext", item.ext);
            appendParam(q, "label", item.label);
            appendParam(q, "play_title", item.playTitle);
        } else if (TransferItem.TYPE_DATA.equals(item.type)) {
            appendParam(q, "dataset", item.dataset);
            q.append("&year=").append(item.datasetYear);
        } else if (TransferItem.TYPE_FILE.equals(item.type)) {
            appendParam(q, "name", item.fileName());
        }
        return q.toString();
    }

    private static void appendParam(StringBuilder q, String key, String value) {
        if (value == null || value.isEmpty()) return;
        q.append('&').append(key).append('=').append(Uri.encode(value));
    }

    /** Type MIME d'une extension audio (pour le POST du sens inverse). */
    private static String mimeForExt(String ext) {
        if (ext == null) return "application/octet-stream";
        switch (ext.toLowerCase(Locale.US)) {
            case "mp3": return "audio/mpeg";
            case "m4a":
            case "mp4": return "audio/mp4";
            case "wav": return "audio/wav";
            case "ogg":
            case "oga": return "audio/ogg";
            case "flac": return "audio/flac";
            default: return "application/octet-stream";
        }
    }

    private static void copy(InputStream in, OutputStream out) throws Exception {
        byte[] buffer = new byte[8192];
        int len;
        while ((len = in.read(buffer)) > 0) out.write(buffer, 0, len);
        out.flush();
        in.close();
        out.close();
    }
}
