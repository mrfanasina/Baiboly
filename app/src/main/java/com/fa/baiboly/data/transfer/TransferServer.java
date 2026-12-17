package com.fa.baiboly.data.transfer;

import android.content.Context;
import android.net.Uri;

import com.fa.baiboly.data.cache.MofonainaCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import fi.iki.elonen.NanoHTTPD;
import fi.iki.elonen.NanoHTTPD.Response.Status;

/**
 * Serveur HTTP WiFi local qui sert la sélection du sender :
 *
 * - GET /q?t=TOKEN           → manifest JSON de ce qui est dispo
 * - GET /q/item?t=TOKEN&i=N  → JSON du programme OU fichier audio
 *
 * Le QR du sender contient http://IP:PORT/q?t=TOKEN (+ les identifiants
 * WiFi avant l'URL). Deux modes :
 * - SÉCURISÉ (par défaut) : token obligatoire, fourni par le QR ;
 * - OUVERT : pas de mot de passe réseau et pas de QR nécessaire…
 *   le serveur répond sans token, il apparaît dans la découverte du
 *   récepteur et est accessible directement.
 */
public class TransferServer extends NanoHTTPD {

    public static final int SOCKET_READ_TIMEOUT = 60_000;

    private final String token;
    private final String deviceName;
    /** Sélection courante, permutée atomiquement (volatile ref). */
    private volatile List<TransferItem> items;
    private final Context context;
    /** true = QR/token obligatoire ; false = réseau ouvert, accès libre. */
    private final boolean requireToken;

    /** Où rendre compte de l'envoi (file d'attente côté émetteur). */
    public interface ServeListener {
        void onItemServed(int index, boolean ok);
    }

    private volatile ServeListener serveListener;

    public void setServeListener(ServeListener listener) {
        this.serveListener = listener;
    }

    /**
     * Appelé à CHAQUE requête d'un appareil récepteur : le premier
     * appel signale qu'un appareil s'est connecté au hotspot — la bande
     * 2,4/5 GHz ne peut alors plus être modifiée.
     */
    public interface ClientListener {
        void onClientConnected(int clientCount);
    }

    private volatile ClientListener clientListener;

    /**
     * Appelé quand un récepteur renvoie SON mofonaina (parce que c'est lui
     * qui avait la version du jour) : l'émetteur peut prévenir l'utilisateur.
     */
    public interface MofonainaListener {
        void onMofonainaReceived(boolean updated);
    }

    private volatile MofonainaListener mofonainaListener;

    public void setMofonainaListener(MofonainaListener listener) {
        this.mofonainaListener = listener;
    }

    /**
     * Appelé quand l'appareil connecté pousse un de SES éléments (sens
     * inverse) : l'hôte importe dans sa base, puis la file de l'écran
     * « En cours » peut le montrer. Il n'y a donc plus de « côté » qui
     * ne fait que recevoir.
     */
    public interface PushListener {
        void onItemPushed(String title, boolean ok);
    }

    private volatile PushListener pushListener;

    public void setPushListener(PushListener listener) {
        this.pushListener = listener;
    }
    private final java.util.concurrent.atomic.AtomicInteger clientCount =
            new java.util.concurrent.atomic.AtomicInteger();

    public void setClientListener(ClientListener listener) {
        this.clientListener = listener;
    }

    private void markClient() {
        if (clientListener == null) return; // pas d'écoute : pas de comptage
        try {
            int n = clientCount.incrementAndGet();
            if (n == 1) TransferLog.add("SRV", "Premier client sur le serveur");
            clientListener.onClientConnected(n);
        } catch (Exception ignored) {
        }
    }

    /** Clé stable de l'item à l'index donné (pour mapper la file). */
    public String itemKeyAt(int index) {
        List<TransferItem> list = items;
        if (list == null || index < 0 || index >= list.size()) return null;
        return list.get(index).key();
    }

