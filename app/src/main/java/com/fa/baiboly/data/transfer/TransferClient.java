package com.fa.baiboly.data.transfer;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * Client du récepteur (receive) :
 *
 * - fetchManifest() : lit http://HOST:PORT/q?t=TOKEN (URL complète
 *   lue du QR code) et renvoie la liste de ce que le sender propose
 * - downloadItem() : télécharge un item (JSON ou audio) vers un fichier
 *
 * La connexion est automatique : tout est dans l'URL du QR
 * (host, port, token) — rien à taper, même réseau WiFi seulement.
 */
public final class TransferClient {

    private TransferClient() {
    }

    // =========================================================
    // MANIFEST
    // =========================================================
    public static class ReceivedItem {
        public int index;
        public String type;      // program | playback
        public String title;
        public String subtitle;
        public long size;
        // playback :
        public String category;
        public int number;
        public String ext;
        public String label;
        public String playTitle;
        // data (jeu de données reconstruit) :
        public String dataset;
        public int year;
        /** Jour du mofonaina proposé (0 si inconnu). */
        public long day;
        // file (JSON/APK déjà téléchargé) :
        public String name;
        /** true = élément automatique (mofonaina androany). */
        public boolean auto;

        public boolean isProgram() {
            return TransferItem.TYPE_PROGRAM.equals(type);
        }

        public boolean isData() {
            return TransferItem.TYPE_DATA.equals(type);
        }

        public boolean isFile() {
            return TransferItem.TYPE_FILE.equals(type);
        }
    }

    public static class Manifest {
        public String deviceName;
        /** true = le sender exige son token (QR) ; false = ouvert. */
        public boolean secured = true;
        public final List<ReceivedItem> items = new ArrayList<>();
    }