    private void notifyServed(int index, boolean ok) {
        String title = null;
        List<TransferItem> list = items;
        if (list != null && index >= 0 && index < list.size()) {
            TransferItem it = list.get(index);
            title = it.title != null && !it.title.isEmpty()
                    ? it.title : it.type;
        }
        TransferLog.add("SRV", "Item #" + index + " "
                + (ok ? "servi" : "échec") + (title == null ? "" : " · " + title));
        ServeListener l = serveListener;
        if (l != null) l.onItemServed(index, ok);
    }

    public TransferServer(int port, String token, String deviceName,
                          List<TransferItem> items, Context context,
                          boolean requireToken) {
        super(port);
        this.token = token;
        this.deviceName = deviceName;
        this.items = items;
        this.context = context.getApplicationContext();
        this.requireToken = requireToken;
    }

    /** Démarre en mode daemon : ne bloque pas, meurt avec l'app. */
    public void startDaemon() {
        try {
            start(SOCKET_READ_TIMEOUT, true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Remplace la sélection servie (session déjà démarrée : l'expéditeur
     * peut continuer à cocher/décocher, le manifest reflète le choix).
     */
    public void setItems(List<TransferItem> newItems) {
        this.items = new ArrayList<>(newItems);
    }

    public boolean isSecured() {
        return requireToken;
    }

    @Override
    public Response serve(IHTTPSession session) {
        Map<String, List<String>> params = session.getParameters();
        String uri = session.getUri();

        // Token obligatoire en mode sécurisé uniquement
        if (requireToken && !token.equals(first(params, "t"))) {
            TransferLog.add("SRV", "Requête refusée (token) : " + uri);
            return newFixedLengthResponse(
                    Status.FORBIDDEN, "text/plain", "SECURED");
        }

        if ("/q".equals(uri)) {
            markClient();
            TransferLog.add("SRV", "Manifest demandé");
            return manifestResponse();
        }

        if ("/q/item".equals(uri)) {
            markClient();
            return itemResponse(first(params, "i"));
        }

        // Sens inverse : l'appareil connecté pousse ses propres éléments.
        if ("/q/push".equals(uri)) {
            markClient();
            if (!Method.POST.equals(session.getMethod())) {
                return newFixedLengthResponse(
                        Status.METHOD_NOT_ALLOWED, "text/plain", "POST");
            }
            return receivePush(session);
        }

        // Sens inverse : le récepteur pousse son mofonaina du jour.
        if ("/q/mofonaina".equals(uri)) {
            markClient();
            if (!Method.POST.equals(session.getMethod())) {
                return newFixedLengthResponse(
                        Status.METHOD_NOT_ALLOWED, "text/plain", "POST");
            }
            return receiveMofonaina(session);
        }

        return newFixedLengthResponse(Status.NOT_FOUND, "text/plain", "Inconnu");
    }

    // =========================================================
    // MANIFEST : liste de ce qui est disponible
    // =========================================================
    private Response manifestResponse() {
        try {
            List<TransferItem> list = items;
            if (list == null) list = new ArrayList<>();
            JSONObject root = new JSONObject();
            root.put("device", deviceName);
            root.put("secured", requireToken);
            JSONArray arr = new JSONArray();
            for (int i = 0; i < list.size(); i++) {
                TransferItem it = list.get(i);
                JSONObject o = new JSONObject();
                o.put("i", i);
                o.put("type", it.type);
                o.put("title", it.title == null ? "" : it.title);
                o.putOpt("subtitle", it.subtitle);
                o.put("size", it.size);
                if (it.auto) o.put("auto", true);
                if (TransferItem.TYPE_PLAYBACK.equals(it.type)) {
                    o.put("category", it.category);
                    o.put("number", it.number);
                    if (it.ext != null) o.put("ext", it.ext);
                    o.putOpt("label", it.label);
                    o.putOpt("play_title", it.playTitle);
                }
                if (TransferItem.TYPE_DATA.equals(it.type)) {
                    o.put("dataset", it.dataset);
                    o.put("year", it.datasetYear);
                    if (it.day > 0) o.put("day", it.day);
                }
                if (TransferItem.TYPE_FILE.equals(it.type)) {
                    o.put("name", it.fileName());
                }
                arr.put(o);
            }
            root.put("items", arr);
            return newFixedLengthResponse(
                    Status.OK, "application/json; charset=utf-8",
                    root.toString());
        } catch (Exception e) {
            return error(e);
        }
    }

    // =========================================================
    // UN ITEM : JSON (programme) ou STREAM (audio)
    // =========================================================
    private Response itemResponse(String indexParam) {
        int index;
        try {
            index = Integer.parseInt(indexParam);
        } catch (Exception e) {
            index = -1;
        }
        List<TransferItem> list = items;
        if (list == null || index < 0 || index >= list.size()) {
            return newFixedLengthResponse(
                    Status.NOT_FOUND, "text/plain", "Item inconnu");
        }

        TransferItem it = list.get(index);

        if (TransferItem.TYPE_PROGRAM.equals(it.type)) {
            try {
                JSONObject json = TransferData.programToJson(it.program);
                notifyServed(index, true);
                return newFixedLengthResponse(
                        Status.OK, "application/json; charset=utf-8",
                        json.toString());
            } catch (Exception e) {
                notifyServed(index, false);
                return error(e);
            }
        }

        // Jeu de données reconstruit depuis la base (perikopa, Aina…)
        if (TransferItem.TYPE_DATA.equals(it.type)) {
            try {
                JSONObject json = TransferData.datasetToJson(context, it);
                notifyServed(index, true);
                return newFixedLengthResponse(
                        Status.OK, "application/json; charset=utf-8",
                        json.toString());
            } catch (Exception e) {
                notifyServed(index, false);
                return error(e);
            }
        }

        // Fichier déjà téléchargé (JSON ou APK)
        if (TransferItem.TYPE_FILE.equals(it.type)) {
            try {
                File f = it.dataFile;
                if (f == null || !f.exists()) {
                    return error(new Exception("Rakitra tsy hita"));
                }
                InputStream in = trackStream(new FileInputStream(f), index);
                return newFixedLengthResponse(Status.OK,
                        mimeForName(f.getName()), in, f.length());
            } catch (Exception e) {
                notifyServed(index, false);
                return error(e);
            }
        }

        // Playback : stream du fichier audio (local OU content:// SAF)
        try {
            InputStream in;
            long size;
            if (it.contentUri != null) {
                Uri uri = it.contentUri;
                in = context.getContentResolver().openInputStream(uri);
                if (in == null) return error(new Exception("Fichier dossier indisponible"));
                size = it.size;
                if (size <= 0) {                    try (android.os.ParcelFileDescriptor pfd =
                             context.getContentResolver().openFileDescriptor(uri, "r")) {
                        if (pfd != null) size = pfd.getStatSize();
                    } catch (Exception ignored) {
                    }
                }
            } else {
                File f = it.file;
                in = new FileInputStream(f);
                size = f.length();
            }

            String mime = it.contentType != null && !it.contentType.isEmpty()
                    && it.contentUri != null
                    ? it.contentType
                    : mimeType(it.ext);

            // On suit le flux pour savoir VRAIMENT quand l'audio a fini
            // d'être envoyé (NanoHTTPD le consomme après serve()).
            InputStream tracked = trackStream(in, index);
            if (size > 0) {
                return newFixedLengthResponse(Status.OK, mime, tracked, size);
            }
            return newChunkedResponse(Status.OK, mime, tracked);
        } catch (Exception e) {
            notifyServed(index, false);
            return error(e);
        }
    }

    /** Flux qui prévient quand l'item a réellement été servi (ou échoué). */
    private InputStream trackStream(InputStream in, final int index) {
        return new java.io.FilterInputStream(in) {
            private boolean reported;

            private void report(boolean ok) {
                if (reported) return;
                reported = true;
                notifyServed(index, ok);
            }

            @Override
            public int read() throws java.io.IOException {
                try {
                    int b = super.read();
                    if (b == -1) report(true);
                    return b;
                } catch (java.io.IOException e) {
                    report(false);
                    throw e;
                }
            }

            @Override
            public int read(byte[] b, int off, int len) throws java.io.IOException {
                try {
                    int n = super.read(b, off, len);
                    if (n == -1) report(true);
                    return n;
                } catch (java.io.IOException e) {
                    report(false);
                    throw e;
                }
            }

            @Override
            public void close() throws java.io.IOException {
                try {
                    super.close();
                } finally {
                    report(true);
                }
            }
        };
    }

    // =========================================================
    // MOFONAINA POUSSÉ PAR LE RÉCEPTEUR
    // =========================================================
    /**
     * Reçoit le mofonaina d'un récepteur plus à jour que nous. Le contenu
     * n'est gardé que s'il est plus récent (même règle que dans l'autre
     * sens) : un appareil récent n'est jamais rétrogradé.
     */
    private Response receiveMofonaina(IHTTPSession session) {
        try {
            Map<String, String> body = new java.util.HashMap<>();
            session.parseBody(body);
            String raw = postData(body);
            if (raw == null || raw.isEmpty()) {
                return newFixedLengthResponse(
                        Status.BAD_REQUEST, "text/plain", "Corps vide");
            }
            JSONObject json = new JSONObject(raw);
            boolean updated = new MofonainaCache(context).saveIfNewer(
                    json.optString("html", ""), json.optString("date", ""));
            TransferLog.add("SRV", "Mofonaina reçu · "
                    + (updated ? "mis à jour" : "ignoré (pas plus récent)"));
            if (updated) {
                MofonainaListener listener = mofonainaListener;
                if (listener != null) listener.onMofonainaReceived(true);
            }
            JSONObject response = new JSONObject();
            response.put("updated", updated);
            return newFixedLengthResponse(Status.OK,
                    "application/json; charset=utf-8", response.toString());
        } catch (Exception e) {
            return error(e);
        }
    }

    // =========================================================
    // ÉLÉMENTS POUSSÉS PAR L'APPAREIL CONNECTÉ (SENS INVERSE)
    // =========================================================
    /**
     * Reçoit un élément (programme, jeu de données, playback, fichier)
     * poussé par l'autre appareil et l'importe immédiatement. Les
     * métadonnées sont dans la query, le contenu dans le corps POST :
     * gros fichiers audio compris (pas de copie en mémoire).
     */
    private Response receivePush(IHTTPSession session) {
        File content = null;
        String title = null;
        boolean ok = false;
        try {
            Map<String, List<String>> params = session.getParameters();
            String type = first(params, "type");

            Map<String, String> body = new java.util.HashMap<>();
            session.parseBody(body);
            content = bodyFile(body);
            if (content == null) {
                return newFixedLengthResponse(
                        Status.BAD_REQUEST, "text/plain", "Corps vide");
            }

            if (TransferItem.TYPE_PROGRAM.equals(type)) {
                title = TransferData.importProgram(context,
                        new JSONObject(readText(content)));
            } else if (TransferItem.TYPE_DATA.equals(type)) {
                title = TransferData.importReceivedData(context, content);
            } else if (TransferItem.TYPE_PLAYBACK.equals(type)) {
                int number;
                try {
                    number = Integer.parseInt(first(params, "number"));
                } catch (Exception e) {
                    number = 0;
                }
                title = TransferData.importPlayback(context, content,
                        decode(first(params, "category")), number,
                        decode(first(params, "play_title")),
                        decode(first(params, "label")),
                        decode(first(params, "ext")));
            } else if (TransferItem.TYPE_FILE.equals(type)) {
                title = TransferData.importReceivedFile(context, content,
                        decode(first(params, "name"))).getName();
            } else {
                return newFixedLengthResponse(
                        Status.BAD_REQUEST, "text/plain", "Type inconnu");
            }
            ok = title != null;
            TransferLog.add("SRV", "Élément poussé reçu · " + type + " · "
                    + title + (ok ? " OK" : " ÉCHEC"));
        } catch (Exception e) {
            title = e.getMessage();
            TransferLog.add("SRV", "Élément poussé en erreur : " + e.getMessage());
        } finally {
            if (content != null) {
                //noinspection ResultOfMethodCallIgnored
                content.delete();
            }
        }

        PushListener listener = pushListener;
        if (listener != null) {
            try {
                listener.onItemPushed(title == null ? "?" : title, ok);
            } catch (Exception ignored) {
            }
        }
        try {
            JSONObject response = new JSONObject();
            response.put("ok", ok);
            if (title != null) response.put("title", title);
            return newFixedLengthResponse(Status.OK,
                    "application/json; charset=utf-8", response.toString());
        } catch (Exception e) {
            return error(e);
        }
    }

    /**
     * Corps POST sous forme de fichier. NanoHTTPD garde les petits corps
     * en mémoire (String) et écrit les gros dans un fichier temporaire.
     */
    private File bodyFile(Map<String, String> body) throws Exception {
        String value = body.get("postData");
        if (value == null) return null;
        File file = new File(value);
        if (value.startsWith("/") && file.exists()) return file;

        File tmp = File.createTempFile("push", ".bin", context.getCacheDir());
        FileOutputStream out = new FileOutputStream(tmp);
        try {
            out.write(value.getBytes("UTF-8"));
        } finally {
            out.close();
        }
        return tmp;
    }

    private static String readText(File file) throws Exception {
        FileInputStream in = new FileInputStream(file);
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int len;
        while ((len = in.read(buffer)) > 0) bos.write(buffer, 0, len);
        in.close();
        return bos.toString("UTF-8");
    }

    /** Métadonnées envoyées encodées dans l'URL (titres accentués). */
    private static String decode(String value) {
        if (value == null) return null;
        try {
            return java.net.URLDecoder.decode(value, "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }

    /** NanoHTTPD met le corps en clair (< 1 Ko) ou dans un fichier temporaire. */
    private static String postData(Map<String, String> body) throws Exception {
        String value = body.get("postData");
        if (value == null) return null;
        File file = new File(value);
        if (!value.startsWith("/") || !file.exists()) return value;

        byte[] buffer = new byte[(int) file.length()];
        FileInputStream in = new FileInputStream(file);
        try {
            int read = 0;
            while (read < buffer.length) {
                int n = in.read(buffer, read, buffer.length - read);
                if (n <= 0) break;
                read += n;
            }
        } finally {
            in.close();
        }
        return new String(buffer, "UTF-8");
    }

    // =========================================================
    // OUTILS
    // =========================================================
    private Response error(Exception e) {
        return newFixedLengthResponse(
                Status.INTERNAL_ERROR, "text/plain",
                "Erreur : " + e.getMessage());
    }

    private static String first(Map<String, List<String>> params, String key) {
        List<String> list = params.get(key);
        return list == null || list.isEmpty() ? null : list.get(0);
    }

    private static String mimeForName(String name) {
        if (name == null) return "application/octet-stream";
        String lower = name.toLowerCase(java.util.Locale.US);
        if (lower.endsWith(".json")) return "application/json; charset=utf-8";
        if (lower.endsWith(".apk")) {
            return "application/vnd.android.package-archive";
        }
        return mimeType(extensionOf(lower));
    }

    private static String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1);
    }

    private static String mimeType(String ext) {
        if (ext == null) return "application/octet-stream";
        if ("mp3".equals(ext)) return "audio/mpeg";
        if ("m4a".equals(ext) || "mp4".equals(ext)) return "audio/mp4";
        if ("wav".equals(ext)) return "audio/wav";
        if ("ogg".equals(ext) || "oga".equals(ext)) return "audio/ogg";
        if ("flac".equals(ext)) return "audio/flac";
        return "application/octet-stream";
    }
}