    /** Lit le manifest du sender. manifestUrl = URL du QR (avec réseau ouvert, sans token). */
    public static Manifest fetchManifest(String manifestUrl) throws Exception {
        TransferLog.add("CLIENT", "GET manifest " + manifestUrl);
        HttpURLConnection conn = (HttpURLConnection) new URL(manifestUrl).openConnection();
        conn.setConnectTimeout(4000);
        conn.setReadTimeout(8000);
        try {
            int code = conn.getResponseCode();
            if (code != 200) {
                TransferLog.add("CLIENT", "Manifest HTTP " + code);
                throw new Exception("HTTP " + code);
            }
            String body = readAll(conn);
            JSONObject root = new JSONObject(body);

            Manifest manifest = new Manifest();
            manifest.deviceName = root.optString("device", "Téléphone");
            manifest.secured = root.optBoolean("secured", true);
            org.json.JSONArray arr = root.optJSONArray("items");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    ReceivedItem it = new ReceivedItem();
                    it.index = o.optInt("i", i);
                    it.type = o.optString("type", "");
                    it.title = o.optString("title", "");
                    it.subtitle = o.optString("subtitle", "");
                    it.size = o.optLong("size", 0);
                    it.category = o.optString("category", "");
                    it.number = o.optInt("number", 0);
                    it.ext = o.optString("ext", "mp3");
                    it.label = o.optString("label", null);
                    it.playTitle = o.optString("play_title", null);
                    it.dataset = o.optString("dataset", null);
                    it.year = o.optInt("year", 0);
                    it.day = o.optLong("day", 0);
                    it.name = o.optString("name", null);
                    it.auto = o.optBoolean("auto", false);
                    manifest.items.add(it);
                }
            }
            TransferLog.add("CLIENT", "Manifest OK · " + manifest.deviceName
                    + " · " + manifest.items.size() + " élément(s)");
            return manifest;
        } finally {
            conn.disconnect();
        }
    }

    // =========================================================
    // TÉLÉCHARGEMENT D'UN ITEM
    // =========================================================

    /** Téléchargement annulé par l'utilisateur (file d'attente). */
    public static class CancelledException extends Exception {
        public CancelledException() {
            super("Annulé");
        }
    }

    /** Suivi de progression pendant un téléchargement. */
    public interface Progress {
        /**
         * @param received octets reçus, total taille totale (-1 si inconnue).
         * @return false pour ANNULER le téléchargement.
         */
        boolean onProgress(long received, long total);
    }

    public static File downloadItem(String itemUrl, String displayName, File destDir)
            throws Exception {
        return downloadItem(itemUrl, displayName, null, destDir, null);
    }

    /**
     * Télécharge un item et écrit un fichier dans destDir.
     * itemUrl = base de l'appel item : http://ip:port/q?t=TOKEN&i=N
     * progress peut annuler en cours de route (CancelledException).
     */
    public static File downloadItem(String itemUrl, String displayName,
                                    File destDir, Progress progress)
            throws Exception {
        return downloadItem(itemUrl, displayName, null, destDir, progress);
    }

    /**
     * Même chose avec l'extension imposée par le manifest.
     * Sans elle, un APK (Content-Type « package-archive ») était écrit en
     * .mp3 et ne pouvait donc jamais être installé.
     */
    public static File downloadItem(String itemUrl, String displayName, String extHint,
                                    File destDir, Progress progress)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(itemUrl).openConnection();
        conn.setConnectTimeout(4000);
        conn.setReadTimeout(15000);

        try {
            int code = conn.getResponseCode();
            if (code != 200) {
                TransferLog.add("CLIENT", "Élément HTTP " + code);
                throw new Exception("HTTP " + code);
            }

            long total = conn.getContentLength();

            String ct = conn.getContentType() == null ? "" : conn.getContentType();
            String ext = extHint != null && !extHint.isEmpty()
                    ? extHint.toLowerCase(java.util.Locale.US)
                    : ct.contains("json") ? "json" : "mp3";
            String safe = displayName == null ? "transfer_" + System.currentTimeMillis()
                    : displayName.replaceAll("[^a-zA-Z0-9-_ ]", "").trim();
            File out = new File(destDir, safe + "." + ext);

            InputStream in = conn.getInputStream();
            OutputStream os = new FileOutputStream(out);
            byte[] buffer = new byte[8192];
            long received = 0;
            int len;
            try {
                while ((len = in.read(buffer)) > 0) {
                    os.write(buffer, 0, len);
                    received += len;
                    if (progress != null
                            && !progress.onProgress(received, total)) {
                        throw new CancelledException();
                    }
                }
                os.flush();
            } finally {
                try {
                    os.close();
                } catch (Exception ignored) {
                }
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
            return out;
        } finally {
            conn.disconnect();
        }
    }

    // =========================================================
    // SENS INVERSE : MOFONAINA POUSSÉ À L'ÉMETTEUR
    // =========================================================

    /**
     * Envoie notre mofonaina du jour à l'émetteur (POST /q/mofonaina).
     *
     * @param baseUrl   base du manifest, « http://ip:port/q? » ;
     * @param tokenParam « t=TOKEN& » ou "" (réseau ouvert) ;
     * @return true si l'émetteur a effectivement mis à jour son cache.
     */
    public static boolean pushMofonaina(String baseUrl, String tokenParam,
                                        String date, String html) throws Exception {
        if (baseUrl == null || html == null || html.isEmpty()) return false;

        String token = tokenParam == null ? "" : tokenParam;
        if (token.endsWith("&")) token = token.substring(0, token.length() - 1);
        int marker = baseUrl.lastIndexOf("/q?");
        String root = marker >= 0 ? baseUrl.substring(0, marker) : baseUrl;
        String url = root + "/q/mofonaina" + (token.isEmpty() ? "" : "?" + token);

        JSONObject payload = new JSONObject();
        payload.put("date", date == null ? "" : date);
        payload.put("html", html);
        byte[] bytes = payload.toString().getBytes("UTF-8");

        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(4000);
        conn.setReadTimeout(15000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setFixedLengthStreamingMode(bytes.length);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        try {
            OutputStream out = conn.getOutputStream();
            try {
                out.write(bytes);
                out.flush();
            } finally {
                out.close();
            }
            if (conn.getResponseCode() != 200) return false;
            return new JSONObject(readAll(conn)).optBoolean("updated", false);
        } finally {
            conn.disconnect();
        }
    }

    // =========================================================
    // SENS INVERSE : NOS ÉLÉMENTS POUSSÉS À L'HÔTE
    // =========================================================

    /**
     * Envoie un élément à l'hôte (POST /q/push). Que l'on soit l'hôte ou
     * le récepteur, les deux appareils peuvent ainsi partager : l'hôte
     * sert ses éléments (manifest/download) et reçoit les nôtres ici.
     *
     * @param baseUrl    base du manifest : « http://ip:port/q? ».
     * @param tokenParam « t=TOKEN& » ou "" (réseau ouvert).
     * @param extraQuery paramètres décrivant l'élément (type=…&category=…).
     */
    public static boolean pushBytes(String baseUrl, String tokenParam,
                                    String extraQuery, byte[] data,
                                    String contentType) throws Exception {
        if (data == null || data.length == 0) return false;
        return pushStream(baseUrl, tokenParam, extraQuery,
                new java.io.ByteArrayInputStream(data), data.length,
                contentType, null);
    }

    /** Même chose en streaming (gros fichiers audio) avec progression. */
    public static boolean pushStream(String baseUrl, String tokenParam,
                                     String extraQuery, InputStream in,
                                     long size, String contentType,
                                     Progress progress) throws Exception {
        if (in == null) return false;

        String token = tokenParam == null ? "" : tokenParam;
        if (token.endsWith("&")) token = token.substring(0, token.length() - 1);
        int marker = baseUrl == null ? -1 : baseUrl.lastIndexOf("/q?");
        String root = marker >= 0 ? baseUrl.substring(0, marker) : baseUrl;
        if (root == null) return false;

        StringBuilder url = new StringBuilder(root).append("/q/push");
        boolean hasQuery = false;
        if (!token.isEmpty()) {
            url.append("?t=").append(token);
            hasQuery = true;
        }
        if (extraQuery != null && !extraQuery.isEmpty()) {
            url.append(hasQuery ? "&" : "?").append(extraQuery);
        }

        HttpURLConnection conn = (HttpURLConnection) new URL(url.toString()).openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(30000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type",
                contentType == null || contentType.isEmpty()
                        ? "application/octet-stream" : contentType);
        if (size > 0) {
            conn.setFixedLengthStreamingMode(size);
        } else {
            conn.setChunkedStreamingMode(16384);
        }
        try {
            OutputStream out = conn.getOutputStream();
            byte[] buffer = new byte[16384];
            long sent = 0;
            int len;
            try {
                while ((len = in.read(buffer)) > 0) {
                    out.write(buffer, 0, len);
                    sent += len;
                    if (progress != null
                            && !progress.onProgress(sent, size)) {
                        throw new CancelledException();
                    }
                }
                out.flush();
            } finally {
                try {
                    out.close();
                } catch (Exception ignored) {
                }
            }
            int code = conn.getResponseCode();
            if (code != 200) {
                TransferLog.add("CLIENT", "Envoi élément HTTP " + code);
                return false;
            }
            boolean ok = new JSONObject(readAll(conn)).optBoolean("ok", false);
            if (!ok) TransferLog.add("CLIENT", "Envoi élément refusé par l'hôte");
            return ok;
        } finally {
            conn.disconnect();
        }
    }

    // =========================================================
    // OUTILS RÉSEAU
    // =========================================================
    /**
     * Analyse le contenu d'un QR (avec ou sans bloc "WIFI:...") :
     * renvoie {base "http://ip:port/q?", token (null si ouvert)}.
     * Token null/absent = réseau ouvert, le serveur n'exige pas de token.
     */
    public static String[] parseTransferUrl(String qrContent) {
        try {
            String[] parsed = TransferUtils.parseQr(qrContent);
            if (parsed == null) return null;
            String url = parsed[2];

            android.net.Uri uri = android.net.Uri.parse(url);
            String scheme = uri.getScheme();
            if (!"http".equals(scheme) && !"https".equals(scheme)) return null;

            String token = uri.getQueryParameter("t");
            if (token != null && token.isEmpty()) token = null;
            String path = uri.getPath() == null ? "/q" : uri.getPath();
            if (!"/q".equals(path)) return null;

            String base = scheme + "://" + uri.getHost()
                    + (uri.getPort() > 0 ? ":" + uri.getPort() : "") + "/q?";
            return new String[]{base, token};
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Analyse l'URL du QR (compat ancien format) : renvoie
     * {base "http://ip:port/q?", token}, sinon null.
     */
    public static String[] parseUrl(String qrContent) {
        return parseTransferUrl(qrContent);
    }

    /** URL complète du manifest pour un sender scanné. */
    public static String manifestUrl(String qrContent) {
        String[] parsed = parseTransferUrl(qrContent);
        if (parsed == null) return null;
        return parsed[0] + (parsed[1] == null ? "" : "t=" + parsed[1]);
    }

    /**
     * Même manifest (même port, même token) mais avec un autre hôte.
     * Sert de secours quand l'IP du QR est fausse : voir
     * {@link TransferUtils#candidateHosts}.
     */
    public static String manifestUrlForHost(String qrContent, String host) {
        String[] parsed = parseTransferUrl(qrContent);
        if (parsed == null || host == null || host.isEmpty()) return null;
        android.net.Uri uri = android.net.Uri.parse(parsed[0]);
        int port = uri.getPort();
        return "http://" + host + (port > 0 ? ":" + port : "") + "/q?"
                + (parsed[1] == null ? "" : "t=" + parsed[1]);
    }

    /** Base d'un item pour téléchargement (…/q? + token appelé baseUrl). */
    public static String itemUrl(String qrContent) {
        String[] parsed = parseUrl(qrContent);
        if (parsed == null) return null;
        return parsed[0] + "t=" + parsed[1];
    }

    private static String readAll(HttpURLConnection conn) throws Exception {
        InputStream in = conn.getInputStream();
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int len;
        while ((len = in.read(buffer)) > 0) bos.write(buffer, 0, len);
        in.close();
        return bos.toString("UTF-8");
    }
}
